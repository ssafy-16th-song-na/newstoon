import assert from "node:assert/strict";
import test from "node:test";
import vue from "@vitejs/plugin-vue";
import { createServer } from "vite";
import { createSSRApp } from "vue";
import { renderToString } from "vue/server-renderer";
import expected from "../../docs/api/statistics/expected.json" with { type: "json" };
import { count, createArticleStatistics, createStatistics, dailySeries, dateRange, rate, timestamp } from "../src/admin/statistics.js";

const from = "2026-12-09";
const to = "2026-12-10";
const all = { from, to, provider: "ALL", category: "ALL" };
const overseas = { ...all, provider: "GLOBAL_VOICES", category: "GLOBAL" };
const domestic = { ...all, provider: "POLICY_BRIEFING", category: "POLICY" };
const empty = { starts: 0, finishes: 0, ratePercent: null };

function metrics(id, start = from, end = to) {
  const { starts, finishes, ratePercent } = expected.find(row =>
    row.toonId === id && row.from === start && row.to === end);
  return { starts, finishes, ratePercent };
}

function report(id = null) {
  return {
    trend: {
      from, to, lastAggregatedAt: "2026-12-10T23:01:00Z", totals: metrics(id),
      days: [from, to].map(date => ({ date, metrics: metrics(id, date, date) })),
    },
    items: (id ? [id] : ["102", "101"]).map(toonId => ({ article: { toonId }, metrics: metrics(toonId) })),
    page: 0, size: 10, totalElements: id ? 1 : 2, hasNext: false,
  };
}

test("한국 자정과 윤년을 기준으로 양끝을 포함한 조회 기간과 집계 시각을 표시한다", () => {
  const now = new Date("2024-02-29T15:00:00Z");
  assert.deepEqual(dateRange("week", now), { from: "2024-02-24", to: "2024-03-01" });
  assert.deepEqual(dateRange("month", now), { from: "2024-02-01", to: "2024-03-01" });
  assert.deepEqual(dateRange("all", now), { from: "0001-01-01", to: "2024-03-01" });
  assert.equal(timestamp(report().trend.lastAggregatedAt), "2026.12.11 08:01:00 KST");
  assert.equal(timestamp(null), "시각 기록 없음");
  assert.equal(count(2184), "2,184");
  assert.equal(rate(null), "—");
  assert.equal(rate(0), "0%");
});

test("공통 표본의 전체·국내 정책·해외 외신 합계와 순위를 조회 조건별로 대조한다", async () => {
  const calls = [];
  const { state, load } = createStatistics(assert.fail, async url => {
    calls.push(url);
    return report([null, "102", "101"][calls.length - 1]);
  });
  for (const [filters, starts, finishes, ratio, ids] of [
    [all, 22, 11, "50%", ["102", "101"]],
    [domestic, 15, 8, "53.33%", ["102"]],
    [overseas, 7, 3, "42.86%", ["101"]],
  ]) {
    await load(filters);
    assert.equal(calls.at(-1), "/api/admin/statistics?from=2026-12-09&to=2026-12-10" +
      "&provider=" + filters.provider + "&category=" + filters.category + "&page=0&size=10");
    const { trend, items } = state.report;
    assert.equal(trend.totals.starts, starts);
    assert.equal(trend.totals.finishes, finishes);
    assert.equal(rate(trend.totals.ratePercent), ratio);
    assert.deepEqual(items.map(row => row.article.toonId), ids);
  }
});

test("두 번째 페이지에서 전체 합계와 동률 기사 순서를 보존하고 필터 변경 시 첫 페이지로 돌아간다", async () => {
  const ids = ["9007199254740992", "9007199254740993"];
  const pages = [];
  const { state, load } = createStatistics(assert.fail, async url => {
    const page = Number(new URLSearchParams(url.split("?")[1]).get("page"));
    pages.push(page);
    if (page === 0) return report();
    return { ...report(), page, totalElements: 12,
      items: ids.map(toonId => ({ article: { toonId }, metrics: { starts: 1, finishes: 1, ratePercent: 100 } })) };
  });
  await load(all);
  await load(all, 1);
  assert.deepEqual(state.report.items.map(row => row.article.toonId), ids);
  assert.equal(state.report.trend.totals.starts, 22);
  await load({ ...all, category: "POLICY" }, 1);
  assert.deepEqual(pages, [0, 1, 0]);
});

test("재집계로 마지막 페이지가 사라지면 첫 페이지를 다시 요청한다", async () => {
  const pages = [];
  const { state, load } = createStatistics(assert.fail, async url => {
    const page = Number(new URLSearchParams(url.split("?")[1]).get("page"));
    pages.push(page);
    return page === 1 ? { ...report(), page, items: [] } : report();
  });
  await load(all);
  await load(all, 1);
  assert.deepEqual(pages, [0, 1, 0]);
  assert.equal(state.report.page, 0);
  assert.equal(state.loading, false);
});

test("조회 조건이 바뀐 뒤 늦게 온 이전 응답과 권한 오류는 새 결과를 덮어쓰지 않는다", async () => {
  const pending = [];
  let expired = false;
  const { state, load } = createStatistics(() => { expired = true; }, () => {
    const request = Promise.withResolvers();
    pending.push(request);
    return request.promise;
  });
  const tasks = [load(all), load(domestic), load(overseas)];
  pending[2].resolve(report("101"));
  await tasks[2];
  pending[1].reject({ status: 401 });
  pending[0].resolve(report());
  await Promise.all(tasks);
  assert.equal(expired, false);
  assert.equal(state.report.trend.totals.starts, 7);
  assert.equal(state.error, "");
});

test("잘못된 직접 입력은 호출하지 않고 이전 응답도 표시하지 않는다", async () => {
  let calls = 0;
  const { state, load } = createStatistics(assert.fail, async () => { calls++; return report(); });
  const first = load(all);
  for (const start of ["", "0000-01-01", "2026-02-29", "2026-12-11"]) {
    await load({ ...all, from: start });
    assert.match(state.error, /시작일/);
  }
  await first;
  assert.equal(calls, 1);
  assert.equal(state.report, null);
  assert.equal(state.loading, false);
  await load(all);
  assert.equal(state.error, "");
  assert.equal(state.report.page, 0);
});

test("조회 실패와 잘못된 기간 응답을 안내하고 같은 조건으로 재시도한다", async () => {
  const bad = report();
  bad.trend.to = from;
  let attempts = 0;
  const { state, load } = createStatistics(assert.fail, async () => {
    if (++attempts === 1) throw new Error("연결 실패");
    return attempts === 2 ? bad : report();
  });
  await load(all);
  assert.equal(state.error, "연결 실패");
  await load();
  assert.match(state.error, /일치하지 않/);
  assert.equal(state.report, null);
  await load();
  assert.equal(state.error, "");
  assert.equal(state.report.trend.totals.starts, 22);
});

test("401·403 및 화면 종료 시 관리자 통계를 지우고 뒤늦은 응답을 무시한다", async () => {
  for (const status of [401, 403]) {
    let expired = 0;
    const denied = Promise.withResolvers();
    let calls = 0;
    const { state, load } = createStatistics(() => expired++, () => ++calls === 1 ? report() : denied.promise);
    await load(all);
    const next = load();
    denied.reject({ status });
    await next;
    await load();
    assert.equal(calls, 2);
    assert.equal(expired, 1);
    assert.equal(state.report, null);
    assert.equal(state.loading, false);
  }
  const { state, load, dispose } = createStatistics(assert.fail, async () => report());
  const pending = load(all);
  dispose();
  await pending;
  assert.equal(state.report, null);
});

test("31일까지 미집계 날짜를 채우고 긴 기간은 실제 집계한 날만 표시한다", () => {
  const { days } = report().trend;
  const month = dailySeries({ from: "2026-12-01", to: "2026-12-31", days });
  assert.equal(month.rows.length, 31);
  assert.deepEqual(month.rows[0], { date: "2026-12-01", metrics: null });
  assert.equal(month.rows[8].metrics.starts, 17);
  assert.deepEqual(dailySeries({ from: "0001-01-01", to, days }), { sparse: true, rows: days });
});

async function loadComponent(t, name) {
  const vite = await createServer({
    configFile: false, plugins: [vue()], appType: "custom", optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  });
  t.after(() => vite.close());
  return (await vite.ssrLoadModule("/src/components/" + name + ".vue")).default;
}

test("Vue 그래프에서 집계한 0건과 미집계일을 구분하고 일별 도달률을 읽을 수 있다", async t => {
  const Trend = await loadComponent(t, "StatisticsTrend");
  const { trend } = report();
  trend.to = "2026-12-12";
  trend.days.push({ date: "2026-12-11", metrics: empty });
  const html = await renderToString(createSSRApp(Trend, { trend }));
  assert.match(html, /집계 3일 \/ 4일/);
  assert.match(html, /2026-12-09 시작 17건, 마무리 도달 9건, 도달률 52.94%/);
  assert.match(html, /2026-12-11 시작 0건, 마무리 도달 0건, 도달률 —/);
  assert.match(html, /2026-12-12 미집계/);
});

test("기사 창을 닫자마자 필터를 바꾸거나 순위를 새로고침해도 이전 순위의 선택이 남지 않는다", async () => {
  const { state, load } = createStatistics(assert.fail, async path =>
    path.includes("provider=GLOBAL_VOICES") ? report("101") : report());
  await load(all);
  state.selectedIndex = 1;
  const filtered = load(overseas);
  assert.equal(state.selectedIndex, null);
  await filtered;
  assert.equal(state.report.items.length, 1);
  state.selectedIndex = 0;
  await load(overseas);
  assert.equal(state.selectedIndex, null);
});

function detail(toonId = "102") {
  const { display } = expected.find(row => row.toonId === "102" && row.from === from && row.to === to);
  return {
    article: { toonId }, trend: report("102").trend, display,
    ageGroups: ["10s", "20s", "30s", "40s", "50p"], reaggregationDates: [],
  };
}

test("기사 요청은 큰 ID와 적용 중인 필터를 보존하며 순위 페이지 조건을 제외한다", async () => {
  const id = "9223372036854775807";
  let path;
  const { state, load } = createArticleStatistics(assert.fail, async url => {
    path = url;
    return detail(id);
  });
  await load(id, { ...domestic, page: 1, size: 10 });
  assert.equal(path, "/api/admin/statistics/toons/9223372036854775807?from=2026-12-09&to=2026-12-10" +
    "&provider=POLICY_BRIEFING&category=POLICY");
  assert.equal(state.detail.article.toonId, id);
  assert.equal(state.detail.trend.totals.starts, 15);
  assert.deepEqual(state.detail.display.counts, [null, 6, null, null, null]);
});

test("기사 전환 즉시 이전 결과를 비우고 뒤늦은 성공과 인증 실패를 무시한다", async () => {
  const pending = [];
  let expired = false;
  const { state, load } = createArticleStatistics(() => { expired = true; }, () => {
    const request = Promise.withResolvers();
    pending.push(request);
    return request.promise;
  });
  const first = load("102", all);
  pending[0].resolve(detail());
  await first;
  assert.equal(state.detail.article.toonId, "102");
  const tasks = [load("101", all), load("102", all), load("103", all)];
  assert.equal(state.detail, null);
  pending[1].resolve(detail("101"));
  await tasks[0];
  assert.equal(state.loading, true);
  assert.equal(state.detail, null);
  pending[3].resolve(detail("103"));
  pending[2].reject({ status: 401 });
  await Promise.all(tasks);
  assert.equal(state.detail.article.toonId, "103");
  assert.equal(expired, false);
  assert.equal(state.loading, false);
});

test("상세 날짜 오류와 다른 기사·기간의 응답은 노출하지 않으며 404 후 재조회할 수 있다", async () => {
  const wrong = detail();
  wrong.trend.from = to;
  const answers = [detail("101"), wrong, null, detail()];
  const { state, load } = createArticleStatistics(assert.fail, async () => {
    const result = answers.shift();
    if (!result) throw { status: 404 };
    return result;
  });
  await load("102", { ...all, from: "2026-12-11" });
  assert.match(state.error, /시작일/);
  assert.equal(answers.length, 4);
  for (const message of [/일치하지/, /일치하지/, /기사를 찾을 수 없습니다/]) {
    await load("102", all);
    assert.match(state.error, message);
    assert.equal(state.detail, null);
  }
  await load("102", all);
  assert.equal(state.error, "");
  assert.equal(state.detail.article.toonId, "102");
});

test("상세 조회 도중 창을 닫거나 관리자 권한이 만료되면 결과를 폐기한다", async () => {
  for (const status of [401, 403, null]) {
    const pending = Promise.withResolvers();
    let expired = 0;
    let calls = 0;
    const { state, load, dispose } = createArticleStatistics(() => expired++, () => {
      calls++;
      return pending.promise;
    });
    const task = load("102", all);
    if (status) pending.reject({ status });
    else {
      dispose();
      pending.resolve(detail());
    }
    await task;
    await load("102", all);
    assert.equal(expired, status ? 1 : 0);
    assert.equal(calls, 1);
    assert.equal(state.detail, null);
    assert.equal(state.loading, false);
  }
});

test("연령대 화면에서 전체·일부 공개, 가림, 응답 없음, 빈 집계, 재집계를 구분한다", async t => {
  const Ages = await loadComponent(t, "AgeDistribution");
  const render = (display, extra = {}) => renderToString(createSSRApp(Ages, {
    detail: { ...detail(), display, ...extra },
  }));
  const visible = { status: "VISIBLE", counts: [5, 12, 8, 6, 5], respondents: 36,
    shares: [13.89, 33.33, 22.22, 16.67, 13.89] };
  const full = await render(visible);
  assert.match(full, /36명/);
  assert.match(full, /12명/);
  assert.match(full, /33\.33%/);

  const partial = await render(detail().display);
  assert.match(partial, /6명/);
  assert.doesNotMatch(partial, /10명|4명|%|width:/);
  assert.equal(partial.match(/표본 부족/g).length, 4);

  for (const [status, message] of [
    ["EMPTY", /시작한 기록이 없습니다/],
    ["NO_RESPONSES", /연령대 응답이 없습니다/],
    ["SUPPRESSED", /표본 부족/],
  ]) {
    const html = await render(expected.find(row => row.display?.status === status).display);
    assert.match(html, message);
    assert.doesNotMatch(html, /<dl|%/);
  }
  const legacy = await render(null, { reaggregationDates: [from] });
  assert.match(legacy, /재집계/);
  assert.match(legacy, /2026-12-09/);
  assert.doesNotMatch(legacy, /<dl|%/);

  // 계약과 다른 값이 섞여도 숨긴 인원이나 비율은 렌더링하지 않는다.
  const unsafe = { ...visible, counts: [1, 12, 8, 6, 5], respondents: 32 };
  assert.doesNotMatch(await render(unsafe), /<dl|32명|%/);
  assert.doesNotMatch(await render({ ...unsafe, status: "PARTIAL" }), /1명|32명|%/);
  assert.doesNotMatch(await render(visible, { ageGroups: ["unknown"] }), /<dl|%/);
});
