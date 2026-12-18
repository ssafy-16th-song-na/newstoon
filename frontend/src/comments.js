import { reactive } from "vue";
import { publicId } from "./readerChat.js";

export function checkComment(text) {
  // Match Character.isSpaceChar after rejecting line breaks, without trimming format characters.
  let start = 0;
  let end = text.length;
  while (start < end && /\p{Zs}/u.test(text[start])) start++;
  while (end > start && /\p{Zs}/u.test(text[end - 1])) end--;
  const content = text.slice(start, end);
  const length = [...content].length;
  let error = "";
  if (/[\p{Cc}\p{Zl}\p{Zp}\p{Cs}]/u.test(text)) error = "줄바꿈과 제어 문자 없이 한 줄로 작성해 주세요.";
  else if (!/[^\p{Zs}\p{Cf}]/u.test(content)) error = "댓글 내용을 입력해 주세요.";
  else if (length > 300) error = "댓글은 300자까지 쓸 수 있습니다.";
  return { content, length, error };
}

function validItem(item, id) {
  return publicId(item?.id) && item.toonId === id && typeof item.isMine === "boolean" &&
    [item.author, item.content, item.createdAt].every(value => typeof value === "string" && value.length);
}

export function createComments({ login, expired, request = fetch }) {
  const state = reactive({ signedIn: false, threads: {} });
  let token = null;
  let controller = new AbortController();

  function reset(nextToken) {
    controller.abort();
    controller = new AbortController();
    token = nextToken;
    state.signedIn = Boolean(token);
    state.threads = {};
  }

  // Each article owns its draft, pending action and results. Never resolve against the current slide.
  function threadFor(id) {
    if (!state.threads[id]) {
      state.threads[id] = {
        draft: "", items: [], total: null, next: null, pending: "",
        notice: "", error: "", retryPage: null,
      };
    }
    return state.threads[id];
  }

  async function perform(id, action, page = 0, commentId = null) {
    if (!publicId(id)) return;
    const thread = threadFor(id);
    if (thread.pending) return;
    const reading = action === "GET";
    if (!reading && !token) return login();
    const headers = token ? { Authorization: "Bearer " + token } : {};
    const { signal } = controller;
    const init = {
      method: action, headers, redirect: "error",
      signal: AbortSignal.any([signal, AbortSignal.timeout(15000)]),
    };
    let url = "/api/toons/" + id + "/comments";
    if (reading) {
      url += "?page=" + page + "&size=20";
    } else if (action === "POST") {
      const { content, error } = checkComment(thread.draft);
      if (error) return;
      headers["Content-Type"] = "application/json";
      init.body = JSON.stringify({ content });
    } else {
      if (!thread.items.some(item => item.id === commentId && item.isMine)) return;
      url = "/api/comments/" + commentId;
    }

    thread.pending = action;
    thread.error = "";
    thread.retryPage = null;
    thread.notice = "";
    let notice = "";
    try {
      const response = await request(url, init);
      if (signal.aborted) return;
      if (response.status === 401 && token) return expired();
      if (!response.ok) {
        if (response.status === 404 && action !== "DELETE") {
          thread.items = [];
          thread.total = thread.next = null;
          thread.error = "공개 중인 기사를 찾을 수 없습니다.";
        } else if (response.status === 404) thread.error = "이미 삭제되었거나 없는 댓글입니다.";
        else if (response.status === 403 && action === "DELETE") thread.error = "본인이 쓴 댓글만 삭제할 수 있습니다.";
        else if (response.status === 400 && action === "POST") thread.error = "댓글 내용을 확인해 주세요.";
        throw new Error();
      }

      if (reading) {
        const data = await response.json();
        if (signal.aborted) return;
        if (data.page !== page || !Array.isArray(data.items) || !data.items.every(item => validItem(item, id)) ||
            !Number.isSafeInteger(data.totalElements) || data.totalElements < data.items.length ||
            typeof data.hasNext !== "boolean") throw new Error();
        // A newer comment can shift the last row of one page onto the next.
        const items = page ? thread.items.concat(data.items) : data.items;
        thread.items = [...new Map(items.map(item => [item.id, item])).values()];
        thread.total = data.totalElements;
        thread.next = data.hasNext ? page + 1 : null;
        return;
      }

      if (action === "POST") {
        const item = await response.json();
        if (signal.aborted) return;
        if (response.status !== 201 || !validItem(item, id) || !item.isMine) throw new Error();
        thread.items.unshift(item);
        thread.draft = "";
        notice = "댓글을 등록했습니다.";
      } else {
        if (response.status !== 204) throw new Error();
        thread.items = thread.items.filter(item => item.id !== commentId);
        notice = "댓글을 삭제했습니다.";
      }
      thread.total = thread.next = null;
    } catch {
      if (signal.aborted) return;
      thread.error ||= reading ? "댓글을 불러오지 못했습니다." :
        action === "POST" ? "등록 결과를 확인하지 못했습니다." : "삭제 결과를 확인하지 못했습니다.";
      thread.retryPage = reading ? page : 0;
      return;
    } finally {
      thread.pending = "";
    }
    // Refresh totals and page boundaries only after a confirmed mutation.
    await perform(id, "GET");
    if (!signal.aborted) thread.notice = notice;
  }

  return {
    state, login, reset,
    load: (id, page = 0) => perform(id, "GET", page),
    submit: id => perform(id, "POST"),
    remove: (id, commentId) => perform(id, "DELETE", 0, commentId),
  };
}
