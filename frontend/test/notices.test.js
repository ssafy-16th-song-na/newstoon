import assert from "node:assert/strict";
import { once } from "node:events";
import test from "node:test";
import express from "express";
import { adminProxy } from "../adminProxy.js";
import { adminRequest } from "../src/admin/api.js";
import { createNoticeManager, noticeBody } from "../src/admin/notices.js";
import {
  adminPath, publicPath, createNoticeList, createNoticeReader, itemPath, noticePreview, readNotice,
} from "../src/notices.js";

const post = {
  id: "9223372036854775807", title: "공지", content: "첫 줄\n본문", category: "UPDATE",
  author: "운영팀", status: "PUBLISHED", isPinned: true, views: 3, updatedAt: "2026-12-18T09:00:00",
};
const draft = { ...post, status: "DRAFT" };
const page = items => ({ items, page: 0, totalElements: items.length, hasNext: false });
const fail = status => { throw Object.assign(new Error("응답 " + status), { status }); };
const handlers = { unauthorized: assert.fail, changed: assert.fail };

test("홈 배너는 첫 고정 공지만 사용하고 아래 목록과 중복하지 않는다", () => {
  const others = [1, 2, 3].map(id => ({ ...post, id: String(id), isPinned: false }));
  const preview = noticePreview([post, ...others]);
  assert.equal(preview.banner, post);
  assert.deepEqual(preview.items, others);
  assert.equal(noticePreview([], null).banner, null);
  assert.equal(noticePreview(others).banner, null);
  assert.equal(noticePreview([post], preview.key).banner, null);
  assert.ok(noticePreview([{ ...post, updatedAt: "2026-12-19" }], preview.key).banner);
});

test("공개 검색은 상태를 보내지 않고 잘못 섞인 임시저장은 표시하지 않는다", async () => {
  let params;
  const list = createNoticeList({ get: async path => {
    params = new URL(path, "http://localhost");
    return page([post, draft]);
  } });
  Object.assign(list.state, { q: "  기사 + %_  ", category: "UPDATE", status: "DRAFT" });
  await list.load();
  assert.equal(params.pathname, publicPath);
  assert.equal(params.searchParams.get("q"), "기사 + %_");
  assert.equal(params.searchParams.get("category"), "UPDATE");
  assert.equal(params.searchParams.has("status"), false);
  assert.equal(list.state.items.length, 0);
  assert.match(list.state.error, /공개 상태/);
  list.state.q = "a".repeat(201);
  await list.load();
  assert.match(list.state.error, /200자/);
});

test("느린 이전 응답은 무시하고 삭제로 사라진 마지막 페이지는 다시 조회한다", async () => {
  const slow = Promise.withResolvers();
  const paths = [];
  const list = createNoticeList({ get: path => {
    paths.push(path);
    if (paths.length === 1) return slow.promise;
    return paths.length === 2 ? { ...page([]), page: 1, totalElements: 1 } : page([post]);
  } });
  const initial = list.load();
  await list.load(1);
  slow.resolve(page([]));
  await initial;
  assert.match(paths[2], /page=0/);
  assert.deepEqual(list.state.items, [post]);
  assert.equal(list.state.loading, false);
});

test("상세는 GET 한 번만 보내고 HEAD 재검사에서 404이면 본문을 닫고 목록과 홈을 갱신한다", async () => {
  const calls = [];
  let updates = 0;
  const app = createNoticeReader(() => updates++, (url, method = "GET") => {
    calls.push([url, method]);
    if (method === "HEAD") return fail(404);
    return url.includes("?") ? page([]) : post;
  });
  await Promise.all([app.open(post.id), app.open(post.id)]);
  assert.equal(app.reader.detail.title, post.title);
  await app.invalidate("1");
  assert.ok(app.reader.detail);
  await app.recheck();
  assert.deepEqual(calls.map(c => c[1]), ["GET", "HEAD", "GET"]);
  assert.equal(calls[0][0], publicPath + "/" + post.id);
  assert.equal(app.reader.detail, null);
  assert.equal(updates, 1);
  assert.equal(app.list.state.total, 0);
  assert.match(app.reader.error, /404/);
});

test("상세 응답이 도착하기 전에 숨긴 공지는 다시 열리지 않는다", async () => {
  const slow = Promise.withResolvers();
  const app = createNoticeReader(assert.fail, path => path.includes("?") ? page([]) : slow.promise);
  const pending = app.open(post.id);
  await app.invalidate(post.id);
  slow.resolve(post);
  await pending;
  assert.equal(app.reader.detail, null);
  assert.equal(app.reader.opening, false);
  for (const id of [0, "012", "../admin", "9223372036854775808"]) assert.throws(() => itemPath(publicPath, id));
});

test("작성은 임시저장이 기본이고 입력 범위와 중복 저장을 검사한다", async () => {
  const calls = [];
  const changes = [];
  const app = createNoticeManager({ ...handlers, changed: id => changes.push(id) }, async (path, method, body) => {
    calls.push([path, method, body]);
    return method === "POST" ? draft : page([draft]);
  });
  app.list.state.status = "PUBLISHED";
  app.create();
  await app.save();
  assert.match(app.editor.error, /제목/);
  Object.assign(app.editor.form, { title: " 공지 ", content: " 본문\n안내 " });
  for (const [key, limit] of [["title", 200], ["content", 10000], ["author", 50]]) {
    assert.throws(() => noticeBody({ ...app.editor.form, [key]: "가".repeat(limit + 1) }));
    assert.throws(() => noticeBody({ ...app.editor.form, [key]: "  " }));
  }
  await Promise.all([app.save(), app.save()]);
  assert.deepEqual(calls[0], [adminPath, "POST", {
    title: "공지", content: "본문\n안내", category: "SERVICE", author: "운영팀", status: "DRAFT", isPinned: false,
  }]);
  assert.equal(calls.length, 2);
  assert.match(calls[1][0], /status=ALL/);
  assert.equal(changes.length, 1);
  assert.equal(app.editor.form, null);
});

test("수정은 최신 상세에서 시작하고 바꾸지 않은 상태와 서버 필드는 전송하지 않는다", async () => {
  const calls = [];
  const changes = [];
  const path = adminPath + "/" + post.id;
  const app = createNoticeManager({ ...handlers, changed: id => changes.push(id) }, async (url, method, body) => {
    if (url.includes("?")) return page([]);
    calls.push([url, method, body]);
    return post;
  });
  await app.edit(post.id);
  assert.equal(app.editor.form.title, post.title);
  app.editor.form.title = " 수정 ";
  await app.save();
  await app.toggleStatus(post);
  await app.toggleStatus(draft);
  await app.togglePin(post);
  await app.remove(post.id);
  assert.equal(calls.length, 5);
  app.editor.deleting = post.id;
  await app.remove(post.id);
  assert.deepEqual(calls, [
    [path, "GET", undefined],
    [path, "PUT", { title: "수정", content: post.content }],
    [path + "/status", "PATCH", { status: "DRAFT" }],
    [path + "/status", "PATCH", { status: "PUBLISHED" }],
    [path + "/pin", "PATCH", { isPinned: false }],
    [path, "DELETE", undefined],
  ]);
  assert.deepEqual(changes, Array(5).fill(post.id));
  assert.deepEqual(noticeBody({ ...post, ...draft, isPinned: false }, post),
    { title: post.title, content: post.content, status: "DRAFT", isPinned: false });
});

test("저장 실패 시 입력을 유지하고 삭제된 공지는 편집을 종료한다", async () => {
  let status = 400;
  let updates = 0;
  const app = createNoticeManager({ ...handlers, changed: () => updates++ }, async (url, method) => {
    if (url.includes("?")) return page([]);
    if (method === "GET") return post;
    return fail(status);
  });
  await app.edit(post.id);
  app.editor.form.content = "입력한 본문";
  await app.save();
  assert.equal(app.editor.form.content, "입력한 본문");
  assert.equal(app.editor.busy, false);
  assert.equal(updates, 0);
  status = 404;
  await app.save();
  assert.equal(app.editor.form, null);
  assert.equal(updates, 1);
  assert.match(app.editor.error, /404/);
});

test("관리자 권한 만료와 화면 이탈 뒤 도착한 응답을 처리한다", async () => {
  for (const status of [401, 403]) {
    let expired = 0;
    const app = createNoticeManager({ ...handlers, unauthorized: () => expired++ }, () => fail(status));
    await app.list.load();
    await app.edit(post.id);
    await app.togglePin(post);
    assert.equal(expired, 3);
    assert.equal(app.editor.form, null);
  }
  const slow = Promise.withResolvers();
  const app = createNoticeManager(handlers, () => slow.promise);
  const pending = app.edit(post.id);
  app.dispose();
  slow.resolve(post);
  await pending;
  assert.equal(app.editor.form, null);
});

test("프록시는 인증을 분리하고 공개 HEAD와 관리자 PUT, PATCH, DELETE 204를 보존한다", async t => {
  const calls = [];
  const proxy = adminProxy(async (url, init) => {
    if (url.endsWith("/auth/login")) {
      return Response.json({ user: { role: "ADMIN", email: "admin@example.test" }, accessToken: "mock", expiresIn: 120 });
    }
    calls.push([url, init]);
    if (init.method === "DELETE") return new Response(null, { status: 204 });
    if (url.endsWith("/2")) return Response.json({ code: "NOTICE_NOT_FOUND" }, { status: 404 });
    return Response.json(post);
  });
  const server = express().use(express.json(), proxy).listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => server.close());
  const base = "http://127.0.0.1:" + server.address().port;
  const http = globalThis.fetch;
  const headers = { "X-NewsToon-Admin": "1", "Content-Type": "application/json" };
  const path = adminPath + "/1";
  assert.equal((await http(base + path, { method: "DELETE", headers })).status, 401);
  const login = await http(base + "/api/admin/auth/login", { headers, method: "POST", body: "{}" });
  const cookie = login.headers.get("set-cookie").split(";")[0];
  t.mock.method(globalThis, "fetch", (url, init) => http(base + url, {
    ...init, headers: { ...init.headers, cookie },
  }));
  await readNotice(publicPath + "/1");
  await assert.rejects(readNotice(publicPath + "/2", "HEAD"), { status: 404 });
  assert.equal(calls[0][1].headers, undefined);
  assert.equal(calls[1][1].method, "HEAD");
  assert.equal(calls[1][1].headers, undefined);
  await adminRequest(adminPath, "POST", { title: "공지" });
  await adminRequest(path, "PUT", { content: "본문" });
  await adminRequest(path + "/pin", "PATCH", { isPinned: true });
  assert.equal(await adminRequest(path, "DELETE"), undefined);
  await assert.rejects(adminRequest(adminPath + "/2", "GET"), /공지를 찾을 수 없습니다/);
  assert.equal(calls[2][1].headers.Authorization, "Bearer mock");
  assert.deepEqual(JSON.parse(calls[3][1].body), { content: "본문" });
  assert.deepEqual(JSON.parse(calls[4][1].body), { isPinned: true });
  assert.equal(calls[5][1].body, undefined);
  for (const [method, url] of [["PUT", adminPath], ["PATCH", path + "/views"], ["DELETE", publicPath + "/1"]]) {
    assert.equal((await http(base + url, { method, headers: { ...headers, cookie } })).status, 404);
  }
  assert.equal(calls.length, 7);
});
