import { reactive } from "vue";
import { adminApi } from "./api.js";

export const providers = { POLICY_BRIEFING: "정책브리핑", GLOBAL_VOICES: "Global Voices" };
export const states = {
  STARTING: "준비 중", STARTED: "진행 중", STOPPING: "중단 중", STOPPED: "중단",
  COMPLETED: "완료", FAILED: "실패", ABANDONED: "종료", UNKNOWN: "확인 필요",
  MOCK_COMPLETED: "모의 완료", PUBLISHED: "게시 완료", NO_CANDIDATE: "적격 기사 없음",
  BLOCKED: "실행 차단", PASSED: "통과", IN_PROGRESS: "검증 중", INCOMPLETE: "미완료",
};
export const active = run => ["STARTING", "STARTED", "STOPPING"].includes(run?.status);
const validId = id => typeof id === "string" && /^[1-9]\d{0,18}$/.test(id) && BigInt(id) <= 9223372036854775807n;

export function publicPath(run) {
  const g = run?.generation;
  if (run?.status !== "COMPLETED" || run.result !== "PUBLISHED" ||
      g?.mode !== "GMS" || g.published !== true || !validId(g.toonId)) return null;
  return "/toons/" + g.toonId;
}

export function retryable(run) {
  return run?.status === "FAILED" && ["MOCK", "GMS"].includes(run.generation?.mode)
    && !run.generation.retryExecutionId
    && !run.generation.calls.some(call => call.outcome === "INVALID_RESPONSE");
}

export function stages(run) {
  const g = run.generation;
  const current = name => run.steps.find(step => step.name === name)?.status;
  const waiting = active(run) ? "대기" : "미실행";
  const selected = { NEW: "신규", CORRECTION: "정정" }[g.selection];
  return [
    ["수집", g.collected != null ? g.collected + "건" : states[current("collect")] ?? waiting],
    ["판정", selected ?? (run.result === "NO_CANDIDATE" ? "미선정" : waiting)],
    ["대본", states[g.storyboardStatus] ?? waiting],
    ["이미지", g.completedCuts + "/4"],
    ["검증", states[g.validationStatus] ?? waiting],
    ["게시", publicPath(run) ? "공개" : g.mode === "MOCK" ? "모의 전용"
      : run.status === "FAILED" ? "미게시" : states[current("publish")] ?? waiting],
  ];
}

const historyApi = "/api/admin/batch/executions";
const list = (page, status, size = 6) => historyApi + "?" + new URLSearchParams({
  page, size, ...(status && { status }),
});

// Keep the UUID across an uncertain response, including a reload. Never replay automatically.
async function launch(api, storage, body) {
  const slot = "nt.batch." + (body.date ? "statistics." + body.date : body.provider + "." + body.mode);
  const key = storage.getItem(slot) || crypto.randomUUID();
  storage.setItem(slot, key);
  try {
    const receipt = await api(body.date ? "/api/batch/statistics" : "/api/batch/run", body, key);
    if (!validId(receipt.executionId)) throw new Error("접수 응답을 확인할 수 없습니다.");
    storage.removeItem(slot);
    return receipt;
  } catch (error) {
    if (error.status >= 400 && error.status < 500) storage.removeItem(slot);
    throw error;
  }
}

export function createBatchConsole(emit, api = adminApi, storage = sessionStorage) {
  const state = reactive({
    page: 0, status: "", records: null, detail: null, runningId: null, gms: false,
    loading: true, submitting: false, error: "", message: "",
  });
  let sequence = 0;
  let timer;
  let disposed = false;
  let selected = null;

  function stop() {
    sequence++;
    clearTimeout(timer);
  }

  function unauthorized(error) {
    if (![401, 403].includes(error.status)) return false;
    dispose();
    emit("unauthorized");
    return true;
  }

  // Only poll the active execution. Re-read the filtered page and counts on completion.
  async function poll(request, id) {
    if (request !== sequence) return;
    try {
      const row = await api(historyApi + "/" + id);
      if (request !== sequence) return;
      if (row.executionId !== id || (!row.generation && !row.statistics)) throw new Error("실행 정보를 확인할 수 없습니다.");
      if (!active(row)) return refresh();
      state.error = "";
      if (id === selected) state.detail = row;
      if (state.status && state.status !== row.status && state.records.items.some(r => r.executionId === id)) {
        return refresh();
      }
      state.records.items = state.records.items.map(item => item.executionId === id ? row : item);
      timer = setTimeout(() => poll(request, id), 2000);
    } catch (error) {
      if (request !== sequence || unauthorized(error)) return;
      state.error = error.message;
      if (error.status !== 404) timer = setTimeout(() => poll(request, id), 5000);
    }
  }

  async function refresh(id = selected, page = state.page, status = state.status) {
    if (disposed || state.submitting) return;
    stop();
    const request = sequence;
    const same = id === selected && state.page === page && state.status === status;
    if (id !== selected) state.detail = null;
    if (!same) state.message = "";
    selected = id;
    state.page = page;
    state.status = status;
    state.loading = true;
    state.error = "";
    try {
      const rows = api(list(page, status));
      const [records, latest, failed, options, detail] = await Promise.all([
        rows, page || status ? api(list(0, "", 1)) : rows,
        status === "FAILED" ? rows : api(list(0, "FAILED", 1)),
        api("/api/batch/options"), id ? api(historyApi + "/" + id) : null,
      ]);
      if (request !== sequence) return;
      if (id && (detail?.executionId !== id || (!detail.generation && !detail.statistics))) {
        throw new Error("배치 실행 내역을 확인해 주세요.");
      }
      const running = [detail, ...latest.items, ...records.items].find(active);
      state.records = records;
      state.detail = detail;
      state.runningId = running?.executionId ?? null;
      state.gms = options.gmsEnabled === true;
      emit("failedCount", failed.totalElements);
      if (running) timer = setTimeout(() => poll(request, running.executionId), 2000);
    } catch (error) {
      if (request !== sequence || unauthorized(error)) return;
      state.error = error.message;
      if (!same) state.records = null;
      if (state.runningId && error.status !== 404) timer = setTimeout(() => refresh(), 5000);
    } finally {
      if (request === sequence) state.loading = false;
    }
  }

  function locked() {
    return disposed || state.submitting || !!state.runningId || state.loading || !!state.error;
  }

  async function submit({ provider, mode, retryId, confirmed, notSent }) {
    if (locked() || !Object.hasOwn(providers, provider) || !["GMS", "MOCK"].includes(mode)) return;
    if (mode === "GMS" && (!state.gms || !confirmed)) return;
    const run = state.detail;
    if (retryId && (retryId !== run?.executionId || !retryable(run) ||
        run.generation.mode !== mode || run.generation.provider !== provider ||
        (run.generation.reviewRequired && !notSent))) return;

    return send(() => retryId
      ? api("/api/batch/executions/" + retryId + "/retry",
          { mode, ...(run.generation.reviewRequired && { confirmNotSent: true }) })
      : launch(api, storage, { provider, mode }));
  }

  async function aggregate(date) {
    if (locked() || !/^\d{4}-\d{2}-\d{2}$/.test(date)) return;
    return send(() => launch(api, storage, { date }));
  }

  async function send(start) {
    stop();
    state.submitting = true;
    state.message = "";
    let id;
    try {
      const receipt = await start();
      if (!validId(receipt.executionId)) throw new Error("접수 결과를 확인해 주세요.");
      id = receipt.executionId;
    } catch (error) {
      if (disposed || unauthorized(error)) return;
      if (error.status === 409 && ["ALREADY_RUNNING", "ALREADY_RETRIED"].includes(error.code)
          && validId(error.executionId)) {
        id = error.executionId;
      } else {
        state.message = error.message + (error.status && error.status < 500 ? ""
          : " 접수 여부를 확인한 뒤 같은 조건으로 다시 요청해 주세요.");
      }
    } finally {
      state.submitting = false;
    }
    if (disposed) return;
    if (id) {
      state.runningId = id;
      state.status = "";
      state.page = 0;
      if (id !== selected) return emit("select", id);
    }
    // An idempotent replay can point to the execution already on screen.
    await refresh(id ?? selected);
  }

  function dispose() {
    disposed = true;
    stop();
  }

  return { state, refresh, submit, aggregate, locked, dispose };
}
