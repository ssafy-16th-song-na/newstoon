import assert from "node:assert/strict";
import { once } from "node:events";
import test from "node:test";
import express from "express";
import { adminProxy } from "../adminProxy.js";
import { checkComment, createComments } from "../src/comments.js";

const id = "9007199254740993";
const path = "/api/toons/" + id + "/comments";
const mine = { id: "9007199254740995", toonId: id, isMine: true, content: "의견", author: "독자", createdAt: "2026-12-18T09:30:00" };
const other = { ...mine, id: "23", isMine: false, author: "이웃" };
const list = (items = [], rest = {}) => Response.json({
  page: 0, size: 20, items, totalElements: items.length, hasNext: false, ...rest,
});
const fail = status => new Response(null, { status });
const created = () => Response.json(mine, { status: 201 });

function setup(...responses) {
  const calls = [];
  const comments = createComments({
    login: () => calls.push("login"),
    expired: () => comments.reset(null),
    request: (url, init) => {
      calls.push({ url, ...init });
      return responses.shift();
    },
  });
  comments.reset("reader");
  return { comments, calls, thread: () => comments.state.threads[id] };
}

test("one line, trimmed code points and invisible or invalid characters", () => {
  for (const input of ["", "　 ", " \u200b", "\n가", "a\t", "a\r\n", "a\u2028", "\u0000a", "\ud800", "🙂".repeat(301)]) {
    assert.ok(checkComment(input).error);
  }
  assert.deepEqual(checkComment("　가  나 "), { content: "가  나", length: 4, error: "" });
  assert.equal(checkComment("🙂".repeat(300)).error, "");
});

test("guests read without a token and are directed to login for writes", async () => {
  const { comments, calls, thread } = setup(list([other]));
  comments.reset(null);
  await comments.load("toon-example");
  await comments.load(id);
  assert.equal(calls[0].url, path + "?page=0&size=20");
  assert.deepEqual(calls[0].headers, {});
  assert.deepEqual(thread().items, [other]);
  await comments.submit(id);
  assert.equal(calls[1], "login");
});

test("only a confirmed POST clears the draft, only mine is deletable and 204 needs no JSON", async () => {
  const post = Promise.withResolvers();
  const { comments, calls, thread } = setup(list([other]), post.promise, list([mine, other]), fail(204), list([other]));
  await comments.load(id);
  await comments.remove(id, other.id);
  thread().draft = "  ";
  await comments.submit(id);
  assert.equal(calls.length, 1);
  thread().draft = " 의견 ";
  const saving = comments.submit(id);
  await comments.submit(id);
  assert.equal(thread().draft, " 의견 ");
  assert.equal(calls.length, 2);
  assert.equal(calls[1].method, "POST");
  assert.equal(calls[1].headers.Authorization, "Bearer reader");
  assert.deepEqual(JSON.parse(calls[1].body), { content: mine.content });
  post.resolve(created());
  await saving;
  assert.equal(thread().draft, "");
  assert.equal(thread().total, 2);
  assert.match(thread().notice, /등록/);
  await Promise.all([comments.remove(id, mine.id), comments.remove(id, mine.id)]);
  assert.equal(calls[3].url, "/api/comments/" + mine.id);
  assert.equal(calls[3].method, "DELETE");
  assert.equal(calls.length, 5);
  assert.deepEqual(thread().items, [other]);
  assert.equal(thread().total, 1);
  assert.match(thread().notice, /삭제/);
});

test("a failed save keeps the draft and retry only reads, even after an ambiguous failure", async () => {
  const { comments, calls, thread } = setup(list(), fail(502), list([mine]), fail(403), fail(404), list());
  await comments.load(id);
  thread().draft = "의견";
  await comments.submit(id);
  assert.ok(thread().error);
  assert.equal(thread().draft, "의견");
  await comments.load(id, thread().retryPage);
  assert.equal(calls[2].method, "GET");
  assert.equal(thread().draft, "의견");
  await comments.remove(id, mine.id);
  assert.match(thread().error, /본인/);
  assert.equal(thread().items.length, 1);
  await comments.remove(id, mine.id);
  assert.match(thread().error, /이미 삭제/);
  await comments.load(id, thread().retryPage);
  assert.equal(thread().total, 0);
});

test("successful changes survive refresh errors and stale or unrelated items are rejected", async () => {
  const { comments, thread } = setup(list(), created(), fail(500), list([{ ...mine, toonId: "2" }]), fail(404));
  await comments.load(id);
  thread().draft = "의견";
  await comments.submit(id);
  assert.equal(thread().draft, "");
  assert.match(thread().notice, /등록/);
  assert.ok(thread().error);
  assert.deepEqual(thread().items, [mine]);
  await comments.load(id);
  assert.ok(thread().error);
  assert.deepEqual(thread().items, [mine]);
  await comments.load(id);
  assert.deepEqual(thread().items, []);
  assert.equal(thread().total, null);
});

test("page retry preserves loaded rows, skips duplicate IDs and uses server totals", async () => {
  const { comments, thread, calls } = setup(list([mine], { totalElements: 2, hasNext: true }),
    fail(500), list([mine, other], { page: 1 }));
  await comments.load(id);
  await comments.load(id, thread().next);
  assert.equal(thread().retryPage, 1);
  assert.deepEqual(thread().items, [mine]);
  await comments.load(id, thread().retryPage);
  assert.equal(calls[2].url, path + "?page=1&size=20");
  assert.deepEqual(thread().items, [mine, other]);
  assert.equal(thread().next, null);
  assert.equal(thread().total, 2);
});

test("switching articles while posting keeps each draft, list and notice separate", async () => {
  const pending = Promise.withResolvers();
  const { comments, thread } = setup(list(), pending.promise, list(), list([mine]));
  await comments.load(id);
  thread().draft = mine.content;
  const post = comments.submit(id);
  await comments.load("2");
  const second = comments.state.threads["2"];
  second.draft = "다른 초안";
  pending.resolve(created());
  await post;
  assert.equal(thread().total, 1);
  assert.equal(second.draft, "다른 초안");
  assert.equal(second.total, 0);
  assert.equal(second.notice, "");
});

test("reset aborts old reads and writes, a stale 401 cannot log out the new reader", async () => {
  const old = Promise.withResolvers();
  const late = Promise.withResolvers();
  const { comments, calls, thread } = setup(list(), old.promise, late.promise, list([other]), fail(401));
  await comments.load(id);
  thread().draft = mine.content;
  const stale = [comments.submit(id), comments.load("2")];
  comments.reset("next");
  assert.equal(calls[1].signal.aborted, true);
  await comments.load(id);
  old.resolve(created());
  late.resolve(fail(401));
  await Promise.all(stale);
  assert.equal(calls.length, 4);
  assert.equal(comments.state.signedIn, true);
  assert.equal(thread().draft, "");
  assert.deepEqual(thread().items, [other]);
  await comments.load(id);
  assert.equal(comments.state.signedIn, false);
  assert.deepEqual(comments.state.threads, {});
});

test("proxy allows anonymous reads only, forwards reader bearer and content, preserves 204", async t => {
  const calls = [];
  const server = express().use(express.json()).use(adminProxy(async (url, init) => {
    calls.push({ url, ...init });
    if (init.method === "DELETE") return fail(204);
    return init.method === "POST" ? created() : list([other]);
  })).listen(0, "127.0.0.1");
  t.after(() => server.close());
  await once(server, "listening");
  const base = "http://127.0.0.1:" + server.address().port;
  const url = base + path;
  const remove = base + "/api/comments/" + mine.id;
  const guest = { "Content-Type": "application/json", Cookie: "nt_admin=ignored" };
  const headers = { ...guest, Authorization: "Bearer reader" };
  const body = JSON.stringify({ content: "의견" });
  const post = { method: "POST", headers, body };
  const res = await fetch(url + "?page=1&size=20", { headers: guest });
  assert.equal(res.status, 200);
  assert.equal(res.headers.get("Cache-Control"), "no-store");
  assert.deepEqual(calls[0].headers, {});
  assert.ok(calls[0].url.endsWith(path + "?page=1&size=20"));
  assert.equal((await fetch(url, { headers: { Authorization: "bad" } })).status, 401);
  assert.equal((await fetch(url, { ...post, headers: guest })).status, 401);
  assert.equal((await fetch(remove, { method: "DELETE", headers: guest })).status, 401);
  const forged = JSON.stringify({ content: "의견", author: "other" });
  assert.equal((await fetch(url, { ...post, body: forged })).status, 400);
  assert.equal(calls.length, 1);
  assert.equal((await fetch(url, { headers })).status, 200);
  assert.deepEqual(calls[1].headers, { Authorization: "Bearer reader" });
  assert.equal((await fetch(url, post)).status, 201);
  assert.equal(calls[2].body, body);
  assert.deepEqual(calls[2].headers, { Authorization: "Bearer reader", "Content-Type": "application/json" });
  assert.equal((await fetch(remove, { method: "DELETE", headers })).status, 204);
  assert.deepEqual(calls[3].headers, { Authorization: "Bearer reader" });
  assert.equal(calls[3].body, undefined);
});
