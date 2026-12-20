import test from "node:test";
import assert from "node:assert/strict";
import { once } from "node:events";
import express from "express";
import { adminProxy } from "../adminProxy.js";
import { amounts, createUsage, groupLabel, reasonLabel } from "../src/admin/usage.js";
import { adminRoute } from "../src/admin/route.js";
import { createBatchConsole, publicPath, stages, retryable } from "../src/admin/batch.js";

const big = "9223372036854775807";
const mock = { mode: "MOCK", provider: "POLICY_BRIEFING" };
const gms = { mode: "GMS", provider: "GLOBAL_VOICES" };
function run(status, result, fields = {}) {
  return {
    executionId: big, status, result, steps: [],
    generation: { ...gms, completedCuts: 2, calls: [], ...fields },
  };
}

function fixture(t, { enabled = true, row = null, post, get, storage = new Map() } = {}) {
  const calls = [], events = [];
  const send = async (path, body, key) => {
    calls.push({ path, body, key });
    if (body) return post(path, body, key);
    if (path === "/api/batch/options") return { gmsEnabled: enabled };
    if (path.includes("?")) return { items: row ? [row] : [], totalElements: row ? 1 : 0 };
    return get ? get(path) : row;
  };
  const app = createBatchConsole((...args) => events.push(args), send, {
    getItem: id => storage.get(id), setItem: (id, value) => storage.set(id, value),
    removeItem: id => storage.delete(id),
  });
  t.after(app.dispose);
  return { ...app, events, calls, writes: () => calls.filter(c => c.body) };
}

test("통계 접수는 날짜만 보내고 응답 유실 시 같은 날짜의 키를 재사용한다", async t => {
  const storage = new Map();
  const lost = fixture(t, { storage, post: () => { throw new Error("offline"); } });
  await lost.refresh();
  await lost.aggregate("");
  await Promise.all([lost.aggregate("2026-12-09"), lost.aggregate("2026-12-09")]);
  assert.equal(lost.writes().length, 1);
  const app = fixture(t, { storage, post: () => ({ executionId: big }) });
  await app.refresh();
  await app.aggregate("2026-12-09");
  assert.deepEqual(app.writes(), lost.writes());
  const [request] = app.writes();
  assert.equal(request.path, "/api/batch/statistics");
  assert.deepEqual(request.body, { date: "2026-12-09" });
  assert.equal(storage.size, 0);
  assert.deepEqual(app.events.at(-1), ["select", big]);
});

test("생성 전용 필터 없이 통계 상세와 완료 실적을 다시 조회한다", async t => {
  t.mock.timers.enable({ apis: ["setTimeout"] });
  const row = {
    executionId: big, jobName: "dailyViewStatisticsJob", status: "STARTED", generation: null,
    statistics: { date: "2026-12-09", starts: null, finishes: null }, steps: [],
  };
  const app = fixture(t, { row });
  await app.refresh(big);
  assert.ok(app.calls.every(c => !c.path.includes("jobName=")));
  assert.equal(app.state.runningId, big);
  assert.equal(app.state.detail.statistics.date, "2026-12-09");
  await app.submit(mock);
  await app.aggregate("2026-12-10");
  assert.equal(app.writes().length, 0);
  row.status = "COMPLETED";
  row.statistics = { date: "2026-12-09", starts: 17, finishes: 9 };
  t.mock.timers.tick(2000);
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(app.locked(), false);
  assert.equal(app.state.detail.statistics.finishes, 9);
  assert.ok(app.calls.filter(c => c.path.endsWith("/" + big)).length >= 3);
  assert.equal(publicPath(row), null);
  assert.equal(retryable({ ...row, status: "FAILED" }), false);
});

test("관리자 탭과 실행 번호는 새로고침해도 정밀도를 잃지 않는다", () => {
  assert.deepEqual(adminRoute("/admin"), { tab: "batch", id: null });
  assert.deepEqual(adminRoute("/admin/batch/" + big), { tab: "batch", id: big });
  for (const tab of ["notices", "members", "stats", "usage"]) {
    assert.equal(adminRoute("/admin/" + tab).tab, tab);
    assert.equal(adminRoute("/admin/" + tab + "/2"), null);
  }
  for (const suffix of ["-1", "0", "1/x", "invalid"]) assert.equal(adminRoute("/admin/batch/" + suffix), null);
});

test("실제 게시에 성공한 공개본에만 링크를 제공한다", () => {
  const row = run("COMPLETED", "PUBLISHED", { published: true, toonId: big, completedCuts: 4 });
  assert.equal(publicPath(row), "/toons/" + big);
  for (const result of ["MOCK_COMPLETED", "NO_CANDIDATE", "FAILED", "BLOCKED"]) {
    assert.equal(publicPath({ ...row, result }), null);
  }
  assert.equal(publicPath({ ...row, status: "STARTED" }), null);
  for (const fields of [{ mode: "MOCK" }, { published: false }, { toonId: "0" }, { toonId: "9223372036854775808" }]) {
    assert.equal(publicPath({ ...row, generation: { ...row.generation, ...fields } }), null);
  }
});

test("진행 중 한 건만 갱신하고 종료·화면 이탈 후에는 중지한다", async t => {
  t.mock.timers.enable({ apis: ["setTimeout"] });
  const row = run("STARTED", "STARTED", { collected: 1, selection: "NEW", storyboardStatus: "COMPLETED",
    validationStatus: "IN_PROGRESS" });
  let current = row;
  const app = fixture(t, { get: () => current });
  await app.refresh(big);
  assert.deepEqual(stages(app.state.detail).map(pair => pair[1]), ["1건", "신규", "완료", "2/4", "검증 중", "대기"]);
  await app.submit(mock);
  assert.equal(app.writes().length, 0);
  const count = app.calls.length;
  current = run("STARTED", "STARTED", { completedCuts: 3 });
  t.mock.timers.tick(2000);
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(app.calls.length, count + 1);
  assert.equal(app.state.detail.generation.completedCuts, 3);
  current = run("FAILED", "FAILED");
  t.mock.timers.tick(2000);
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(app.state.detail.result, "FAILED");
  assert.equal(app.locked(), false);
  const done = app.calls.length;
  t.mock.timers.tick(6000);
  assert.equal(app.calls.length, done);
  current = row;
  await app.refresh(big);
  app.dispose();
  const left = app.calls.length;
  t.mock.timers.tick(6000);
  assert.equal(app.calls.length, left);
});

test("접수 중 중복 클릭을 막고 유실된 요청은 다시 열어도 같은 키를 쓴다", async t => {
  const storage = new Map();
  const lost = fixture(t, { storage, post: () => { throw new Error("timeout"); } });
  await lost.refresh();
  await Promise.all([lost.submit(mock), lost.submit(mock)]);
  assert.equal(lost.writes().length, 1);
  assert.match(lost.state.message, /접수 여부/);
  const app = fixture(t, { storage, post: () => ({ executionId: big }) });
  await app.refresh();
  await app.submit(mock);
  assert.deepEqual(app.writes(), lost.writes());
  assert.match(app.writes()[0].key, /^[0-9a-f-]{36}$/);
  assert.equal(storage.size, 0);
  assert.deepEqual(app.events.at(-1), ["select", big]);
});

test("GMS는 서버 설정과 명시적 동의가 모두 필요하다", async t => {
  for (const enabled of [true, false]) {
    const app = fixture(t, { enabled, post: () => ({ executionId: big }) });
    await app.refresh();
    await app.submit(gms);
    assert.equal(app.writes().length, 0);
    await app.submit({ ...gms, confirmed: true });
    assert.deepEqual(app.writes().map(w => w.body), enabled ? [gms] : []);
  }
});

test("수신 확인을 거친 동일 모드 재실행과 409 기존 실행으로의 이동", async t => {
  const row = run("FAILED", "FAILED", { reviewRequired: true });
  const app = fixture(t, { row, post: () => {
    throw Object.assign(new Error(), { code: "ALREADY_RETRIED", status: 409, executionId: "27" });
  } });
  await app.refresh(big);
  const request = { ...gms, confirmed: true, retryId: big };
  await app.submit(request);
  await app.submit({ ...request, mode: "MOCK", notSent: true });
  assert.equal(app.writes().length, 0);
  await app.submit({ ...request, notSent: true });
  assert.deepEqual(app.writes(), [{ path: "/api/batch/executions/" + big + "/retry",
    body: { mode: "GMS", confirmNotSent: true }, key: undefined }]);
  assert.deepEqual(app.events.at(-1), ["select", "27"]);
  assert.equal(retryable(run("FAILED", "FAILED", { calls: [{ outcome: "INVALID_RESPONSE" }] })), false);
  assert.equal(retryable(run("FAILED", "BLOCKED", { retryExecutionId: "5" })), false);
});

test("뒤늦게 도착한 다른 실행 응답을 무시하고 권한 만료 시 조회를 멈춘다", async t => {
  const old = Promise.withResolvers();
  const app = fixture(t, { get: path => {
    if (path.endsWith("/1")) return old.promise;
    if (path.endsWith("/2")) throw Object.assign(new Error(), { status: 403 });
    return run("COMPLETED", "NO_CANDIDATE");
  } });
  const first = app.refresh("1");
  await app.refresh(big, 2, "COMPLETED");
  old.resolve({ ...run("STARTED", "STARTED"), executionId: "1" });
  await first;
  assert.equal(app.state.detail.executionId, big);
  assert.ok(app.calls.some(c => c.path.includes("page=2") && c.path.includes("status=COMPLETED")));
  await app.refresh("2");
  assert.deepEqual(app.events.at(-1), ["unauthorized"]);
  assert.ok(app.locked());
});

test("사용량은 단위별 금액, 0, 비용 미확인과 전송 전 차단을 구분한다", () => {
  assert.deepEqual(amounts({ costs: { CREDIT: "0", USD: "0.000000000001" }, unknownCount: 2 }),
    ["0 크레딧", "0.000000000001 USD", "미확인 2건"]);
  assert.deepEqual(amounts({ costs: {}, unknownCount: 0 }), ["—"]);
  assert.deepEqual(amounts({ costs: {}, unknownCount: 1 }), ["미확인 1건"]);
  assert.equal(groupLabel("ARTICLE", "UNSAVED"), "기사 저장 전");
  assert.equal(groupLabel("EXECUTION", big), "#" + big);
  assert.match(reasonLabel("CREDIT_UNVERIFIED"), /확인 필요/);
});

test("GMS 실행 한도와 기사·기간 필터를 보존하고 이전 응답을 버린다", async () => {
  const calls = [];
  let finish;
  const delayed = new Promise(resolve => { finish = resolve; });
  const execution = { executionId: big, blockedReason: "CREDIT_UNVERIFIED",
    storyboard: { allowed: 1, used: 1, remaining: 0 }, images: { allowed: 4, used: 2, remaining: 2 } };
  const page = { execution, items: [{ key: "9", totals: { attempts: 3, failed: 1, retries: 1 } }] };
  const { state, load } = createUsage(assert.fail, async path => {
    calls.push(new URL(path, "http://localhost").searchParams);
    return calls.length === 1 ? delayed : page;
  });
  const old = load();
  assert.equal(state.loading, true);
  const filters = { from: "2026-12-01", to: "2026-12-31", executionId: big, purpose: "IMAGE",
    provider: "GLOBAL_VOICES", articleId: "9", model: "img-1", ignored: "PRIVATE" };
  await load(filters, "ARTICLE", 1);
  assert.deepEqual(Object.fromEntries(calls[1]), { groupBy: "ARTICLE", page: "1", size: "10",
    from: filters.from, to: filters.to, executionId: big, articleId: "9", model: "img-1",
    purpose: "IMAGE", provider: "GLOBAL_VOICES" });
  finish({ items: [] });
  await old;
  assert.equal(state.report.items[0].totals.failed, 1);
  assert.deepEqual(state.report.execution, execution);
  await load(state.filters, "DAY");
  assert.equal(calls[2].get("size"), "31");
  assert.equal(calls[2].get("page"), "0");
  assert.equal(calls[2].get("executionId"), big);
  for (const invalid of [{ to: "2027-01-01" }, { to: "2026-02-29" }, { articleId: "9223372036854775808" },
    { executionId: "0" }, { model: "a b" }]) {
    await load({ ...filters, ...invalid });
    assert.equal(state.invalid, true);
    assert.equal(state.report, null);
  }
  assert.equal(calls.length, 3);
});

test("사용량의 재시도·빈 결과·권한 없음·인증 만료를 구별한다", async () => {
  let expired = 0;
  let status = 503;
  const { state, load } = createUsage(() => expired++, async () => {
    if (status) throw Object.assign(new Error("PRIVATE"), { status });
    return { items: [], totalElements: 0 };
  });
  await load();
  assert.match(state.error, /불러오지/);
  assert.doesNotMatch(state.error, /PRIVATE/);
  status = 0;
  await load();
  assert.equal(state.report.totalElements, 0);
  assert.equal(state.error, "");
  status = 403;
  await load();
  assert.equal(state.forbidden, true);
  assert.equal(state.report, null);
  status = 401;
  await load();
  assert.equal(expired, 1);
  assert.equal(state.loading, false);
});

test("프록시는 관리자만 허용하고 JWT를 숨기며 로그아웃 후 기존 세션을 거절한다", async t => {
  const upstream = [];
  const app = express();
  app.use(express.json(), adminProxy(async (url, init) => {
    upstream.push({ url, ...init });
    if (url.endsWith("/login")) {
      const { email, password } = JSON.parse(init.body);
      assert.equal(password, "  fixture  ");
      return Response.json({ user: { email, role: email === "admin@example.test" ? "ADMIN" : "USER" },
        accessToken: "fixture-token", expiresIn: 1800 });
    }
    return Response.json({ executionId: "27" }, { status: 202 });
  }));
  const server = app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => server.close());
  const base = "http://127.0.0.1:" + server.address().port;
  const headers = { "X-NewsToon-Admin": "1", "Content-Type": "application/json" };
  const post = (path, body, extra) => fetch(base + path, {
    method: "POST", headers: { ...headers, ...extra }, body: JSON.stringify(body),
  });
  const login = email => post("/api/admin/auth/login", { email, password: "  fixture  " });
  assert.equal((await login("reader@example.test")).status, 401);
  const signed = await login("admin@example.test");
  assert.deepEqual(await signed.json(), { adminEmail: "admin@example.test" });
  const cookie = signed.headers.get("set-cookie");
  assert.match(cookie, /HttpOnly; SameSite=Strict/);
  assert.ok(!cookie.includes("fixture-token"));
  const session = { Cookie: cookie.split(";")[0], "Idempotency-Key": crypto.randomUUID() };
  assert.equal((await post("/api/batch/run", mock, { ...session, Origin: "https://other.test" })).status, 403);
  assert.equal((await post("/api/batch/run", mock, { ...session, "X-NewsToon-Admin": "" })).status, 403);
  assert.equal((await post("/api/batch/other", mock, session)).status, 404);
  assert.equal((await post("/api/batch/run", mock, session)).status, 202);
  assert.equal(upstream.length, 3);
  assert.equal(upstream[2].url, "http://127.0.0.1:8080/api/batch/run");
  assert.deepEqual(upstream[2].headers, { Authorization: "Bearer fixture-token",
    "Content-Type": "application/json", "Idempotency-Key": session["Idempotency-Key"] });
  const stats = "/api/batch/statistics";
  const day = { date: "2026-12-09" };
  assert.equal((await post(stats, day)).status, 401);
  assert.equal((await post(stats, day, { ...session, Origin: "https://other.test" })).status, 403);
  assert.equal((await post(stats, day, session)).status, 202);
  assert.equal(upstream.at(-1).url, "http://127.0.0.1:8080" + stats);
  assert.deepEqual(upstream.at(-1).headers, upstream[2].headers);
  assert.deepEqual(JSON.parse(upstream.at(-1).body), day);
  const report = "/api/admin/statistics";
  const query = "?from=2026-12-09&to=2026-12-10&category=POLICY";
  const usage = "/api/admin/ai/usage";
  assert.equal((await post(usage, day, session)).status, 404);
  assert.equal((await fetch(base + usage + "/raw", { headers: { ...headers, ...session } })).status, 404);
  for (const path of [report, report + "/toons/" + big, usage]) {
    assert.equal((await fetch(base + path, { headers })).status, 401);
    const response = await fetch(base + path + query, { headers: { ...headers, ...session } });
    assert.equal(response.headers.get("cache-control"), "no-store");
    assert.equal(upstream.at(-1).method, "GET");
    assert.deepEqual(upstream.at(-1).headers, { Authorization: "Bearer fixture-token" });
    assert.equal(upstream.at(-1).url, "http://127.0.0.1:8080" + path + query);
  }
  assert.equal((await post(report, day, session)).status, 404);
  assert.equal((await fetch(base + report + "/raw", { headers: { ...headers, ...session } })).status, 404);
  assert.equal((await post("/api/admin/auth/logout", {}, session)).status, 204);
  assert.equal((await post("/api/batch/run", mock, session)).status, 401);
});

test("다른 관리자의 실행과 겹치면 기존 ID를 추적하고 재접수를 막는다", async t => {
  const app = fixture(t, { post: () => {
    throw Object.assign(new Error(), { code: "ALREADY_RUNNING", status: 409, executionId: big });
  } });
  await app.refresh();
  await app.submit(mock);
  assert.deepEqual(app.events.at(-1), ["select", big]);
  assert.equal(app.state.runningId, big);
  await app.submit(mock);
  assert.equal(app.writes().length, 1);
});

test("조회 실패 시 새 실행은 잠그고 수동 조회로 복구한다", async t => {
  let offline = true;
  const app = fixture(t, { get: () => {
    if (offline) throw new Error("연결 실패");
    return run("COMPLETED", "MOCK_COMPLETED", mock);
  } });
  await app.refresh(big);
  assert.equal(app.state.error, "연결 실패");
  assert.ok(app.locked());
  offline = false;
  await app.refresh();
  assert.equal(app.state.detail.executionId, big);
  assert.equal(app.locked(), false);
});
