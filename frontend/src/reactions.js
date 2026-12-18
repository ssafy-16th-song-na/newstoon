import { reactive } from "vue";
import { publicId } from "./readerChat.js";
import { toBookmarkCard } from "./readerReels.js";

export function createReactions({ login, expired, notify, request = fetch }) {
  const state = reactive({ byId: {}, pending: {}, unavailable: {}, saved: [], status: "idle" });
  let session;
  let listVersion = 0;

  function reset(token) {
    session?.controller.abort();
    listVersion++;
    Object.assign(state, { byId: {}, pending: {}, unavailable: {}, saved: [], status: "idle" });
    session = token ? { token, controller: new AbortController() } : null;
  }

  async function api(owner, url, method = "GET") {
    const response = await request("/api/" + url, {
      method, headers: { Authorization: "Bearer " + owner.token }, redirect: "error",
      signal: AbortSignal.any([owner.controller.signal, AbortSignal.timeout(15000)]),
    });
    if (response.status === 401 && owner === session) {
      reset(null);
      expired();
    }
    if (!response.ok) throw new Error();
    return response.json();
  }

  async function bookmarks() {
    if (!session) return;
    const owner = session;
    const version = ++listVersion;
    state.status = "loading";
    try {
      const cards = new Map();
      for (let page = 0; ; page++) {
        const data = await api(owner, "users/me/bookmarks?page=" + page + "&size=50");
        if (version !== listVersion) return;
        if (data.page !== page || !Number.isSafeInteger(data.totalElements) || data.totalElements < 0 ||
            !Array.isArray(data.items) || typeof data.hasNext !== "boolean") {
          throw new Error();
        }
        for (const item of data.items) cards.set(item.id, toBookmarkCard(item));
        if (!data.hasNext) break;
        if (!data.items.length || (page + 1) * 50 >= data.totalElements) throw new Error();
      }
      state.saved = [...cards.values()];
      state.status = "ready";
    } catch {
      if (version === listVersion) state.status = "error";
    }
  }

  async function readState(owner, id, action = "reactions") {
    const data = await api(owner, "toons/" + id + "/" + action, action === "reactions" ? "GET" : "POST");
    if (owner !== session || data.toonId !== id || typeof data.liked !== "boolean" ||
        typeof data.bookmarked !== "boolean" || !Number.isSafeInteger(data.likesCount) || data.likesCount < 0) {
      throw new Error();
    }
    state.byId[id] = data;
    delete state.unavailable[id];
    return data;
  }

  // Both toggles return the entire state. Serialize reads and writes for each article.
  async function sync(id, action = "reactions") {
    const writing = action !== "reactions";
    if (!session) {
      if (writing) login();
      return;
    }
    if (!publicId(id)) {
      if (writing) notify("예시 기사에는 좋아요와 저장을 사용할 수 없습니다.");
      return;
    }
    if (state.pending[id]) return;
    const owner = session;
    state.pending[id] = true;
    try {
      if (!writing || state.unavailable[id]) {
        await readState(owner, id);
        if (writing && owner === session) notify("상태를 다시 확인했습니다. 원하는 동작을 선택해 주세요.");
        return;
      }
      // Removing a stale card must not re-save it when another tab already removed it.
      if (action === "remove" && !(await readState(owner, id)).bookmarked) return;
      if (owner !== session) return;
      try {
        const result = await readState(owner, id, action === "remove" ? "bookmark" : action);
        if (owner === session && action !== "like") {
          notify(result.bookmarked ? "저장함에 보관했습니다." : "저장함에서 뺐습니다.");
        }
      } catch {
        // A lost response may mean the toggle already committed. Never repeat the POST.
        if (owner !== session) return;
        await readState(owner, id);
        if (owner === session) notify("응답이 끊겨 서버에서 현재 상태를 다시 확인했습니다.");
      }
    } catch {
      if (owner !== session) return;
      state.unavailable[id] = true;
      if (writing) notify("반응을 확인하지 못했습니다. 다시 누르면 상태만 조회합니다.");
    } finally {
      if (owner === session) {
        if (writing && action !== "like") await bookmarks();
        if (owner === session) delete state.pending[id];
      }
    }
  }

  return { state, reset, bookmarks, sync };
}
