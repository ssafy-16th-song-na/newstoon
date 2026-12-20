import { reactive } from "vue";

export function voteTotals(poll, choice) {
  const a = poll.optionACount + (!poll.persisted && choice === "A" ? 1 : 0);
  const b = poll.optionBCount + (!poll.persisted && choice === "B" ? 1 : 0);
  const total = a + b;
  const pctA = total ? Math.round(a * 100 / total) : 0;
  return { total, pctA, pctB: total ? 100 - pctA : 0 };
}

export function createPoll({ login, expired, notify, request = fetch }) {
  const state = reactive({ poll: null, choice: null, busy: false, failed: false });
  let context;
  function open(id, token, userId, category) {
    context = { id, token, category, key: token && userId ? "newstoon:vote:" + userId + ":" + id : null };
    Object.assign(state, { poll: null, choice: null, busy: false, failed: false });
    if (!id) return;
    return sync();
  }

  async function sync(choice) {
    const current = context;
    if (!current?.id || state.busy) return;
    if (choice && !current.token) return login();
    const { id, token, key } = current;
    state.busy = true;
    state.failed = false;
    try {
      const headers = token ? { Authorization: "Bearer " + token } : {};
      const res = await request("/api/toons/" + id + "/poll", {
        method: choice ? "POST" : "GET", signal: AbortSignal.timeout(12000), redirect: "error",
        headers: choice ? { ...headers, "Content-Type": "application/json" } : headers,
        body: choice ? JSON.stringify({ choice }) : undefined,
      });
      if (context !== current) return;
      if (res.status === 401 && token) return expired();
      if (!res.ok) throw new Error();
      const data = await res.json();
      if (context !== current) return;
      if (data.toonId !== id || ![null, "A", "B"].includes(data.choice) ||
          (choice && choice !== data.choice) || (!token && data.choice) ||
          ![data.optionACount, data.optionBCount].every(n => Number.isSafeInteger(n) && n >= 0)) throw new Error();
      const topic = {
        POLICY: "이 정책의 시행 결과", GLOBAL: "이 해외 소식의 후속 보도",
        ECONOMY: "생활경제에 미칠 영향", IT: "이 기술의 활용 사례", SOCIETY: "관련 현장의 목소리",
      }[current.category] ?? "이 소식의 후속 보도";
      state.poll = { persisted: true, question: topic + ", 더 궁금한가요?",
        optionALabel: "더 보고 싶어요", optionBLabel: "지금도 충분해요",
        optionACount: data.optionACount, optionBCount: data.optionBCount };
      state.choice = data.choice;
      if (key) {
        try {
          if (data.choice) localStorage.setItem(key, data.choice);
          else localStorage.removeItem(key);
        } catch { /* The server is authoritative even when browser storage is blocked. */ }
      }
      if (choice) notify("의견이 반영됐습니다.");
    } catch {
      if (context !== current) return;
      state.failed = true;
      if (key && !state.poll) {
        try {
          const saved = localStorage.getItem(key);
          if (["A", "B"].includes(saved)) state.choice = saved;
        } catch { /* Optional cache. */ }
      }
      if (choice) notify("투표를 확인하지 못했습니다. 다시 조회해 주세요.");
    } finally {
      if (context === current) state.busy = false;
    }
  }
  return { state, open, sync };
}
