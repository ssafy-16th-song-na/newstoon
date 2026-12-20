import { publicId } from "./readerChat.js";

const storageKey = "newstoon.view.v1";
const retryDelays = [500, 1500, 4000];
const uuid = /^[\da-f]{8}-[\da-f]{4}-4[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/i;

// A guest tab can resume after reload. A member's login and progress are memory-only.
export function createViewEvents({
  request = fetch, newId = () => crypto.randomUUID(), clock = () => new Date().toISOString(),
  storage = () => window.sessionStorage, schedule = setTimeout, cancel = clearTimeout,
} = {}) {
  let token = null;
  let sessionId;
  const articles = new Map();
  const pending = new Map();

  function restore() {
    try {
      const snapshot = JSON.parse(storage().getItem(storageKey));
      if (!uuid.test(snapshot?.sessionId) || !Array.isArray(snapshot.articles)) return;
      sessionId = snapshot.sessionId;
      for (const [id, row] of snapshot.articles) {
        if (publicId(id) && Number.isInteger(row?.mask) && row.mask >= 0 && row.mask <= 15 &&
            [row.start, row.finish].every(t => t === null || (typeof t === "string" && Number.isFinite(Date.parse(t))))) {
          articles.set(id, row);
        }
      }
    } catch {
      // Blocked storage must not prevent reading.
    }
  }

  function persist() {
    if (token) return;
    try {
      storage().setItem(storageKey, JSON.stringify({ sessionId, articles: [...articles] }));
    } catch { /* Continue with this page's in-memory state. */ }
  }

  function reset(nextToken) {
    for (const job of pending.values()) {
      if (job.timer != null) cancel(job.timer);
      job.controller.abort();
    }
    pending.clear();
    articles.clear();
    token = nextToken;
    sessionId = undefined;
  }

  function setReader(nextToken) {
    if (nextToken === token) return;
    reset(nextToken);
    try { storage().removeItem(storageKey); } catch { /* Storage is optional. */ }
  }

  // One lane per article. FINISH cannot overtake a lost or delayed START.
  async function flush(id, row, attempt = 0) {
    if (pending.has(id) || articles.get(id) !== row) return;
    const start = !row.started;
    const occurredAt = start ? row.start : row.finish;
    if (!occurredAt || row.finished || row.rejected) return;
    const job = { controller: new AbortController() };
    pending.set(id, job);
    let retry = false;
    try {
      const headers = { "Content-Type": "application/json" };
      if (token) headers.Authorization = "Bearer " + token;
      const response = await request("/api/toons/" + id + "/view-events", {
        method: "POST", headers, redirect: "error", keepalive: true,
        signal: AbortSignal.any([job.controller.signal, AbortSignal.timeout(15000)]),
        body: JSON.stringify({ viewSessionId: sessionId, eventType: start ? "START" : "FINISH", occurredAt }),
      });
      if (pending.get(id) !== job) return;
      if (response.status === 204) {
        if (start) row.started = true;
        else row.finished = true;
      } else if (!start && response.status === 409 && (await response.json()).code === "INVALID_EVENT_ORDER") {
        if (pending.get(id) !== job) return;
        row.started = false;
        retry = true;
      } else if (response.status >= 500 || [408, 429].includes(response.status)) {
        retry = true;
      } else {
        // Never replay an authentication failure as a guest.
        row.rejected = true;
      }
    } catch {
      retry = true;
    }
    if (pending.get(id) !== job) return;
    persist();
    if (retry && attempt < retryDelays.length) {
      job.timer = schedule(() => {
        if (pending.get(id) !== job) return;
        pending.delete(id);
        return flush(id, row, attempt + 1);
      }, retryDelays[attempt]);
    } else {
      pending.delete(id);
      if (!retry && start && row.started && row.finish) return flush(id, row, attempt);
    }
  }

  function show(id, part) {
    if (!publicId(id) || ![1, 2, 3, 4, "end"].includes(part)) return;
    if (!sessionId) {
      if (!token) restore();
      try { sessionId ??= newId(); } catch { return; }
    }
    const row = articles.get(id) ?? { mask: 0, start: null, finish: null };
    if (row.finished || row.rejected) return;
    articles.set(id, row);
    if (part === "end") {
      if (row.mask === 15 && row.start) row.finish ??= clock();
    } else {
      row.mask |= 1 << (part - 1);
      if (part === 1) row.start ??= clock();
    }
    persist();
    return flush(id, row);
  }

  function retryPending() {
    for (const [id, row] of articles) flush(id, row);
  }

  return { setReader, show, retryPending, dispose: () => reset(null) };
}
