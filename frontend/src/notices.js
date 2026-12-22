import { computed, onMounted, onUnmounted, provide, reactive, ref, watch } from "vue";

export const NOTICE_CATEGORIES = [
  { key: "ALL", label: "전체" },
  { key: "SERVICE", label: "서비스" },
  { key: "UPDATE", label: "업데이트" },
  { key: "MAINTENANCE", label: "점검" },
  { key: "POLICY", label: "정책" },
];

export const publicPath = "/api/notices";
export const adminPath = "/api/admin/notices";

export function itemPath(base, id) {
  if (typeof id !== "string" || !/^[1-9]\d{0,18}$/.test(id) || BigInt(id) > 9223372036854775807n) {
    throw new Error("공지 번호를 확인할 수 없습니다.");
  }
  return base + "/" + id;
}

export async function readNotice(path, method = "GET") {
  let response;
  try {
    response = await fetch(path, {
      method, credentials: "omit", cache: "no-store", redirect: "error", signal: AbortSignal.timeout(15000),
    });
    if (response.ok) return method === "HEAD" ? undefined : await response.json();
  } catch {
    throw new Error("공지 서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.");
  }
  const message = response.status === 404 ? "더 이상 공개되지 않는 공지입니다."
    : response.status === 400 ? "검색어나 공지 번호를 확인해 주세요." : "공지를 불러오지 못했습니다.";
  throw Object.assign(new Error(message), { status: response.status });
}

export function createNoticeList({ get = readNotice, admin = false, size = 10, unauthorized } = {}) {
  const state = reactive({
    q: "", category: "ALL", status: "ALL", page: 0, size,
    items: [], total: 0, hasNext: false, loading: false, error: "",
  });
  let version = 0;

  function clear() {
    version++;
    Object.assign(state, { items: [], total: 0, hasNext: false, loading: false, error: "" });
  }

  async function load(page = 0) {
    clear();
    const current = version;
    const q = state.q.trim();
    state.page = page;
    state.loading = true;
    const params = new URLSearchParams({ size, page, category: state.category });
    if (q) params.set("q", q);
    if (admin) params.set("status", state.status);
    const request = () => get((admin ? adminPath : publicPath) + "?" + params);
    try {
      if ([...q].length > 200) throw new Error("검색어는 200자까지 입력해 주세요.");
      let data = await request();
      if (current !== version) return;
      const last = Math.max(0, Math.ceil(data.totalElements / size) - 1);
      if (page > last) {
        params.set("page", last);
        data = await request();
        if (current !== version) return;
      }
      if (!admin && data.items.some(n => n.status !== "PUBLISHED")) {
        throw new Error("공개 상태를 확인할 수 없습니다.");
      }
      Object.assign(state, { items: data.items, total: data.totalElements, page: data.page, hasNext: data.hasNext });
    } catch (error) {
      if (current !== version) return;
      if (admin && [401, 403].includes(error.status)) return unauthorized();
      state.error = error.message;
    } finally {
      if (current === version) state.loading = false;
    }
  }

  return { state, load, clear };
}

export function useNoticeFilters(list, skip = () => false) {
  const { state } = list;
  let timer;
  watch(() => [state.q, state.category, state.status], () => {
    clearTimeout(timer);
    if (skip()) return;
    list.clear();
    state.page = 0;
    state.loading = true;
    timer = setTimeout(() => list.load(), 250);
  }, { flush: "sync" });
  onUnmounted(() => clearTimeout(timer));
}

export function createNoticeReader(refreshHome, get = readNotice) {
  const list = createNoticeList({ get });
  const reader = reactive({ detail: null, opening: false, error: "" });
  let selectedId = null;
  let version = 0;

  async function close(message = "") {
    version++;
    selectedId = null;
    Object.assign(reader, { detail: null, opening: false, error: message });
    await list.load(list.state.page);
  }

  async function open(id) {
    if (reader.opening) return;
    const current = ++version;
    selectedId = id;
    list.clear();
    Object.assign(reader, { opening: true, detail: null, error: "" });
    try {
      const notice = await get(itemPath(publicPath, id));
      if (current !== version) return;
      if (notice.id !== id || notice.status !== "PUBLISHED") throw new Error("공개 상태를 확인할 수 없습니다.");
      reader.detail = notice;
      reader.opening = false;
    } catch (error) {
      if (current !== version) return;
      refreshHome();
      await close(error.message);
    }
  }

  function invalidate(id) {
    if (!selectedId) return list.load(list.state.page);
    if (id === selectedId) return close("공지가 변경되어 목록을 새로 불러왔습니다.");
  }

  async function recheck() {
    if (reader.opening) return;
    if (!reader.detail) return list.load(list.state.page);
    const current = version;
    try {
      await get(itemPath(publicPath, reader.detail.id), "HEAD");
    } catch (error) {
      if (current !== version) return;
      refreshHome();
      await close(error.message);
    }
  }

  function dispose() {
    version++;
    list.clear();
  }

  return { list, reader, open, close, invalidate, recheck, dispose };
}

export function noticePreview(items, dismissed) {
  const first = items[0];
  const key = first?.isPinned ? first.id + ":" + first.updatedAt : null;
  const banner = key && key !== dismissed ? first : null;
  return { key, banner, items: items.slice(banner ? 1 : 0).slice(0, 3) };
}

export const noticeChanged = Symbol("noticeChanged");

export function useHomeNotices() {
  const list = createNoticeList({ size: 4 });
  const dismissed = ref(null);
  const change = ref(null);
  const count = computed(() => list.state.total);
  const preview = computed(() => noticePreview(list.state.items, dismissed.value));
  let channel;

  function refresh() {
    return list.load();
  }

  function update(id) {
    change.value = { id };
    refresh();
  }

  function changed(id) {
    update(id);
    // The other tabs refetch public data. Never broadcast the editor's content.
    channel?.postMessage({ id });
  }

  onMounted(() => {
    refresh();
    window.addEventListener("focus", refresh);
    if (typeof BroadcastChannel !== "undefined") {
      channel = new BroadcastChannel("newstoon-notices");
      channel.onmessage = event => update(event.data.id);
    }
  });

  onUnmounted(() => {
    list.clear();
    window.removeEventListener("focus", refresh);
    channel?.close();
    channel = null;
  });

  provide(noticeChanged, changed);
  return { preview, count, dismissed, change, refresh };
}
