import assert from "node:assert/strict";
import { once } from "node:events";
import test from "node:test";
import express from "express";
import { effectScope, ref } from "vue";
import { adminProxy } from "../adminProxy.js";
import { askArticle, loadSuggestions, questionWithCut, useChatSuggestions, useReaderChat, validQuestion } from "../src/readerChat.js";
import { loadReels, feedRoute, matchesCategory } from "../src/readerReels.js";
import policy from "../../docs/api/examples/policy-briefing.json" with { type: "json" };
import globalToon from "../../docs/api/examples/global-voices.json" with { type: "json" };

const big = "9223372036854775807";
const source = {
  kind: "ARTICLE", number: 1, title: "기사", publisher: "발행처", locator: "첫 문단", url: "https://example.org/news",
};
const answer = {
  toonId: big, answerType: "LOCAL", status: "ANSWERED", answer: "요약 [1]", citations: [source],
};

function session(t, ask) {
  const scope = effectScope();
  const id = ref(big);
  t.after(() => scope.stop());
  return { id, ...scope.run(() => useReaderChat(() => id.value, ask)) };
}

test("홈과 릴스 경로에서 두 번째 페이지의 국내·해외 기사까지 탐색한다", async () => {
  const rows = await loadReels(async path => {
    if (path.includes("?")) return Response.json(path.endsWith("=0")
      ? { items: [1,2,3,4,5,6].map(id => ({ id: String(id) })), hasNext: true }
      : { items: [{ id: "6" }, { id: big }], hasNext: false });
    const id = path.split("/").at(-1);
    return Response.json({ ...policy, id, category: id === big ? "GLOBAL" : "SOCIETY" });
  });
  assert.equal(rows.length, 7);
  assert.deepEqual(feedRoute("/home/GLOBAL"), { section: "home", category: "GLOBAL" });
  assert.equal(feedRoute("/reels/SOCIETY").category, "SOCIETY");
  assert.equal(rows.filter(t => matchesCategory(t, "DOMESTIC")).length, 6);
  assert.equal(rows.find(t => matchesCategory(t, "GLOBAL")).id, big);
  assert.deepEqual(await loadReels(async () => Response.json({ items: [] })), []);
  await assert.rejects(loadReels(async () => Response.json({ items: [], hasNext: true })));
});

test("공개 피드 순서와 문자열 ID를 보존하고 다른 ID의 상세와 모의 목록은 제외한다", async () => {
  const cards = [{ id: big }, { id: "2" }, { id: globalToon.id }];
  const reels = await loadReels(async path => {
    if (path === "/api/toons?size=50&page=0") return Response.json({ items: cards });
    if (path.endsWith(big)) return Response.json({ ...policy, id: big });
    return Response.json(globalToon);
  });
  assert.deepEqual(reels.map(t => t.id), [big, globalToon.id]);
  assert.equal(reels[0].sourceUrl, policy.source.url);
  assert.equal(reels[1].cuts[0].primaryDialogue, globalToon.cuts[0].captionText);
  const mock = Response.json({ items: cards }, { headers: { "X-NewsToon-Mock": "1" } });
  assert.deepEqual(await loadReels(async () => mock), []);
  await assert.rejects(loadReels(async () => new Response(null, { status: 503 })));
});

test("유니코드 300자 경계와 공백, 예시 ID, 연속 전송을 검사한다", async t => {
  assert.ok(validQuestion("😀".repeat(300)));
  assert.equal(validQuestion("😀".repeat(301)), false);
  const delay = Promise.withResolvers();
  const ask = t.mock.fn(() => delay.promise);
  const { state, send, id } = session(t, ask);
  await send("  ");
  await send("가".repeat(301));
  id.value = "toon-example";
  await send("질문");
  assert.equal(ask.mock.callCount(), 0);
  id.value = big;
  const pending = send(" 질문 ");
  assert.equal(state.loading, true);
  await send("중복");
  assert.equal(ask.mock.callCount(), 1);
  assert.equal(ask.mock.calls[0].arguments[1], "질문");
  delay.resolve({ text: "답변" });
  await pending;
  assert.equal(state.loading, false);
});

test("성공과 근거 부족을 구분하고 잘못된 출처, 다른 기사, 알 수 없는 응답은 거절한다", async () => {
  const read = data => askArticle(big, "질문", undefined, async () => Response.json({ ...answer, ...data }));
  const sources = [source, { ...source, number: 2, kind: "SUPPLEMENT", url: "https://example.org/more" }];
  const result = await read({ answer: "발췌 [1] [2]", citations: sources });
  assert.equal(result.label, "로컬 발췌");
  assert.deepEqual(result.citations, sources);
  assert.deepEqual(await read({ status: "INSUFFICIENT_EVIDENCE", answer: "자료 부족", citations: [] }),
    { text: "자료 부족", label: "근거 부족", citations: [] });
  assert.deepEqual(await read({ answerType: "GMS", answer: "요약 답변 [1]", citations: [source] }),
    { text: "요약 답변 [1]", label: "AI 답변", citations: [source] });
  assert.deepEqual(await read({ answerType: "GMS", answer: "기사에 직접 언급된 내용은 아니지만 배경을 설명하면...", citations: [] }),
    { text: "기사에 직접 언급된 내용은 아니지만 배경을 설명하면...", label: "AI 배경 설명", citations: [] });
  for (const data of [
    { toonId: "2" }, { status: "UNKNOWN" }, { answerType: "EXAMPLE" }, { citations: [] },
    { status: "INSUFFICIENT_EVIDENCE" }, { citations: [{ ...source, number: 2 }] },
    { answerType: "GMS", citations: [{ ...source, url: "javascript:alert(1)" }] },
    { citations: [{ ...source, url: "javascript:alert(1)" }] },
    { citations: [{ ...source, url: "https://person@example.org" }] },
  ]) await assert.rejects(read(data));
});

test("A→B→A 전환과 초기화 후 도착한 성공·오류가 새 질문을 덮어쓰지 않는다", async t => {
  const delays = [];
  const { state, send, reset, id } = session(t, (_, question, signal) => {
    const delay = Promise.withResolvers();
    delays.push({ ...delay, signal });
    return delay.promise;
  });
  const first = send("A");
  state.input = "작성 중인 다른 질문";
  id.value = "2";
  assert.ok(delays[0].signal.aborted);
  assert.equal(state.input, "");
  assert.equal(state.loading, false);
  const second = send("B");
  id.value = big;
  const latest = send("새 질문");
  delays[0].resolve({ text: "지난 답" });
  delays[1].reject(new Error());
  await Promise.all([first, second]);
  assert.equal(state.error, "");
  assert.equal(state.loading, true);
  assert.deepEqual(state.messages.map(m => m.text), ["새 질문"]);
  reset();
  assert.ok(delays[2].signal.aborted);
  delays[2].resolve({ text: "초기화 전의 답" });
  await latest;
  assert.deepEqual(state.messages, []);
  assert.equal(state.loading, false);
});

test("실패 후 같은 질문을 재시도해도 한 번만 표시하며 기사마다 완료한 대화만 복원한다", async t => {
  let status = 502;
  const { state, send, id } = session(t, async () => {
    if (status) throw Object.assign(new Error(), { status });
    return { text: "발췌 [1]", citations: [source] };
  });
  await send("질문");
  assert.ok(state.error);
  assert.equal(state.failed, "질문");
  status = 0;
  await send(state.failed);
  assert.deepEqual(state.messages.map(m => m.text), ["질문", "발췌 [1]"]);
  id.value = "2";
  assert.deepEqual(state.messages, []);
  status = 404;
  await send("비공개");
  assert.match(state.error, /공개/);
  assert.equal(state.failed, "");
  id.value = big;
  assert.equal(state.error, "");
  assert.deepEqual(state.messages[1].citations, [source]);
});

test("추천 질문은 기사 ID, 응답 형식과 길이를 확인하고 중복을 제거한다", async () => {
  const read = (questions, toonId = big) => loadSuggestions(big, undefined, async () => Response.json({ toonId, questions }));
  assert.deepEqual(await read([" 질문 ", "질문", "두 번째"]), ["질문", "두 번째"]);
  assert.deepEqual(await read([]), []);
  await assert.rejects(read(["질문"], "2"));
  for (const invalid of [null, "문자열", [1], [" "], ["가".repeat(301)]]) await assert.rejects(read(invalid));
  await assert.rejects(loadSuggestions(big, undefined, async () => new Response(null, { status: 503 })));
});

test("추천 목록은 기사 전환, 오류, 재시도와 패널 종료 후 늦은 응답을 구분한다", async t => {
  const scope = effectScope();
  t.after(() => scope.stop());
  const id = ref(null);
  const calls = [];
  const { state, retry } = scope.run(() => useChatSuggestions(() => id.value, (key, signal) => {
    const pending = Promise.withResolvers();
    calls.push({ key, signal, ...pending });
    return pending.promise;
  }));
  assert.equal(calls.length, 0);
  id.value = big;
  calls[0].resolve(["국내"]);
  await calls[0].promise;
  assert.deepEqual(state.questions, ["국내"]);
  id.value = "2";
  assert.deepEqual(state.questions, []);
  assert.equal(state.status, "loading");
  id.value = big;
  id.value = "2";
  assert.ok(calls[1].signal.aborted && calls[2].signal.aborted);
  calls[3].resolve(["해외"]);
  await calls[3].promise;
  calls[1].resolve(["예전 해외"]);
  calls[2].reject(new Error());
  await Promise.allSettled([calls[1].promise, calls[2].promise]);
  assert.deepEqual(state.questions, ["해외"]);
  assert.equal(state.status, "ready");
  id.value = "3";
  calls[4].reject(new Error());
  await calls[4].promise.catch(() => {});
  assert.equal(state.status, "error");
  assert.deepEqual(state.questions, []);
  retry();
  assert.equal(calls[5].key, "3");
  calls[5].resolve([]);
  await calls[5].promise;
  assert.equal(state.status, "empty");
  id.value = big;
  scope.stop();
  assert.ok(calls[6].signal.aborted);
});

test("프록시는 공개 조회와 질문에 인증을 전달하지 않고 본문·대화 추가를 거절한다", async t => {
  const calls = [];
  const proxy = adminProxy(async (url, options) => {
    calls.push({ url, options });
    if (url.endsWith("/2/chat")) return Response.json({ code: "TOON_NOT_FOUND" }, { status: 404 });
    if (url.endsWith("/chat/suggestions")) {
      return Response.json({ toonId: big, questions: ["검수한 질문"] }, {
        headers: { "X-NewsToon-Chat-Mode": "GMS", "X-Internal": "private" },
      });
    }
    return Response.json(url.endsWith("/chat") ? answer : { items: [] });
  });
  const server = express().use(express.json(), proxy).listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => server.close());
  const base = "http://127.0.0.1:" + server.address().port;
  const request = (path, init = {}) => fetch(base + path, {
    ...init, headers: { ...init.headers, authorization: "Bearer mock", cookie: "nt_admin=mock" },
  });
  await loadReels(request);
  assert.equal(calls[0].url, "http://127.0.0.1:8000/api/toons?size=50&page=0");
  assert.equal(calls[0].options.headers, undefined);
  const result = await askArticle(big, "질문", undefined, request);
  assert.deepEqual(result.citations, [source]);
  assert.equal(calls[1].url, "http://127.0.0.1:8000/api/toons/" + big + "/chat");
  assert.deepEqual(calls[1].options.headers, { "Content-Type": "application/json" });
  assert.deepEqual(JSON.parse(calls[1].options.body), { question: "질문" });
  await assert.rejects(askArticle("2", "질문", undefined, request), { status: 404 });
  const init = {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ question: "질문", history: [], toon: {} }),
  };
  assert.equal((await request("/api/toons/1/chat", init)).status, 400);
  assert.equal((await request("/api/toons/toon-local/chat", init)).status, 404);
  assert.equal(calls.length, 3);
  assert.deepEqual(await loadSuggestions(big, undefined, request), ["검수한 질문"]);
  assert.equal(calls[3].url, "http://127.0.0.1:8000/api/toons/" + big + "/chat/suggestions");
  assert.equal(calls[3].options.headers, undefined);
  const publicRead = await request("/api/toons/" + big + "/chat/suggestions");
  assert.equal(publicRead.headers.get("cache-control"), "no-store");
  assert.equal(publicRead.headers.get("x-newstoon-chat-mode"), "GMS");
  assert.equal(publicRead.headers.get("x-internal"), null);
  assert.equal((await request("/api/toons/local/chat/suggestions")).status, 404);
  assert.equal(calls.length, 5);
});

test("가입 정보의 글자 수, UTF-8 바이트 길이와 비밀번호 확인을 검증한다", async () => {
  const { signupProblem } = await import("../src/readerSession.js");
  assert.match(signupProblem(" 가 ", "가".repeat(8), ""), /닉네임/);
  assert.match(signupProblem("독자", "가".repeat(25), ""), /72/);
  assert.match(signupProblem("독자", "가".repeat(24), ""), /일치/);
  assert.equal(signupProblem("독자", "가".repeat(24), "가".repeat(24)), "");
});

test("잘못된 인증 응답과 재로그인 전의 만료 콜백을 무시한다", async () => {
  const { validReaderSession, sessionExpiry } = await import("../src/readerSession.js");
  const session = { accessToken: "test", tokenType: "Bearer", user: { userId: "7", nickname: "독자" }, expiresIn: 9 };
  assert.ok(validReaderSession(session));
  for (const bad of [{ accessToken: "" }, { expiresIn: -1 }, { expiresIn: undefined }, { user: null }, { tokenType: "Basic" }]) {
    assert.ok(!validReaderSession({ ...session, ...bad }));
  }
  let expired = 0;
  const queue = [];
  const timer = sessionExpiry(() => expired++, {
    setTimeout(fn, ms) { queue.push({ fn, ms }); }, clearTimeout() {},
  });
  timer.start(9);
  timer.start(18);
  assert.equal(queue[0].ms, 9000);
  queue[0].fn();
  assert.equal(expired, 0);
  queue[1].fn();
  assert.equal(expired, 1);
  timer.start(5);
  timer.cancel();
  queue[2].fn();
  assert.equal(expired, 1);
});

test("컷 질문에만 선택한 장면을 붙이고 본문과 함께 300자 제한을 검사한다", async t => {
  const cut = { cutOrder: 3, primaryDialogue: "환경 정보를 확인해요." };
  const question = "어디에서 확인할까요?";
  const sent = [];
  const chat = session(t, async (_, text) => {
    sent.push(text);
    return { text: "본문", citations: [source] };
  });
  chat.state.input = question;
  await chat.sendInput(cut);
  assert.equal(chat.state.input, "");
  await chat.send(question);
  assert.deepEqual(sent, ['[3컷] "환경 정보를 확인해요."\n' + question, question]);
  assert.equal(chat.state.messages[1].citations[0].publisher, "발행처");
  assert.equal(validQuestion(questionWithCut("가".repeat(300), cut)), false);
  const long = questionWithCut(question, { ...cut, primaryDialogue: "🌏".repeat(400) });
  assert.equal(validQuestion(long), true);
  assert.ok(long.endsWith(question));
});

test("컷 대사를 포함하면 300자를 넘겨도 기사 추천 질문은 원문으로 전송한다", async t => {
  const cut = { cutOrder: 2, primaryDialogue: "긴 대사".repeat(40) };
  const suggested = "가".repeat(299) + "?";
  const sent = [];
  const chat = session(t, async (_, text) => {
    sent.push(text);
    return { text: "답변" };
  });
  chat.state.input = "   ";
  await chat.sendInput(cut);
  chat.state.input = suggested;
  await chat.sendInput(cut);
  assert.deepEqual(sent, []);
  assert.equal(chat.state.input, suggested);
  await chat.send(suggested);
  assert.deepEqual(sent, [suggested]);
  assert.equal(chat.state.input, suggested);
  await chat.sendInput();
  assert.deepEqual(sent, [suggested, suggested]);
  assert.equal(chat.state.input, "");
});

test("컷 질문을 다시 보내면 대사는 한 번만 붙고 새 초안은 유지된다", async t => {
  const sent = [];
  const chat = session(t, async (_, text) => {
    sent.push(text);
    if (sent.length === 1) throw new Error();
    return { text: "답변" };
  });
  chat.state.input = "이 정보는 어디 있나요?";
  await chat.sendInput({ cutOrder: 4, primaryDialogue: "제품 정보를 확인해요." });
  chat.state.input = "새 질문";
  await chat.send(chat.state.failed);
  const expected = '[4컷] "제품 정보를 확인해요."\n이 정보는 어디 있나요?';
  assert.deepEqual(sent, [expected, expected]);
  assert.equal(chat.state.input, "새 질문");
});
