import { reactive } from "vue";

export const ageLabels = {
  "10s": "10대",
  "20s": "20대",
  "30s": "30대",
  "40s": "40대",
  "50p": "50대 이상",
};

const valid = value => value === null || (typeof value === "string" && Object.hasOwn(ageLabels, value));

export function createProfileAge({ updated, expired, request = fetch }) {
  const state = reactive({ status: "idle", saved: null, draft: null });
  let session = null;

  // After a lost response the server may have committed the change.
  // Allow an explicit retry even if the reader chooses the previous value.
  function canSave() {
    return state.status === "saveError" || (state.status === "ready" && state.draft !== state.saved);
  }

  function reset() {
    session = null;
    Object.assign(state, { status: "idle", saved: null, draft: null });
  }

  // Keep the confirmed value separate from an edit that can be retried.
  async function sync(write) {
    const current = session;
    if (!current || ["loading", "saving"].includes(state.status)) return;
    const choice = state.draft;
    if (write && (!canSave() || !valid(choice))) return;
    state.status = write ? "saving" : "loading";
    try {
      const headers = { Authorization: "Bearer " + current.token };
      const init = { headers, method: "GET", signal: AbortSignal.timeout(15000), redirect: "error" };
      if (write) {
        init.method = "PATCH";
        headers["Content-Type"] = "application/json";
        init.body = JSON.stringify({ ageGroup: choice });
      }
      const response = await request(write ? "/api/auth/me/age-group" : "/api/auth/me", init);
      if (current !== session) return;
      if (response.status === 401) {
        reset();
        expired();
        return;
      }
      if (!response.ok) throw new Error();
      const profile = await response.json();
      if (current !== session) return;
      if (profile?.userId !== current.id || !valid(profile.ageGroup) ||
          (write && profile.ageGroup !== choice)) throw new Error();
      state.saved = state.draft = profile.ageGroup;
      state.status = write ? "saved" : "ready";
      updated(profile.ageGroup);
    } catch {
      if (current === session) state.status = write ? "saveError" : "loadError";
    }
  }

  function open(token, id) {
    if (!token || !id) return reset();
    // A quick return to the profile must not race a pending save.
    if (session?.token !== token || session.id !== id) {
      reset();
      session = { token, id };
    }
    return sync(false);
  }

  function select(value) {
    if (!valid(value) || !["ready", "saved", "saveError"].includes(state.status)) return;
    if (state.status !== "saveError") state.status = "ready";
    state.draft = value;
  }

  return { state, open, reset, select, canSave, reload: () => sync(false), save: () => sync(true) };
}
