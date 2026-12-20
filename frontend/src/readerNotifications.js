import { reactive } from "vue";

const path = "/api/users/me/notifications";

export function createInbox({ expired, notify, request = fetch }) {
  const state = reactive({ items: [], enabled: true, status: "guest" });
  let owner = null;
  let generation = 0;

  function reset(token) {
    owner = token;
    generation++;
    Object.assign(state, { items: [], enabled: true, status: token ? "idle" : "guest" });
    return refresh();
  }

  async function refresh() {
    if (!owner || state.status === "saving") return;
    const version = ++generation;
    state.status = "loading";
    try {
      const res = await request(path, { headers: { Authorization: "Bearer " + owner },
        redirect: "error", signal: AbortSignal.timeout(12000) });
      if (version !== generation) return;
      if (res.status === 401) return expired();
      if (!res.ok) throw new Error();
      const data = await res.json();
      if (version !== generation) return;
      if (typeof data.enabled !== "boolean" || !Array.isArray(data.items) ||
          !data.items.every(n => typeof n.read === "boolean" &&
            /^(toon|notice)-[1-9]\d*$/.test(n.id) && n.id === (n.toonId ? "toon-" + n.toonId : "notice-" + n.noticeId))) {
        throw new Error();
      }
      Object.assign(state, { enabled: data.enabled, items: data.items, status: "ready" });
    } catch {
      if (version === generation) state.status = "error";
    }
  }

  async function mark(item) {
    if (!owner || state.status !== "ready") return false;
    const ids = state.items.filter(n => !n.read && (!item || n.id === item.id)).map(n => n.id);
    if (!ids.length) return true;
    const version = ++generation;
    state.status = "saving";
    try {
      const res = await request(path + "/read", {
        method: "POST", headers: { Authorization: "Bearer " + owner, "Content-Type": "application/json" },
        body: JSON.stringify({ ids }), redirect: "error", signal: AbortSignal.timeout(12000),
      });
      if (version !== generation) return false;
      if (res.status === 401) {
        expired();
        return false;
      }
      if (!res.ok) throw new Error();
      const data = await res.json();
      if (version !== generation) return false;
      if (!Array.isArray(data.readIds) || data.readIds.length !== ids.length ||
          !ids.every(id => data.readIds.includes(id))) throw new Error();
      for (const row of state.items) if (ids.includes(row.id)) row.read = true;
      state.status = "ready";
      return true;
    } catch {
      if (version === generation) {
        state.status = "error";
        notify("읽음 처리에 실패했습니다. 목록을 다시 불러와 주세요.");
      }
      return false;
    }
  }
  return { state, reset, refresh, mark };
}
