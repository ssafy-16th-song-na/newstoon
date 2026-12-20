import { reactive } from "vue";
import { adminApi } from "./api.js";
import { dateRange } from "./statistics.js";

export const groups = {
  EXECUTION: "실행별", ARTICLE: "기사별", DAY: "일별 추세", MODEL: "모델별", PURPOSE: "용도별",
};
export const purposes = { STORYBOARD: "대본", IMAGE: "이미지", CHAT: "문답", EMBEDDING: "임베딩" };
export const outcomes = {
  PENDING: "결과 대기", SUCCESS: "성공", REQUEST_FAILED: "통신 실패", INVALID_RESPONSE: "응답 검증 실패",
};
const reasons = {
  CREDIT_UNVERIFIED: "팀 잔액과 최대 차감액 확인 필요", REVIEW_REQUIRED: "공급자 수신 확인 필요",
  INVALID_RESPONSE: "응답 검증 실패", GMS_DISABLED: "GMS 실행 비활성화", LIMIT_EXCEEDED: "실행 한도 초과",
  INPUT_LIMIT_EXCEEDED: "입력 한도 초과", CHECKPOINT_MISSING: "재개 자료 없음", RETRY_REQUIRED: "기존 실행 재개 필요",
};
export const reasonLabel = code => reasons[code] ?? code;
export const defaultFilters = () => ({
  ...dateRange("week"), executionId: "", articleId: "", model: "", purpose: "", provider: "",
});

export function groupLabel(group, key) {
  if (key === "UNSAVED") return "기사 저장 전";
  if (key === "UNASSIGNED") return "미지정";
  if (group === "PURPOSE") return purposes[key] ?? key;
  return group === "EXECUTION" || group === "ARTICLE" ? "#" + key : key;
}

export function amounts(totals) {
  const lines = Object.entries(totals.costs).map(([unit, amount]) =>
    amount + " " + (unit === "CREDIT" ? "크레딧" : unit));
  if (totals.unknownCount > 0) lines.push("미확인 " + totals.unknownCount + "건");
  return lines.length ? lines : ["—"];
}

function validId(id) {
  return !id || (/^[1-9]\d{0,18}$/.test(id) && BigInt(id) <= 9223372036854775807n);
}

function validDate(text) {
  return /^\d{4}-\d{2}-\d{2}$/.test(text) && !text.startsWith("0000") &&
    Number.isFinite(Date.parse(text)) && new Date(text).toISOString().slice(0, 10) === text;
}

export function createUsage(unauthorized, request = adminApi) {
  const state = reactive({
    filters: defaultFilters(), group: "EXECUTION", page: 0, report: null,
    loading: false, error: "", forbidden: false, invalid: false,
  });
  let version = 0;

  async function load(filters = state.filters, group = state.group, page = 0) {
    const n = ++version;
    const next = { ...filters };
    Object.assign(state, { error: "", forbidden: false, loading: false, invalid: false, report: null });
    if (!validDate(next.from) || !validDate(next.to) || next.from > next.to ||
        Date.parse(next.to) - Date.parse(next.from) > 30 * 86400000) {
      state.invalid = true;
      state.error = "시작일부터 종료일까지 1~31일로 설정해 주세요.";
      return;
    }
    if (!validId(next.executionId) || !validId(next.articleId) ||
        (next.model && !/^[a-zA-Z0-9._:/-]{1,128}$/.test(next.model))) {
      state.invalid = true;
      state.error = "실행·기사 ID는 양의 정수로, 모델명은 공백 없이 입력해 주세요.";
      return;
    }

    Object.assign(state, { filters: next, group, page, loading: true });
    const query = new URLSearchParams({ groupBy: group, page, size: group === "DAY" ? 31 : 10 });
    for (const field of Object.keys(defaultFilters())) if (next[field]) query.set(field, next[field]);
    try {
      const data = await request("/api/admin/ai/usage?" + query);
      if (n === version) state.report = data;
    } catch (error) {
      if (n !== version) return;
      if (error.status === 401) return unauthorized();
      state.forbidden = error.status === 403;
      state.invalid = error.status === 400;
      state.error = state.forbidden ? "관리자만 사용량을 확인할 수 있습니다."
        : state.invalid ? "조회 기간과 필터를 확인해 주세요." : "사용량을 불러오지 못했습니다.";
    } finally {
      if (n === version) state.loading = false;
    }
  }
  return { state, load, dispose: () => { version++; } };
}
