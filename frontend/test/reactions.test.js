import assert from "node:assert/strict";
import { once } from "node:events";
import test from "node:test";
import express from "express";
import { adminProxy } from "../adminProxy.js";
import { createReactions } from "../src/reactions.js";
import { loadReel } from "../src/readerReels.js";
import policy from "../../docs/api/examples/policy-briefing.json" with { type: "json" };

const id = "9007199254740993";
const route = "/api/toons/" + id;
const snapshot = (overrides = {}) => ({ toonId: id, liked: false, bookmarked: true, likesCount: 3, ...overrides });
const response = data => Response.json(data);
const card = id => ({ id, title: "기사", thumbnailUrl: "/cover.jpg", source: { publisher: "출처" } });
const saved = (...items) => response({ items, page: 0, totalElements: items.length, hasNext: false });

function setup(...responses) {
  const calls = [];
  const notices = [];
  const api = createReactions({
    login: () => notices.push("login"), expired: () => notices.push("expired"),
    notify: message => notices.push(message),
    request: async (url, init) => {
      calls.push([init.method, url, init.headers.Authorization]);
      const result = responses.shift();
      if (!result) throw new Error();
      return result;
    },
  });
  return { ...api, calls, notices };
}

test("guests are prompted to log in, example IDs never reach Spring", async () => {
  const api = setup();
  await api.sync(id, "like");
  await api.sync(id, "bookmark");
  assert.deepEqual(api.notices, ["login", "login"]);
  api.reset("token");
  await api.sync("toon-example", "like");
  await api.sync(9007199254740992);
  assert.equal(api.calls.length, 0);
});

test("pending toggle blocks both actions and refresh, count already includes the member", async () => {
  const { promise, resolve } = Promise.withResolvers();
  const api = setup(promise);
  api.reset("member");
  const first = api.sync(id, "like");
  assert.ok(api.state.pending[id]);
  await Promise.all([api.sync(id), api.sync(id, "like"), api.sync(id, "bookmark")]);
  resolve(response(snapshot({ liked: true })));
  await first;
  assert.deepEqual(api.calls, [["POST", route + "/like", "Bearer member"]]);
  assert.equal(api.state.byId[id].likesCount, 3);
  assert.equal(api.state.byId[id].liked, true);
  assert.ok(!api.state.pending[id]);
});

test("lost POST reply triggers only a GET and refreshes bookmarks", async () => {
  const api = setup(null, response(snapshot()), saved(card(id)));
  api.reset("token");
  await api.sync(id, "bookmark");
  assert.deepEqual(api.calls.map(c => c[1]), [route + "/bookmark", route + "/reactions", "/api/users/me/bookmarks?page=0&size=50"]);
  assert.equal(api.state.byId[id].bookmarked, true);
  assert.equal(api.state.saved[0].id, id);
});

test("unknown result requires a successful read before another toggle", async () => {
  const api = setup(response(snapshot()), null, response(snapshot({ toonId: "1" })), response(snapshot()));
  api.reset("token");
  await api.sync(id);
  await api.sync(id, "like");
  assert.ok(api.state.unavailable[id]);
  assert.equal(api.state.byId[id].liked, false);
  await api.sync(id, "like");
  assert.deepEqual(api.calls.map(c => c[0]), ["GET", "POST", "GET", "GET"]);
  assert.ok(!api.state.unavailable[id]);
});

test("stale remove never bookmarks again, confirmed remove refreshes the list", async () => {
  const removed = () => response(snapshot({ bookmarked: false }));
  const api = setup(removed(), saved(), response(snapshot()), removed(), saved());
  api.reset("token");
  await api.sync(id, "remove");
  assert.ok(api.calls.every(c => c[0] === "GET"));
  await api.sync(id, "remove");
  assert.deepEqual(api.calls.slice(2).map(c => c[0]), ["GET", "POST", "GET"]);
  assert.equal(api.state.byId[id].bookmarked, false);
  assert.deepEqual(api.state.saved, []);
});

test("expired session clears data, late replies cannot overwrite another reader", async () => {
  const old = Promise.withResolvers();
  const list = Promise.withResolvers();
  const api = setup(old.promise, list.promise, response(snapshot()), saved(card(id)), new Response(null, { status: 401 }));
  api.reset("first");
  const pending = [api.sync(id, "like"), api.bookmarks()];
  api.reset(null);
  api.reset("second");
  await api.sync(id);
  await api.bookmarks();
  old.resolve(response(snapshot({ liked: true })));
  list.resolve(saved());
  await Promise.all(pending);
  assert.equal(api.state.byId[id].liked, false);
  assert.equal(api.state.saved.length, 1);
  await api.sync(id, "bookmark");
  assert.deepEqual(api.notices, ["expired"]);
  assert.deepEqual(api.state.saved, []);
  assert.deepEqual(api.state.byId, {});
  assert.equal(api.state.status, "idle");
});

test("re-entry fetches all pages in order and loads a four-cut reel outside the initial five", async () => {
  const items = Array.from({ length: 50 }, (_, i) => card(String(i + 1)));
  const api = setup(null, response({ page: 0, items, totalElements: 51, hasNext: true }),
    response({ page: 1, items: [card(id)], totalElements: 51, hasNext: false }), saved());
  api.reset("token");
  await api.bookmarks();
  assert.equal(api.state.status, "error");
  await api.bookmarks();
  assert.equal(api.state.saved.length, 51);
  assert.equal(api.calls[2][1], "/api/users/me/bookmarks?page=1&size=50");
  const reel = await loadReel(api.state.saved[50].id, async url => {
    assert.equal(url, route);
    return response({ ...policy, id });
  });
  assert.equal(reel.id, id);
  assert.equal(reel.cuts.length, 4);
  await assert.rejects(loadReel(id, async () => response({ ...policy, id: "1" })));
  await api.bookmarks();
  assert.deepEqual(api.state.saved, []);
});

test("older bookmark requests cannot replace a newer result", async () => {
  const old = Promise.withResolvers();
  const api = setup(old.promise, saved(card(id)));
  api.reset("token");
  const pending = api.bookmarks();
  await api.bookmarks();
  old.resolve(saved());
  await pending;
  assert.equal(api.state.saved[0].id, id);
});

test("reader proxy forwards only reader credentials and no toggle body", async t => {
  const calls = [];
  const server = express().use(express.json()).use(adminProxy(async (url, init) => {
    calls.push({ url, ...init });
    if (url.endsWith("/api/auth/login")) return response({ user: { role: "USER" }, accessToken: "reader" });
    return response(snapshot());
  })).listen(0, "127.0.0.1");
  t.after(() => server.close());
  await once(server, "listening");
  const base = "http://127.0.0.1:" + server.address().port;
  const headers = { "Content-Type": "application/json", Cookie: "nt_admin=example", Authorization: "Bearer reader" };
  const credentials = { email: "reader@example.org", password: " test-password " };
  const body = JSON.stringify({ ...credentials, nickname: "독자", role: "ADMIN", userId: "3" });
  const post = { method: "POST", headers, body };
  for (const path of ["/api/auth/signup", "/api/auth/login", route + "/like", route + "/bookmark"]) {
    const res = await fetch(base + path, post);
    assert.equal(res.status, 200);
    if (path.endsWith("/login")) assert.equal((await res.json()).accessToken, "reader");
  }
  assert.deepEqual(JSON.parse(calls[0].body), { ...credentials, nickname: "독자" });
  assert.deepEqual(JSON.parse(calls[1].body), credentials);
  assert.deepEqual(calls[1].headers, { "Content-Type": "application/json" });
  for (const path of [route + "/reactions", "/api/users/me/bookmarks?page=0&size=50"]) {
    assert.equal((await fetch(base + path, { headers })).headers.get("Cache-Control"), "no-store");
    assert.equal((await fetch(base + path, { headers: { Cookie: headers.Cookie } })).status, 401);
  }
  assert.equal(calls.length, 6);
  for (const call of calls.slice(2)) {
    assert.deepEqual(call.headers, { Authorization: "Bearer reader" });
    assert.equal(call.body, undefined);
    assert.equal(call.redirect, "error");
  }
  assert.ok(calls.at(-1).url.endsWith("?page=0&size=50"));
});

test("admin tokens cannot be retrieved through the reader login form", async t => {
  const server = express().use(express.json()).use(adminProxy(async () =>
    response({ user: { role: "ADMIN" }, accessToken: "admin" })
  )).listen(0, "127.0.0.1");
  t.after(() => server.close());
  await once(server, "listening");
  const res = await fetch("http://127.0.0.1:" + server.address().port + "/api/auth/login", { method: "POST" });
  assert.equal(res.status, 403);
  const data = await res.json();
  assert.equal(data.code, "READER_REQUIRED");
  assert.ok(!("accessToken" in data));
  assert.equal(res.headers.get("Set-Cookie"), null);
});

test("빈 투표는 모두 0이고 서버 반영된 표는 두 번 더하지 않는다", async () => {
  const { voteTotals } = await import("../src/readerPoll.js");
  assert.deepEqual(voteTotals({ optionACount: 0, optionBCount: 0 }), { total: 0, pctA: 0, pctB: 0 });
  assert.deepEqual(voteTotals({ optionACount: 2, optionBCount: 1, persisted: true }, "B"),
    { total: 3, pctA: 67, pctB: 33 });
});

test("다른 기사 및 로그아웃 뒤 도착한 투표를 무시하고 인증을 요청한다", async () => {
  const { createPoll } = await import("../src/readerPoll.js");
  let finish, login = 0;
  const poll = createPoll({ login: () => login++, notify: assert.fail, expired: assert.fail,
    request: () => new Promise(resolve => { finish = resolve; }) });
  const first = poll.open(id, "test", "3");
  const old = finish;
  const second = poll.open("2", null, null);
  finish(response({ toonId: "2", optionACount: 1, optionBCount: 0, choice: null }));
  await second;
  old(response({ toonId: id, optionACount: 1, optionBCount: 2, choice: "B" }));
  await first;
  assert.equal(poll.state.choice, null);
  assert.equal(poll.state.poll.optionBCount, 0);
  await poll.sync("A");
  assert.equal(login, 1);
});

test("읽음 요청은 목록에 있던 미확인 알림만 보내며 실패해도 배지를 보존한다", async () => {
  const { createInbox } = await import("../src/readerNotifications.js");
  let ok = false;
  const inbox = createInbox({ notify() {}, expired: assert.fail, request: async (path, init) => {
    if (!path.endsWith("/read")) return response({ enabled: true, items: [
      { id: "toon-3", toonId: "3", read: true }, { id: "notice-2", noticeId: "2", read: false },
    ] });
    assert.deepEqual(JSON.parse(init.body), { ids: ["notice-2"] });
    return ok ? response({ readIds: ["notice-2"] }) : new Response(null, { status: 503 });
  } });
  await inbox.reset("reader");
  assert.equal(await inbox.mark(), false);
  assert.equal(inbox.state.items[1].read, false);
  ok = true;
  await inbox.refresh();
  assert.equal(await inbox.mark(), true);
  assert.ok(inbox.state.items.every(n => n.read));
});

test("로그아웃 후 응답이 도착해도 이전 계정의 알림을 노출하지 않는다", async () => {
  const { createInbox } = await import("../src/readerNotifications.js");
  let done;
  const inbox = createInbox({ notify: assert.fail, expired: assert.fail,
    request: () => new Promise(resolve => { done = resolve; }) });
  const loading = inbox.reset("reader");
  await inbox.reset(null);
  done(response({ enabled: true, items: [{ id: "toon-8", toonId: "8", read: false }] }));
  await loading;
  assert.equal(inbox.state.status, "guest");
  assert.deepEqual(inbox.state.items, []);
});
