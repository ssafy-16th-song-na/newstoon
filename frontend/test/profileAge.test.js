import assert from "node:assert/strict";
import { once } from "node:events";
import test from "node:test";
import express from "express";
import { adminProxy } from "../adminProxy.js";
import { createProfileAge } from "../src/profileAge.js";

const id = "9007199254740993";
const profile = (ageGroup, userId = id) => Response.json({ userId, ageGroup });
const failure = status => new Response(null, { status });

function setup(...responses) {
  const calls = [];
  const updates = [];
  const age = createProfileAge({
    request: async (url, init) => {
      calls.push([url, init]);
      return responses.shift();
    },
    updated: value => updates.push(value),
    expired: () => updates.push("expired"),
  });
  return { ...age, calls, updates };
}

test("미선택에서 다섯 구간을 저장하고 명시적인 null로 해제한 뒤 재조회한다", async () => {
  const choices = ["10s", "20s", "30s", "40s", "50p", null];
  const replies = choices.flatMap(value => [profile(value), profile(value)]);
  const age = setup(profile(null), ...replies);
  await age.open(null, null);
  await age.save();
  assert.equal(age.calls.length, 0);
  await age.open("reader", id);
  assert.equal(age.state.draft, null);
  age.select("50s");
  assert.equal(age.canSave(), false);
  for (const choice of choices) {
    age.select(choice);
    assert.equal(age.canSave(), true);
    await age.save();
    const [path, init] = age.calls.at(-1);
    assert.equal(path, "/api/auth/me/age-group");
    assert.equal(init.method, "PATCH");
    assert.equal(init.headers.Authorization, "Bearer reader");
    assert.deepEqual(JSON.parse(init.body), { ageGroup: choice });
    assert.equal(age.state.status, "saved");
    assert.equal(age.canSave(), false);
    await age.open("reader", id);
    assert.equal(age.calls.at(-1)[0], "/api/auth/me");
    assert.deepEqual({ ...age.state }, { status: "ready", saved: choice, draft: choice });
  }
  assert.equal(age.updates.at(-1), null);
});

test("조회 실패와 잘못된 응답은 미응답으로 저장하지 않고 재조회를 허용한다", async () => {
  const age = setup(failure(502), profile(undefined), profile("60s"), profile("10s", "other"), profile("20s"));
  await age.open("reader", id);
  for (let i = 0; i < 4; i++) {
    assert.equal(age.state.status, "loadError");
    age.select("30s");
    await age.save();
    assert.equal(age.canSave(), false);
    await age.reload();
  }
  assert.deepEqual(age.updates, ["20s"]);
  assert.ok(age.calls.every(([, init]) => init.method === "GET"));
});

test("저장 실패 시 선택은 유지하고 확인된 값만 반영한다", async () => {
  const age = setup(profile("20s"), failure(400), profile("40s"), profile(null));
  await age.open("reader", id);
  age.select(null);
  for (let i = 0; i < 2; i++) {
    await age.save();
    assert.deepEqual({ ...age.state }, { status: "saveError", saved: "20s", draft: null });
    assert.deepEqual(age.updates, ["20s"]);
  }
  await age.save();
  assert.deepEqual(age.updates, ["20s", null]);
});

test("응답이 유실되면 이전 값을 다시 선택해도 재저장할 수 있다", async () => {
  const lost = Promise.withResolvers();
  const age = setup(profile(null), lost.promise, profile(null));
  await age.open("reader", id);
  age.select("30s");
  const pending = age.save();
  await age.save();
  await age.open("reader", id);
  assert.equal(age.calls.length, 2);
  lost.reject(new Error("offline"));
  await pending;
  age.select(null);
  assert.equal(age.canSave(), true);
  await age.save();
  assert.equal(age.state.status, "saved");
});

test("이전 회원의 늦은 저장 및 인증 실패 응답이 새 세션을 덮어쓰지 않는다", async () => {
  for (const stale of [profile("40s"), failure(401)]) {
    const delayed = Promise.withResolvers();
    const age = setup(profile("20s"), delayed.promise, profile(null, "2"), failure(401));
    await age.open("first", id);
    age.select("40s");
    const pending = age.save();
    age.reset();
    await age.open("second", "2");
    delayed.resolve(stale);
    await pending;
    assert.deepEqual(age.updates, ["20s", null]);
    assert.equal(age.state.draft, null);
    age.select("50p");
    await age.save();
    assert.equal(age.updates.at(-1), "expired");
    assert.equal(age.state.status, "idle");
    assert.equal(age.state.draft, null);
  }
});

test("독자 프록시는 본인 조회와 변경에만 Bearer를 보내고 해제 본문을 보존한다", async t => {
  const calls = [];
  const server = express().use(express.json()).use(adminProxy(async (url, init) => {
    calls.push({ url, ...init });
    return profile(null);
  })).listen(0, "127.0.0.1");
  t.after(() => server.close());
  await once(server, "listening");
  const me = "http://127.0.0.1:" + server.address().port + "/api/auth/me";
  const endpoint = me + "/age-group";
  const headers = { Authorization: "Bearer reader", Cookie: "nt_admin=example", "Content-Type": "application/json" };
  const patch = data => ({ method: "PATCH", headers, body: JSON.stringify(data) });
  const clear = patch({ ageGroup: null });
  const anonymous = { Cookie: headers.Cookie, "Content-Type": "application/json" };
  assert.equal((await fetch(me, { headers: anonymous })).status, 401);
  assert.equal((await fetch(endpoint, { ...clear, headers: anonymous })).status, 401);
  for (const body of [{}, { ageGroup: 20 }, { ageGroup: null, userId: "2" }]) {
    assert.equal((await fetch(endpoint, patch(body))).status, 400);
  }
  assert.equal((await fetch(endpoint + "?id=2", clear)).status, 400);
  assert.equal((await fetch(me, clear)).status, 404);
  assert.equal((await fetch(endpoint, { headers })).status, 404);
  assert.equal((await fetch(me, { headers })).headers.get("Cache-Control"), "no-store");
  assert.equal((await fetch(endpoint, clear)).status, 200);
  assert.equal(calls.length, 2);
  assert.deepEqual(calls[0].headers, { Authorization: "Bearer reader" });
  assert.equal(calls[1].url, "http://127.0.0.1:8080/api/auth/me/age-group");
  assert.equal(calls[1].method, "PATCH");
  assert.deepEqual(calls[1].headers, { Authorization: "Bearer reader", "Content-Type": "application/json" });
  assert.deepEqual(JSON.parse(calls[1].body), { ageGroup: null });
});
