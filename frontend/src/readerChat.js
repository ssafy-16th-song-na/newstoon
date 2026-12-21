import { reactive, ref, watch } from "vue";

export function publicId(id) {
  return typeof id === "string" && /^[1-9]\d{0,18}$/.test(id) && BigInt(id) <= 9223372036854775807n;
}

function validSource(source, index) {
  if (source?.number !== index + 1 || !["ARTICLE", "SUPPLEMENT"].includes(source.kind) ||
      ![source.title, source.publisher, source.locator, source.url].every(s => typeof s === "string" && s.trim())) {
    return false;
  }
  const link = new URL(source.url);
  return link.protocol === "https:" && !link.username && !link.password;
}

export async function askArticle(id, question, signal, request = fetch) {
  if (!publicId(id)) throw new Error();
  const response = await request("/api/toons/" + id + "/chat", {
    method: "POST", signal, redirect: "error",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ question }),
  });
  if (!response.ok) throw Object.assign(new Error(), { status: response.status });
  const data = await response.json();
  const { answer, citations, status } = data;
  if (data.toonId !== id || !["LOCAL", "GMS"].includes(data.answerType) || typeof answer !== "string" ||
      !answer.trim() || !Array.isArray(citations)) throw new Error();

  if (status === "INSUFFICIENT_EVIDENCE" && !citations.length) {
    return { text: answer, citations, label: "근거 부족" };
  }
  if (status !== "ANSWERED" || !citations.every(validSource)) throw new Error();
  if (data.answerType === "LOCAL") {
    if (!citations.length) throw new Error();
    return { text: answer, citations, label: "로컬 발췌" };
  }
  return { text: answer, citations, label: citations.length ? "AI 답변" : "AI 배경 설명" };
}

// The chat API accepts one question. Keep the full question and count the cut text in its limit.
export function questionWithCut(value, cut) {
  if (!cut) return value;
  const quote = [...cut.primaryDialogue.trim()];
  const excerpt = quote.length > 85 ? quote.slice(0, 84).join("") + "…" : quote.join("");
  return `[${cut.cutOrder}컷] "${excerpt}"\n${value}`;
}

export function validQuestion(value) {
  return Boolean(value.trim()) && [...value].length <= 300;
}

export async function loadSuggestions(id, signal, request = fetch) {
  if (!publicId(id)) throw new Error();
  const response = await request("/api/toons/" + id + "/chat/suggestions", {
    signal, redirect: "error", cache: "no-store",
  });
  if (!response.ok) throw new Error();
  const { toonId, questions } = await response.json();
  if (toonId !== id || !Array.isArray(questions) ||
      !questions.every(q => typeof q === "string" && validQuestion(q))) throw new Error();
  return [...new Set(questions.map(q => q.trim()))];
}

// 기사 질문 패널을 열었을 때만 불러온다. 추천 요청은 직접 입력한 질문과 독립적이다.
export function useChatSuggestions(currentId, load = loadSuggestions) {
  const state = reactive({ status: "empty", questions: [] });
  const attempt = ref(0);
  watch([currentId, attempt], async ([id], _, onCleanup) => {
    state.questions = [];
    if (!publicId(id)) {
      state.status = "empty";
      return;
    }
    const controller = new AbortController();
    onCleanup(() => controller.abort());
    state.status = "loading";
    try {
      const questions = await load(id, AbortSignal.any([controller.signal, AbortSignal.timeout(12000)]));
      if (controller.signal.aborted) return;
      state.questions = questions;
      state.status = questions.length ? "ready" : "empty";
    } catch {
      if (!controller.signal.aborted) state.status = "error";
    }
  }, { immediate: true, flush: "sync" });
  return { state, retry: () => attempt.value++ };
}

export function useReaderChat(currentId, ask = askArticle) {
  const history = new Map();
  const state = reactive({ messages: [], loading: false, failed: "", error: "", input: "" });
  let pending;

  function cancel() {
    pending?.abort();
    pending = undefined;
    Object.assign(state, { loading: false, failed: "", error: "", input: "" });
  }

  watch(currentId, (id, previous, onCleanup) => {
    state.messages = history.get(id) ?? [];
    onCleanup(cancel);
  }, { immediate: true, flush: "sync" });

  function reset() {
    cancel();
    history.delete(currentId());
    state.messages = [];
  }

  function sendInput(cut) {
    if (!validQuestion(state.input)) return;
    return send(questionWithCut(state.input, cut), { clearInput: true });
  }

  async function send(value, { clearInput = false } = {}) {
    const id = currentId();
    if (pending || !publicId(id) || !validQuestion(value)) return;
    const question = value.trim();
    const controller = new AbortController();
    pending = controller;
    // Only completed exchanges survive a switch or a different follow-up.
    const messages = history.get(id) ?? [];
    const user = { role: "user", text: question };
    state.messages = [...messages, user];
    state.loading = true;
    state.error = state.failed = "";
    if (clearInput) state.input = "";
    try {
      const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(30000)]);
      const result = await ask(id, question, signal);
      if (pending !== controller || currentId() !== id) return;
      state.messages = [...messages, user, { role: "assistant", ...result }];
      history.set(id, state.messages);
    } catch (error) {
      if (pending !== controller || currentId() !== id) return;
      if (error.status === 404) {
        state.error = "공개 중인 기사를 찾지 못했습니다. 목록을 새로고침해 주세요.";
      } else if (error.status === 400) {
        state.error = "질문 내용을 확인해 주세요. 공백을 포함해 300자까지 보낼 수 있습니다.";
      } else {
        state.error = "답변을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.";
        state.failed = question;
      }
    } finally {
      if (pending === controller) {
        pending = undefined;
        state.loading = false;
      }
    }
  }

  return { state, send, sendInput, reset, currentId };
}
