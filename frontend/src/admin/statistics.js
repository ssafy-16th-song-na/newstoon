import { reactive } from "vue";
import { adminApi } from "./api.js";

export const sources = {
  POLICY_BRIEFING: "정책브리핑", GLOBAL_VOICES: "Global Voices", BANK_OF_KOREA: "한국은행", NOAA: "NOAA",
};
export const categories = { POLICY: "정책", ECONOMY: "경제", IT: "IT·과학", SOCIETY: "사회", GLOBAL: "해외 외신" };
export const periods = { week: "최근 7일", month: "최근 30일", all: "전체", custom: "직접 설정" };
const dayMs = 86_400_000;
const dayInSeoul = new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Seoul" });
const timeInSeoul = new Intl.DateTimeFormat("sv-SE", {
  timeZone: "Asia/Seoul", dateStyle: "short", timeStyle: "medium",
});
const countFormat = new Intl.NumberFormat("ko-KR");
export const count = value => countFormat.format(value);
export const rate = value => value == null ? "—" : value.toFixed(2).replace(/\.00$/, "") + "%";
export const timestamp = value => value ? timeInSeoul.format(new Date(value)).replaceAll("-", ".") + " KST" : "시각 기록 없음";

export function dateRange(period, now = new Date()) {
  const to = dayInSeoul.format(now);
  // 전체 조회는 API가 받는 가장 이른 시작일을 사용한다.
  const from = period === "all" ? "0001-01-01"
    : dayInSeoul.format(new Date(now.getTime() - (period === "month" ? 29 : 6) * dayMs));
  return { from, to };
}

function validDate(day) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(day) || day.startsWith("0000")) return false;
  const date = new Date(day);
  return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === day;
}

// A missing day is not a zero. Long ranges use the recorded dates only.
export function dailySeries({ from, to, days }) {
  const first = Date.parse(from);
  const length = (Date.parse(to) - first) / dayMs + 1;
  if (length > 31) return { sparse: true, rows: days };
  const byDate = new Map(days.map(row => [row.date, row]));
  const rows = Array.from({ length }, (_, index) => {
    const date = new Date(first + index * dayMs).toISOString().slice(0, 10);
    return byDate.get(date) ?? { date, metrics: null };
  });
  return { sparse: false, rows };
}

export function createArticleStatistics(onUnauthorized, request = adminApi) {
  const state = reactive({ detail: null, loading: false, error: "" });
  let version = 0;
  let disposed = false;

  function dispose() {
    disposed = true;
    version++;
    state.detail = null;
    state.loading = false;
  }

  async function load(toonId, { from, to, provider, category }) {
    if (disposed) return;
    const current = ++version;
    state.detail = null;
    state.error = "";
    state.loading = false;
    if (!validDate(from) || !validDate(to) || from > to) {
      state.error = "조회할 시작일과 종료일을 확인해 주세요.";
      return;
    }
    state.loading = true;
    try {
      const query = new URLSearchParams({ from, to, provider, category });
      const result = await request("/api/admin/statistics/toons/" + encodeURIComponent(toonId) + "?" + query);
      if (current !== version) return;
      if (result?.article?.toonId !== toonId || result.trend?.from !== from || result.trend.to !== to ||
          !result.trend.totals || !Array.isArray(result.trend.days)) {
        throw new Error("선택한 기사 또는 기간과 통계 응답이 일치하지 않습니다.");
      }
      state.detail = result;
    } catch (error) {
      if (current !== version) return;
      if (error.status === 401 || error.status === 403) {
        dispose();
        onUnauthorized();
        return;
      }
      state.error = error.status === 404 ? "기사를 찾을 수 없습니다. 순위를 새로고침해 주세요."
        : error.message || "기사 통계를 불러오지 못했습니다.";
    } finally {
      if (current === version) state.loading = false;
    }
  }

  return { state, load, dispose };
}

export function createStatistics(onUnauthorized, request = adminApi) {
  const state = reactive({
    filters: { ...dateRange("week"), provider: "ALL", category: "ALL" },
    report: null, loading: false, error: "", page: 0, selectedIndex: null,
  });
  let version = 0;
  let disposed = false;

  async function load(filters = state.filters, page = 0) {
    if (disposed) return;
    const current = ++version;
    const { from, to, provider, category } = filters;
    const same = Object.keys(state.filters).every(key => filters[key] === state.filters[key]);
    state.filters = { from, to, provider, category };
    // The native dialog's close event may arrive after the ranking has changed.
    state.selectedIndex = null;
    state.page = same ? page : 0;
    if (!same) state.report = null;
    state.error = "";
    if (!validDate(from) || !validDate(to) || from > to) {
      state.error = "시작일과 종료일을 연도, 월, 일 순으로 입력하고 기간을 확인해 주세요.";
      state.loading = false;
      return;
    }
    state.loading = true;
    try {
      const query = new URLSearchParams({ ...state.filters, page: state.page, size: 10 });
      const report = await request("/api/admin/statistics?" + query);
      if (disposed || current !== version) return;
      if (report?.trend?.from !== from || report.trend.to !== to || !report.trend.totals ||
          !Array.isArray(report.trend.days) || !Array.isArray(report.items) || report.page !== state.page) {
        throw new Error("조회 조건과 통계 응답이 일치하지 않습니다.");
      }
      // A reaggregation can remove the last page while the console is open.
      if (!report.items.length && state.page > 0) return load(state.filters, 0);
      state.report = report;
    } catch (error) {
      if (disposed || current !== version) return;
      state.report = null;
      if (error.status === 401 || error.status === 403) {
        dispose();
        onUnauthorized();
        return;
      }
      state.error = error.message || "시청 통계를 불러오지 못했습니다.";
    } finally {
      if (current === version) state.loading = false;
    }
  }

  function dispose() {
    disposed = true;
    version++;
    state.selectedIndex = null;
    state.report = null;
    state.loading = false;
  }

  return { state, load, dispose };
}
