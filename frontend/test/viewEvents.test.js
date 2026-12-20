import assert from "node:assert/strict";
import { once } from "node:events";
import test from "node:test";
import express from "express";
import { adminProxy } from "../adminProxy.js";
import { useReelNavigation } from "../src/reelNavigation.js";
import { createViewEvents } from "../src/viewEvents.js";
import { observePart } from "../src/viewExposure.js";

function fixture(respond = () => ({ status: 204 })) {
  const calls = [];
  const timers = new Set();
  let stored = null;
  const storage = {
    getItem: () => stored,
    setItem: (_, value) => { stored = value; },
    removeItem: () => { stored = null; },
  };
  const create = () => createViewEvents({
    storage: () => storage,
    async request(path, init) {
      calls.push({ path, ...init, data: JSON.parse(init.body) });
      return respond(calls.length);
    },
    schedule(fn) { timers.add(fn); return fn; },
    cancel(fn) { timers.delete(fn); },
  });
  async function retry() {
    assert.equal(timers.size, 1);
    const [next] = timers;
    timers.delete(next);
    await next();
  }
  const types = () => calls.map(c => c.data.eventType);
  return { create, calls, retry, timers, types, storage };
}

async function read(events, id, parts = [1, 2, 3, 4, "end"]) {
  for (const part of parts) await events.show(id, part);
}

test("표지와 잘못된 ID는 무시하고 건너뛴 컷을 본 뒤 다시 마무리에 도달해야 한다", async () => {
  const { create, calls, types } = fixture();
  const events = create();
  for (const id of ["0", "01", "demo", "9223372036854775808", 1]) await read(events, id);
  await read(events, "1", [0, "cover", 5, "end"]);
  assert.equal(calls.length, 0);
  await read(events, "1", [1, 4, "end", 3, 1, 2, 4]);
  assert.deepEqual(types(), ["START"]);
  await read(events, "1", ["end", 1, 2, 3, 4, "end"]);
  assert.deepEqual(types(), ["START", "FINISH"]);
  assert.equal(calls[0].path, "/api/toons/1/view-events");
  assert.equal(calls[0].method, "POST");
  assert.deepEqual(Object.keys(calls[0].data).sort(), ["eventType", "occurredAt", "viewSessionId"]);
});

test("4컷 판의 노출 순서와 관계없이 기사별로 진행하고 새로고침 후 이어 본다", async () => {
  const { create, calls, types } = fixture();
  const first = create();
  await read(first, "2", [3, 2, 4]);
  assert.equal(calls.length, 0);
  await read(first, "1", [1, 4]);
  await read(first, "2", [1, "end"]);
  first.dispose();
  const again = create();
  await read(again, "2");
  await read(again, "1", [1, "end", 2, 3, "end"]);
  assert.deepEqual(types(), ["START", "START", "FINISH", "FINISH"]);
  assert.equal(new Set(calls.map(c => c.data.viewSessionId)).size, 1);
  assert.equal(calls[3].path, calls[0].path);
  const other = fixture();
  await other.create().show("1", 1);
  assert.notEqual(other.calls[0].data.viewSessionId, calls[0].data.viewSessionId);
});

test("시작 응답을 잃으면 같은 본문으로 재전송하고 성공한 다음 도달을 보낸다", async () => {
  const { create, calls, types, retry, timers } = fixture(i => {
    if (i === 1) throw new TypeError("offline");
    return { status: i === 3 ? 503 : 204 };
  });
  const events = create();
  await read(events, "1");
  events.retryPending();
  assert.deepEqual(types(), ["START"]);
  await retry();
  await retry();
  assert.deepEqual(types(), ["START", "START", "FINISH", "FINISH"]);
  assert.equal(calls[0].body, calls[1].body);
  assert.equal(calls[2].body, calls[3].body);
  assert.equal(timers.size, 0);
});

test("서버에 시작 기록이 없을 때만 순서를 복구한다", async () => {
  const { create, calls, types, retry } = fixture(i => i === 2
    ? Response.json({ code: "INVALID_EVENT_ORDER" }, { status: 409 }) : { status: 204 });
  await read(create(), "2");
  await retry();
  assert.deepEqual(types(), ["START", "FINISH", "START", "FINISH"]);
  assert.equal(calls[0].body, calls[2].body);
  assert.equal(calls[1].body, calls[3].body);
});

test("연속 장애 시 자동 재시도를 제한하고 연결 복구 시 재개한다", async () => {
  const { create, calls, retry, timers } = fixture(i => ({ status: i <= 4 ? 429 : 204 }));
  const events = create();
  await events.show("1", 1);
  for (let i = 0; i < 3; i++) await retry();
  assert.equal(timers.size, 0);
  events.retryPending();
  assert.equal(calls.length, 5);
  assert.equal(new Set(calls.map(c => c.body)).size, 1);
});

test("로그인 전 요청은 취소하고 인증 실패를 비회원으로 재전송하지 않는다", async () => {
  const { create, calls, types, storage, timers } = fixture(i => ({ status: [503, 401, 204][i - 1] }));
  const events = create();
  await events.show("1", 1);
  events.setReader("member");
  assert.ok(calls[0].signal.aborted);
  assert.equal(timers.size, 0);
  await read(events, "1");
  events.retryPending();
  assert.equal(storage.getItem(), null);
  assert.equal(calls[1].headers.Authorization, "Bearer member");
  events.setReader(null);
  await events.show("1", 1);
  assert.equal(calls[2].headers.Authorization, undefined);
  assert.deepEqual(types(), ["START", "START", "START"]);
  assert.equal(new Set(calls.map(c => c.data.viewSessionId)).size, 3);
});

test("저장소가 차단되어도 현재 페이지에서 재생을 중복 집계하지 않는다", async () => {
  const sent = [];
  const events = createViewEvents({
    storage() { throw new Error("blocked"); },
    request(_, init) { sent.push(JSON.parse(init.body)); return { status: 204 }; },
  });
  await read(events, "1");
  await read(events, "1");
  assert.deepEqual(sent.map(b => b.eventType), ["START", "FINISH"]);
  assert.equal(sent[0].viewSessionId, sent[1].viewSessionId);
});

test("이미지 로드 후 활성 탭에서 절반 이상 보이는 컷만 한 번 인정한다", () => {
  let notify;
  let seen = 0;
  let observed = 0;
  class Observer {
    constructor(cb) { notify = cb; }
    observe() { observed++; }
    disconnect() { observed--; }
  }
  const image = Object.assign(new EventTarget(), {
    tagName: "IMG", isConnected: true, complete: false, naturalWidth: 0,
    ownerDocument: { visibilityState: "hidden" },
  });
  observePart(image, () => seen++, Observer);
  image.complete = true;
  image.dispatchEvent(new Event("load"));
  assert.equal(observed, 0);
  image.naturalWidth = 320;
  image.dispatchEvent(new Event("load"));
  assert.equal(observed, 1);
  const display = (ratio, height = 240) => notify([{
    isIntersecting: true, intersectionRatio: ratio, intersectionRect: { width: 320, height },
  }]);
  display(1);
  image.ownerDocument.visibilityState = "visible";
  display(1, 0);
  display(0.49);
  assert.equal(seen, 0);
  display(0.5);
  display(1);
  assert.equal(seen, 1);
  assert.equal(observed, 0);
});

test("4컷 다음에는 마무리를 열고 이전·다시 보기·판 전환을 구별한다", () => {
  const player = useReelNavigation();
  player.selectCut(3);
  player.nextCut();
  assert.equal(player.ending.value, true);
  player.navigate({ key: "ArrowLeft", preventDefault() {} });
  assert.equal(player.ending.value, false);
  assert.equal(player.activeCutIndex.value, 3);
  player.changeViewMode("grid");
  player.showEnding();
  assert.equal(player.ending.value, true);
  assert.equal(player.isPlaying.value, false);
  player.nextCut();
  assert.equal(player.ending.value, false);
  assert.equal(player.activeCutIndex.value, 0);
});

test("시청 프록시는 선택적 회원 인증만 전달하고 임의 회원과 쿼리를 거절한다", async t => {
  const calls = [];
  const app = express();
  app.use(express.json(), adminProxy(async (path, init) => {
    calls.push({ path, ...init });
    return new Response(null, { status: 204 });
  }));
  const server = app.listen(0, "127.0.0.1");
  t.after(() => server.close());
  await once(server, "listening");
  const url = "http://127.0.0.1:" + server.address().port + "/api/toons/2/view-events";
  const data = { eventType: "START", viewSessionId: crypto.randomUUID(), occurredAt: new Date().toISOString() };
  async function post(headers = {}, body = data, suffix = "") {
    return (await fetch(url + suffix, {
      method: "POST", headers: { "Content-Type": "application/json", Cookie: "nt_admin=test", ...headers },
      body: JSON.stringify(body),
    })).status;
  }
  assert.equal(await post(), 204);
  assert.equal(await post({ Authorization: "Bearer test" }), 204);
  assert.equal(await post({ Authorization: "Basic test" }), 401);
  assert.equal(await post({}, { ...data, userId: "3" }), 400);
  assert.equal(await post({}, data, "?x=1"), 400);
  assert.equal(calls.length, 2);
  assert.deepEqual(calls[0].headers, { "Content-Type": "application/json" });
  assert.equal(calls[1].headers.Authorization, "Bearer test");
  assert.deepEqual(JSON.parse(calls[1].body), data);
});
