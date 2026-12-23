import assert from "node:assert/strict";
import { once } from "node:events";
import test from "node:test";
import express from "express";
import { adminProxy } from "../adminProxy.js";
import { checkPrompt, createVariants, labels, originalStyle, styleChoices } from "../src/variants.js";

const id = "9223372036854775807";
const path = "/api/toons/" + id + "/variants";
const uuid = "c549c7be-7249-4388-a580-3f680ce65410";
const animals = ["BAMI", "YEONDU"];
const style = "PASTEL_CUTE";
const catalog = {
  styles: [{ styleKey: style }, { styleKey: "RETRO_COMIC" }],
  characters: animals.map(characterId => ({ characterId })),
  defaultCharacterIds: { PASTEL_CUTE: animals, RETRO_COMIC: animals, CUSTOM: animals },
  customMaxLength: 60, dailyCustomLimit: 3, localConfigured: false, promptVersion: "v2",
};
const image = () => new Response("jpeg", { headers: { "Content-Type": "image/jpeg" } });
const fail = status => new Response(null, { status });
function view(key = style, cached = true) {
  return {
    variantId: uuid, toonId: id, styleKey: key, characterIds: animals, cached, promptVersion: "v2",
    generationSource: key === style ? "PREGENERATED" : "LOCAL",
    cuts: ["SETUP", "DEVELOPMENT", "TURN", "RESOLUTION"].map((beat, i) => ({
      cutOrder: i + 1, beat, altText: "장면", captionText: "대사 " + i, speakerName: null,
      imageUrl: "/images/variants/" + uuid + "/0" + (i + 1) + ".jpg",
    })),
  };
}

async function fixture(t, { local = false, token = null, handle, decode = async () => {} } = {}) {
  const calls = [];
  const events = [];
  const ctrl = createVariants({
    login: () => events.push("login"), expired: () => events.push("expired"), decode,
    async request(url, init) {
      calls.push({ url, ...init });
      const override = await handle?.(url, init);
      if (override) return override;
      if (url === "/api/styles") return Response.json({ ...catalog, localConfigured: local });
      if (url.startsWith("/images/")) return image();
      if (url === path) return Response.json(view(JSON.parse(init.body).styleKey, false), { status: 201 });
      if (url === path + "?styleKey=" + style) return Response.json(view());
      return fail(409);
    },
  });
  t.after(() => ctrl.dispose());
  ctrl.context(id, token);
  await ctrl.open();
  return { ...ctrl, calls, events };
}

test("guest checks availability without generation and can view all four prepared panels", async t => {
  const { state, calls, apply, original } = await fixture(t);
  assert.deepEqual(state.previews, { PASTEL_CUTE: view().cuts[0].imageUrl });
  assert.deepEqual(state.availability, { PASTEL_CUTE: "ready", RETRO_COMIC: "unavailable" });
  await apply("RETRO_COMIC");
  assert.equal(calls.length, 3);
  await apply(style);
  assert.equal(state.active.cuts[3].primaryDialogue, "대사 3");
  assert.equal(state.active.cuts[0].sceneBanner, "장면");
  assert.ok(calls.every(c => !c.headers?.Authorization && !c.body));
  const url = state.active.cuts[0].imageUrl;
  assert.equal((await fetch(url)).status, 200);
  original();
  assert.equal(state.active, null);
  await assert.rejects(fetch(url));
});

test("화풍 패널과 기본 화풍 복원이 동시에 열리면 같은 조회 결과를 기다린다", async t => {
  const { open, state, calls } = await fixture(t);
  calls.length = 0;
  const panel = open(true);
  const preferred = open().then(() => state.availability[style]);
  await panel;
  assert.equal(await preferred, "ready");
  assert.equal(calls.filter(call => call.url === "/api/styles").length, 1);
  assert.equal(calls.filter(call => call.url.startsWith(path + "?")).length, catalog.styles.length);
  assert.ok(calls.every(call => !call.body));
});

test("original and ink artwork stay distinct across the picker and saved preferences", () => {
  assert.equal(labels[originalStyle], "오리지널");
  assert.equal(labels.EDITORIAL, "잉크 웹툰");
  assert.equal(labels.PASTEL_CUTE, "포근한 파스텔");
  assert.equal(labels.SITCOM_2D, "컬러 카툰");
  assert.equal(labels.HAND_DRAWN, "손그림 웹툰");
  assert.equal(labels.YELLOW_SITCOM, "심슨풍 시트콤");
  assert.ok(!styleChoices.some(item => item.key === "CUSTOM"));
  assert.equal(new Set(styleChoices.map(item => item.key)).size, styleChoices.length);
});

test("previews never use malformed image locations from variant responses", async t => {
  const bad = view();
  bad.cuts[0].imageUrl = "https://example.test/other.jpg";
  const { state, calls } = await fixture(t, {
    handle: url => url.startsWith(path + "?") ? Response.json(bad) : undefined,
  });
  assert.deepEqual(state.previews, {});
  assert.equal(state.availability[style], "error");
  assert.ok(calls.every(c => c.url.startsWith("/api/")));
});

test("the picker lists only usable presets for the current article and cast", async t => {
  const ctrl = await fixture(t);
  const visible = () => ctrl.availableStyles().map(s => s.styleKey);
  assert.deepEqual(visible(), [style]);
  const pending = ctrl.select("BAMI");
  assert.deepEqual(visible(), []);
  await pending;
  assert.deepEqual(visible(), []);
  await ctrl.select();
  assert.deepEqual(visible(), [style]);
  ctrl.context("2", null);
  assert.deepEqual(ctrl.state.previews, {});
  assert.deepEqual(visible(), []);
  await ctrl.open();
  assert.deepEqual(visible(), []);
  assert.ok(ctrl.calls.every(call => !call.method));

  const local = await fixture(t, { local: true });
  assert.deepEqual(local.availableStyles().map(s => s.styleKey), [style, "RETRO_COMIC"]);
});

test("a later cast wins over a slow lookup and characterIds retain selection order", async t => {
  const delayed = Promise.withResolvers();
  const { state, select, calls } = await fixture(t, {
    handle: url => url.endsWith("styleKey=PASTEL_CUTE&characterIds=YEONDU") ? delayed.promise : undefined,
  });
  const first = select("YEONDU");
  assert.ok(calls.some(c => c.url.endsWith("characterIds=YEONDU")));
  await select("BAMI");
  assert.ok(calls.some(c => c.url.endsWith("&characterIds=YEONDU&characterIds=BAMI")));
  delayed.resolve(Response.json({ ...view(), characterIds: ["YEONDU"] }));
  await first;
  assert.equal(state.availability[style], "unavailable");
  await select();
  assert.equal(state.availability[style], "ready");
});

test("direct input follows the server's NFC, character and code point rules", () => {
  assert.equal(checkPrompt("  가   기자, 연필·수채-2  ", 60).value, "가 기자, 연필·수채-2");
  assert.equal(checkPrompt("𐐀".repeat(60), 60).error, "");
  for (const text of ["", "  ·,", "가".repeat(61), "기자\n", "그림!", "a\t", "😄", " a".padStart(513)]) {
    assert.ok(checkPrompt(text, 60).error, text);
  }
});

test("sign-in retains draft but never submits it automatically, private images require Bearer", async t => {
  const { state, calls, events, apply, context } = await fixture(t);
  state.draft = "   고양이    기자 ";
  await apply("CUSTOM");
  assert.deepEqual(events, ["login"]);
  context(id, "reader");
  assert.equal(calls.length, 3);
  await apply("CUSTOM");
  assert.deepEqual(JSON.parse(calls[3].body), { styleKey: "CUSTOM", customPrompt: "고양이 기자" });
  assert.ok(calls.slice(3).every(c => c.headers.Authorization === "Bearer reader" && c.redirect === "error"));
  assert.ok(calls.every(c => !c.url.includes("reader") && !c.url.includes("고양이")));
  const url = state.active.cuts[2].imageUrl;
  context(id, null);
  assert.equal(state.active, null);
  assert.equal(state.draft, "");
  await assert.rejects(fetch(url));
});

test("request, conflict and retry preserve the last displayed version until all four images decode", async t => {
  const gate = Promise.withResolvers();
  const entered = Promise.withResolvers();
  let count = 0;
  const { apply, state, calls, open } = await fixture(t, {
    token: "reader", local: true,
    handle(url) {
      if (url !== path) return;
      count++;
      if (count === 1) return fail(409);
      if (count === 2) return fail(502);
    },
    decode() {
      if (count === 3) {
        entered.resolve();
        return gate.promise;
      }
    },
  });
  await apply(style);
  assert.ok(calls.every(c => !c.headers?.Authorization));
  const previous = state.active;
  await apply("RETRO_COMIC");
  assert.equal(state.active, previous);
  assert.equal(state.availability.RETRO_COMIC, "unavailable");
  assert.match(state.error, /준비된 화풍/);
  await open(true);
  await apply("RETRO_COMIC");
  assert.equal(state.active, previous);
  assert.equal(state.retry, "RETRO_COMIC");
  const pending = apply(state.retry);
  await entered.promise;
  assert.equal(state.pending, "RETRO_COMIC");
  assert.equal(state.active, previous);
  await apply(style);
  assert.equal(count, 3);
  gate.resolve();
  await pending;
  assert.equal(state.active.styleKey, "RETRO_COMIC");
  assert.equal(state.availability.RETRO_COMIC, "ready");
  assert.equal(state.pending, "");
  await assert.rejects(fetch(previous.cuts[0].imageUrl));
});

test("no credential is sent to unvalidated image paths or mismatched results", async t => {
  let response;
  const { calls, state, apply } = await fixture(t, {
    token: "reader", handle: url => url === path ? Response.json(response) : undefined,
  });
  state.draft = "연필";
  for (const corrupt of [
    v => { v.cuts[3].imageUrl = "https://example.org/image.jpg"; },
    v => { v.cuts.pop(); }, v => { v.cuts[2].beat = "SETUP"; },
    v => { v.toonId = "1"; }, v => { v.characterIds = ["YEONDU", "BAMI"]; },
    v => { v.generationSource = "MOCK"; }, v => { v.cached = false; },
    v => { v.promptVersion = "v1"; }, v => { v.styleKey = style; },
  ]) {
    response = view("CUSTOM");
    corrupt(response);
    await apply("CUSTOM");
    assert.ok(state.error);
    assert.equal(state.active, null);
  }
  assert.ok(calls.every(c => c.url.startsWith("/api/")));
});

test("failed decode and article navigation release partial assets and ignore late results", async t => {
  const gate = Promise.withResolvers();
  const entered = Promise.withResolvers();
  const urls = [];
  const { apply, context, state } = await fixture(t, {
    async decode(url) {
      urls.push(url);
      if (urls.length === 3) throw new Error();
      if (urls.length === 8) {
        entered.resolve();
        await gate.promise;
      }
    },
  });
  await apply(style);
  assert.equal(state.active, null);
  assert.equal(state.retry, style);
  assert.equal(state.availability[style], "retry");
  const pending = apply(style);
  await entered.promise;
  context("2", null);
  gate.resolve();
  await pending;
  assert.equal(state.active, null);
  assert.equal(state.id, "2");
  assert.equal(state.error, "");
  for (const url of urls) await assert.rejects(fetch(url));
});

test("custom failures, daily limit and expired reader session do not discard the current public view", async t => {
  let status = 429;
  const { state, events, apply } = await fixture(t, {
    token: "reader", handle: url => url === path ? fail(status) : undefined,
  });
  await apply(style);
  const current = state.active;
  state.draft = "만화";
  await apply("CUSTOM");
  assert.match(state.error, /한도/);
  status = 409;
  await apply("CUSTOM");
  assert.match(state.error, /지금 이용/);
  status = 401;
  await apply("CUSTOM");
  assert.deepEqual(events, ["expired"]);
  assert.equal(state.active, current);
});

test("proxy separates anonymous GET, reader POST and private JPEG and rejects extra fields", async t => {
  const calls = [];
  const server = express().use(express.json()).use(adminProxy(async (url, init) => {
    calls.push({ url, ...init });
    if (url.includes("/images/")) return image();
    return init.method === "POST" ? Response.json({ code: "VARIANT_UNAVAILABLE" }, { status: 409 }) : Response.json(view());
  })).listen(0, "127.0.0.1");
  t.after(() => server.close());
  await once(server, "listening");
  const base = "http://127.0.0.1:" + server.address().port;
  const headers = { Authorization: "Bearer reader", Cookie: "nt_admin=admin", "Content-Type": "application/json" };
  const url = base + path;
  const post = { method: "POST", headers, body: JSON.stringify({ styleKey: "CUSTOM", customPrompt: "직접" }) };
  const query = "?styleKey=PASTEL_CUTE&characterIds=BAMI&characterIds=YEONDU";
  await fetch(base + "/api/styles", { headers });
  await fetch(url + query, { headers });
  assert.ok(calls[1].url.endsWith(path + query));
  assert.ok(calls.every(c => !c.headers));
  assert.equal((await fetch(url, { ...post, headers: {} })).status, 401);
  assert.equal((await fetch(url + "?id=1", post)).status, 400);
  const body = JSON.stringify({ styleKey: style, model: "other" });
  assert.equal((await fetch(url, { ...post, body })).status, 400);
  assert.equal(calls.length, 2);
  assert.equal((await fetch(url, post)).status, 409);
  assert.equal(calls[2].body, post.body);
  assert.deepEqual(calls[2].headers, { Authorization: "Bearer reader", "Content-Type": "application/json" });
  const jpeg = await fetch(base + view().cuts[0].imageUrl, { headers });
  assert.equal(jpeg.headers.get("Cache-Control"), "no-store");
  assert.equal(jpeg.headers.get("Content-Type"), "image/jpeg");
  assert.deepEqual(calls[3].headers, { Authorization: "Bearer reader" });
  assert.equal(calls[3].redirect, "error");
});

test("a broken image after a successful POST retries with an anonymous GET only", async t => {
  let generated = false;
  let broken = true;
  const { apply, state, calls, availableStyles } = await fixture(t, {
    token: "reader", local: true,
    handle(url) {
      if (url === path) generated = true;
      if (generated && url.endsWith("?styleKey=RETRO_COMIC")) return Response.json(view("RETRO_COMIC"));
      if (broken && url.endsWith("02.jpg")) return fail(404);
    },
  });
  await apply("RETRO_COMIC");
  assert.equal(state.active, null);
  assert.equal(state.availability.RETRO_COMIC, "retry");
  assert.deepEqual(availableStyles().map(s => s.styleKey), [style]);
  broken = false;
  await apply(state.retry);
  assert.equal(state.active.styleKey, "RETRO_COMIC");
  assert.deepEqual(availableStyles().map(s => s.styleKey), [style, "RETRO_COMIC"]);
  assert.equal(calls.filter(c => c.method === "POST").length, 1);
  assert.ok(calls.filter(c => c.method !== "POST").every(c => !c.headers?.Authorization));
});

test("logout cancels pending direct input without losing the visible public version", async t => {
  const deferred = Promise.withResolvers();
  const { apply, state, context } = await fixture(t, {
    token: "reader", handle: url => url === path ? deferred.promise : undefined,
  });
  await apply(style);
  const previous = state.active;
  state.draft = "고양이";
  const pending = apply("CUSTOM");
  context(id, null);
  deferred.resolve(Response.json(view("CUSTOM")));
  await pending;
  assert.equal(state.active, previous);
  assert.equal(state.draft, "");
  assert.equal(state.pending, "");
});
