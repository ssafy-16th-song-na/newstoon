import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const port = process.argv[2] ?? "8080";
assert.match(port, /^\d{1,5}$/);
const origin = "http://127.0.0.1:" + port;
const read = path => JSON.parse(readFileSync(new URL(path, import.meta.url), "utf8"));
const { articles } = read("./demo-evidence.json");
const catalog = read("../../../backend/src/main/resources/chat-suggestions.json");
// '신청 시기'와 '금액'을 안내하는 문단에 실제 날짜나 가격이 있는 것은 아니다.
const probes = new Map([
  ["freelance-main", "프리랜서는 혜택알리미에서 어떤 지원을 확인할 수 있나요?"],
  ["points-detail", "카드포인트 전환은 어떻게 신청하나요?"],
  ["solar-detail", "햇빛소득마을 설비용량 제한은?"],
]);
const scenarios = [
  ["farm", "공공임대용 농지를 몇 명에게 공급할 계획인가요?", "farm-main"],
  ["land-map", "지적통합증명부의 방문 발급 수수료는 얼마인가요?", "land-map-detail"],
  ["points", "카드포인트 전환 인센티브는 어떻게 지급하나요?", "points-background"],
  ["ai-watch", "AI 안전 지킴이는 몇 명으로 구성됐나요?", "ai-watch-detail"],
  ["rajab", "나빌 라자브는 2011년에 걸프 인권센터에서 어떤 직책을 맡았나요?", "rajab-role"],
  ["rajab", "걸프 인권센터는 보고서와 호소문을 어떤 두 언어로 발행하나요?", "gchr-outreach"],
  ["market", "디지털 온누리상품권 특별 할인 구매자는 총 몇 명인가요?"],
  ["driving", "국제운전면허증 발급 비용은 얼마인가요?"],
  ["rail-ai", "걸프 인권센터는 보고서를 어떤 언어로 발행하나요?"],
  ["rajab", "디지털 온누리상품권의 특별 할인 한도는 얼마인가요?"],
];

async function json(path, body) {
  const response = await fetch(origin + path, {
    method: body ? "POST" : "GET", signal: AbortSignal.timeout(15000),
    headers: { "Content-Type": "application/json" },
    body: body && JSON.stringify(body),
  });
  assert.equal(response.status, 200, path);
  return response.json();
}

const feed = await json("/api/toons?size=50");
assert.equal(feed.totalElements, 20, "시연 전용 DB의 기사 수");
const ids = new Map();
for (const item of feed.items) {
  const detail = await json("/api/toons/" + item.id);
  ids.set(detail.source.url, item.id);
}

const entries = new Map();
let count = 0;
let suggestionCount = 0;
for (const article of articles) {
  const source = article.documents.find(d => d.kind === "ARTICLE");
  const id = ids.get(source.url);
  assert.ok(id && !entries.has(source.id), source.id);
  const passages = new Map();
  for (const doc of article.documents) {
    for (const p of doc.passages) passages.set(p.id, { doc, p });
  }
  entries.set(source.id, { id, passages });
  const reviewed = catalog.find(row => row.sourceProvider === article.sourceProvider &&
    row.sourceArticleKey === article.sourceArticleKey && row.sourceRevision === article.sourceRevision);
  assert.ok(reviewed?.questions.length >= 3, source.id);
  const list = await json("/api/toons/" + id + "/chat/suggestions");
  assert.deepEqual(list, { toonId: id, questions: reviewed.questions.map(q => q.question) });
  for (const { question, passageId, anchor } of reviewed.questions) {
    const reply = await ask(source.id, question);
    assert.equal(reply.status, "ANSWERED", question);
    assert.equal(reply.citations[0]?.passageId, passageId, question);
    assert.ok(reply.answer.includes(anchor), question);
    suggestionCount++;
  }
  // 문단 자체로 색인 누락을 검사한다. 자연어 응답 검증은 아래 질문으로 분리한다.
  for (const { p } of passages.values()) {
    const reply = await ask(source.id, probes.get(p.id) ?? p.text);
    assert.equal(reply.status, "ANSWERED", p.id);
    assert.equal(reply.citations[0]?.passageId, p.id, p.id);
    count++;
  }
}
assert.equal(entries.size, 20);
assert.equal(count, 61);
console.log(`검수한 추천 질문 ${suggestionCount}개와 답변의 첫 인용 문단 대조 완료`);
console.log(`기사 ${entries.size}편 · 문단 ${count}개 색인과 인용 대조 완료`);

async function ask(key, question) {
  const { id, passages } = entries.get(key);
  const result = await json("/api/toons/" + id + "/chat", { question });
  assert.equal(result.toonId, id);
  assert.equal(result.answerType, "LOCAL");
  for (const [i, c] of result.citations.entries()) {
    const match = passages.get(c.passageId);
    assert.ok(match, key + " 외부 문단 " + c.passageId);
    const { doc, p } = match;
    for (const field of ["title", "publisher", "url", "kind", "updatedOn"]) assert.equal(c[field], doc[field]);
    assert.equal(c.locator, p.locator);
    assert.equal(c.number, i + 1);
    assert.equal(c.partNo, 1);
    assert.ok(result.answer.includes(p.text + " [" + c.number + "]"));
  }
  return result;
}

for (const [key, question, expected] of scenarios) {
  const reply = await ask(key, question);
  const cited = reply.citations.map(c => c.passageId);
  console.log(key, reply.status, cited.join(",") || "-", question);
  assert.equal(reply.status, expected ? "ANSWERED" : "INSUFFICIENT_EVIDENCE");
  if (expected) assert.deepEqual(cited, [expected]);
  else {
    assert.deepEqual(cited, []);
    assert.match(reply.answer, /답하기 어렵습니다/);
  }
}

const age = await ask("farm", "공공임대용 농지 공급 대상자의 평균 나이는?");
assert.equal(age.status, "INSUFFICIENT_EVIDENCE");
assert.deepEqual(age.citations, []);

// 예제의 고정 ID는 시연 DB의 실제 뉴스툰 ID와 다르다.
const examples = { "102": "k-dpp", "101": "rajab" };
const { cases } = read("./questions.json");
for (const { id, exampleToonId, question, evidenceIds } of cases) {
  const reply = await ask(examples[exampleToonId], question);
  assert.equal(reply.status, evidenceIds.length ? "ANSWERED" : "INSUFFICIENT_EVIDENCE", id);
  assert.deepEqual(reply.citations.map(c => c.passageId).sort(), [...evidenceIds].sort(), id);
}
console.log(`기존 예제 ${cases.length}문항과 평균 나이 질문 검증 완료`);
