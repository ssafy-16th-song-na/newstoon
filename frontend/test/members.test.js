import assert from "node:assert/strict";
import { once } from "node:events";
import test from "node:test";
import express from "express";
import { adminProxy } from "../adminProxy.js";
import { adminApi, adminPatch } from "../src/admin/api.js";
import { createMembers, initialFilters } from "../src/admin/members.js";

const api = "/api/admin/members";
const user = {
  userId: "9223372036854775807", nickname: "테스트 독자", email: "reader@example.test",
  role: "USER", status: "ACTIVE", preferredStyleKey: null, createdAt: "2026-12-18T12:34:56",
};
const admin = { ...user, userId: "1", role: "ADMIN" };
const page = (items, totalElements = items.length, index = 0) => ({
  items, totalElements, page: index, size: 10, hasNext: totalElements > (index + 1) * 10,
});
const fail = (status, message = "요청 실패") => { throw Object.assign(new Error(message), { status }); };

test("닉네임 및 이메일 검색어를 인코딩하고 필터 변경 시 첫 페이지에서 조회한다", async () => {
  const paths = [];
  const app = createMembers(assert.fail, async path => {
    paths.push(path);
    if (path.endsWith("size=1")) return page([], 1);
    return page([admin], 15, 1);
  });
  await app.load(initialFilters, 1);
  assert.deepEqual(app.state.counts, { total: 15, active: 14, suspended: 1, admins: 1 });
  await app.load({ q: "  한글+%_&@test  ", role: "USER", status: "SUSPENDED" }, 0);
  assert.equal(paths.length, 4);
  const params = new URL(paths.at(-1), "http://localhost").searchParams;
  assert.deepEqual(Object.fromEntries(params), {
    q: "한글+%_&@test", role: "USER", status: "SUSPENDED", page: "0", size: "10",
  });
});

test("빈 검색 결과와 API 실패를 구분하고 다시 조회할 수 있다", async () => {
  let available = false;
  const app = createMembers(assert.fail, async () => available ? page([]) : fail(502));
  await app.load();
  assert.equal(app.state.records, null);
  assert.equal(app.state.error, "요청 실패");
  available = true;
  await app.load();
  assert.deepEqual(app.state.records.items, []);
  assert.equal(app.state.error, "");
});

test("다른 검색이나 상세로 전환한 뒤 이전 응답이 도착해도 덮어쓰지 않는다", async () => {
  const old = Promise.withResolvers();
  const slowDetail = Promise.withResolvers();
  const app = createMembers(assert.fail, async path => {
    if (path.includes("q=old")) return old.promise;
    if (path === api + "/" + user.userId) return slowDetail.promise;
    if (path === api + "/1") return admin;
    return page([admin]);
  });
  const first = app.load({ ...initialFilters, q: "old" }, 0);
  await app.load(initialFilters, 0);
  old.resolve(page([user]));
  await first;
  assert.deepEqual(app.state.records.items, [admin]);
  const previous = app.openDetail(user, true);
  await app.openDetail(admin);
  slowDetail.resolve(user);
  await previous;
  assert.equal(app.state.detail.userId, admin.userId);
  assert.equal(app.state.confirming, false);
});

test("관리자 및 변경 확인을 하지 않은 회원은 PATCH를 보내지 않는다", async () => {
  let writes = 0;
  const app = createMembers(assert.fail, async path => path.endsWith("/1") ? admin : user, () => writes++);
  await app.openDetail(admin, true);
  assert.equal(app.state.confirming, false);
  await app.changeStatus();
  await app.openDetail(user);
  await app.changeStatus();
  assert.equal(writes, 0);
  assert.equal(app.state.notice, "");
});

test("상세 조회 실패와 대상 변경 때는 이전 정보로 정지를 확인할 수 없다", async () => {
  const renamed = { ...user, nickname: "새 닉네임" };
  let deleted = true;
  const app = createMembers(assert.fail, async path => {
    if (path.includes("?")) return page([renamed]);
    return deleted ? fail(404, "회원 없음") : renamed;
  }, assert.fail);
  await app.openDetail(user, true);
  assert.equal(app.state.detailError, "회원 없음");
  assert.equal(app.state.confirming, false);
  deleted = false;
  await app.openDetail(user, true);
  assert.equal(app.state.confirming, false);
  assert.equal(app.state.records.items[0].nickname, renamed.nickname);
});

test("마지막 한 명을 정지하면 같은 필터의 유효한 페이지로 돌아가고 건수를 갱신한다", async () => {
  const calls = [];
  let suspended = false;
  const app = createMembers(assert.fail, async path => {
    if (!path.includes("?")) return user;
    const params = new URL(path, "http://localhost").searchParams;
    if (params.has("page")) {
      const index = Number(params.get("page"));
      calls.push([params.get("status"), index]);
      return page(index && suspended ? [] : [index ? user : admin], suspended ? 10 : 11, index);
    }
    return page([], params.has("role") ? 1 : params.has("status") ? Number(suspended) : 11);
  }, async (path, body) => {
    assert.equal(path, api + "/" + user.userId + "/status");
    assert.deepEqual(body, { status: "SUSPENDED" });
    suspended = true;
    return { ...user, ...body };
  });
  await app.load({ ...initialFilters, status: "ACTIVE" }, 1);
  await app.openDetail(user, true);
  await app.changeStatus();
  assert.deepEqual(calls, [["ACTIVE", 1], ["ACTIVE", 1], ["ACTIVE", 0]]);
  assert.equal(app.state.page, 0);
  assert.equal(app.state.records.totalElements, 10);
  assert.equal(app.state.counts.suspended, 1);
  assert.equal(app.state.selectedId, null);
  assert.match(app.state.notice, /정지했습니다/);
});

test("해제 중 중복 클릭을 막고 새 목록 조회 실패 시 이미 반영된 변경을 구분한다", async () => {
  const member = { ...user, status: "SUSPENDED" };
  const receipt = Promise.withResolvers();
  const writes = [];
  const app = createMembers(assert.fail, async path => path.includes("?") ? fail(502) : member,
    async (_, body) => { writes.push(body); return receipt.promise; });
  await app.openDetail(member, true);
  const first = app.changeStatus();
  await app.changeStatus();
  assert.equal(app.state.saving, true);
  assert.equal(app.state.notice, "");
  assert.deepEqual(writes, [{ status: "ACTIVE" }]);
  receipt.resolve(user);
  await first;
  assert.match(app.state.notice, /해제했습니다/);
  assert.equal(app.state.error, "요청 실패");
});

test("상세 조회 중 역할이나 상태가 바뀌면 변경을 취소하고 서버 목록을 갱신한다", async () => {
  const other = { ...user, role: "ADMIN" };
  const app = createMembers(assert.fail, async path => path.includes("?") ? page([other]) : other, assert.fail);
  await app.openDetail(user, true);
  await app.changeStatus();
  assert.equal(app.state.detail, null);
  assert.equal(app.state.records.items[0].role, "ADMIN");
  assert.match(app.state.notice, /다시 확인/);
});

test("404·409·연결 오류에서는 상태를 임의 변경하거나 자동 재전송하지 않는다", async () => {
  for (const status of [404, 409, 502]) {
    let writes = 0;
    const app = createMembers(assert.fail, async path => path.includes("?") ? page([user]) : user,
      async () => { writes++; fail(status); });
    await app.load();
    await app.openDetail(user, true);
    await app.changeStatus();
    await app.changeStatus();
    assert.equal(writes, 1);
    assert.equal(app.state.records.items[0].status, "ACTIVE");
    assert.equal(app.state.notice, "");
    assert.match(app.state.detailError, /상태를 다시 조회/);
    await app.load();
    assert.equal(app.state.detailError, "");
  }
});

test("인증이 만료되면 회원 정보를 닫고 화면을 떠난 뒤 응답을 무시한다", async () => {
  for (const status of [401, 403]) {
    let expired = 0;
    const app = createMembers(() => expired++, async path => path.includes("?") ? page([user]) : fail(status));
    await app.load();
    await app.openDetail(user);
    assert.equal(expired, 1);
    assert.equal(app.state.records, null);
    await app.load();
    assert.equal(app.state.records, null);
  }
  const response = Promise.withResolvers();
  const app = createMembers(assert.fail, () => response.promise);
  const pending = app.openDetail(user);
  app.dispose();
  response.resolve(user);
  await pending;
  assert.equal(app.state.detail, null);
});

test("관리자 프록시는 회원 조회와 상태 PATCH만 전달하고 응답별 안내를 반환한다", async t => {
  const calls = [];
  const proxy = adminProxy(async (url, init) => {
    if (url.endsWith("/auth/login")) {
      return Response.json({ user: admin, accessToken: "fixture-token", expiresIn: 120 });
    }
    calls.push([url, init]);
    if (init.method === "PATCH") return Response.json({ code: "ADMIN_PROTECTED" }, { status: 409 });
    if (url.endsWith("/2")) return Response.json({ code: "MEMBER_NOT_FOUND" }, { status: 404 });
    if (url.includes("q=invalid")) return Response.json({ code: "INVALID_PARAMETER", field: "q" }, { status: 400 });
    return Response.json(page([admin]));
  });
  const server = express().use(express.json(), proxy).listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => server.close());
  const base = "http://127.0.0.1:" + server.address().port;
  const http = globalThis.fetch;
  const headers = { "X-NewsToon-Admin": "1", "Content-Type": "application/json" };
  const path = api + "/1/status";
  assert.equal((await http(base + path, { headers, method: "PATCH", body: "{}" })).status, 401);
  const session = await http(base + "/api/admin/auth/login", { headers, method: "POST", body: "{}" });
  const cookie = session.headers.get("set-cookie").split(";")[0];
  t.mock.method(globalThis, "fetch", (url, init) => http(base + url, {
    ...init, headers: { ...init.headers, Cookie: cookie },
  }));
  assert.deepEqual((await adminApi(api + "?q=a%2Bb")).items, [admin]);
  await assert.rejects(adminPatch(path, { status: "SUSPENDED" }), /관리자 계정/);
  await assert.rejects(adminApi(api + "/2"), /회원을 찾을 수 없습니다/);
  await assert.rejects(adminApi(api + "?q=invalid"), /254자/);
  assert.equal(calls[0][0], "http://127.0.0.1:8000" + api + "?q=a%2Bb");
  assert.equal(calls[1][1].headers.Authorization, "Bearer fixture-token");
  assert.deepEqual(JSON.parse(calls[1][1].body), { status: "SUSPENDED" });
  for (const [method, url] of [["POST", path], ["PATCH", api + "/1/role"], ["DELETE", api + "/1"]]) {
    const res = await http(base + url, { method, headers: { ...headers, cookie } });
    assert.equal(res.status, 404);
  }
  assert.equal(calls.length, 4);
});
