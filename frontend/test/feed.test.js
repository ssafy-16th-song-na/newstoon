import assert from "node:assert/strict";
import { once } from "node:events";
import { after, before, test } from "node:test";
import express from "express";
import { feedMock } from "../mocks/feed.js";
import feed from "../../docs/api/examples/feed.json" with { type: "json" };
import empty from "../../docs/api/examples/feed-empty.json" with { type: "json" };
import invalid from "../../docs/api/examples/invalid-parameter.json" with { type: "json" };
import missing from "../../docs/api/examples/toon-not-found.json" with { type: "json" };

let server;
before(async () => {
  const app = express();
  app.use("/api/toons", feedMock);
  server = app.listen(0, "127.0.0.1");
  await once(server, "listening");
});
after(() => new Promise((resolve) => server.close(resolve)));

async function get(path, status = 200) {
  const url = "http://127.0.0.1:" + server.address().port + "/api/toons" + path;
  const response = await fetch(url);
  assert.equal(response.status, status, path);
  assert.match(response.headers.get("content-type"), /^application\/json/);
  return response.json();
}

test("기본 목록과 상세의 제목·출처·대표 이미지가 일치한다", async () => {
  const result = await get("");
  assert.deepEqual(result, feed);
  assert.deepEqual(await get("?category=ALL"), result);
  for (const item of result.items) {
    const { cuts, ...card } = await get("/" + item.id);
    assert.deepEqual(card, item);
    assert.deepEqual(cuts.map((cut) => cut.cutOrder), [1, 2, 3, 4]);
    assert.equal(cuts[0].imageUrl, item.thumbnailUrl);
  }
});

test("국내외와 카테고리를 먼저 거르고 페이지를 계산한다", async () => {
  const [policy, globalVoices] = feed.items;
  for (const category of ["DOMESTIC", "POLICY"]) {
    assert.deepEqual((await get("?category=" + category)).items, [policy]);
  }
  assert.deepEqual(await get("?category=GLOBAL&size=1"), {
    items: [globalVoices], page: 0, size: 1, totalElements: 1, hasNext: false,
  });
  assert.deepEqual(await get("?size=1"), {
    items: [policy], page: 0, size: 1, totalElements: 2, hasNext: true,
  });
  assert.deepEqual(await get("?size=1&page=1"), {
    items: [globalVoices], page: 1, size: 1, totalElements: 2, hasNext: false,
  });
});

test("비어 있는 카테고리와 마지막 페이지 이후에도 200을 반환한다", async () => {
  assert.deepEqual(await get("?category=SOCIETY"), empty);
  assert.deepEqual(await get("?page=1"), { ...empty, page: 1, totalElements: 2 });
});

test("존재하지 않는 기사와 잘못된 입력을 구분한다", async () => {
  assert.deepEqual(await get("/999", 404), missing);
  assert.deepEqual(await get("?size=51", 400), invalid);
  for (const [path, field] of [
    ["?category=NOPE", "category"], ["?category=IT&category=GLOBAL", "category"],
    ["?page=-1", "page"], ["?page=2147483648", "page"], ["?page=1.5", "page"],
    ["?size=0", "size"], ["?size=", "size"], ["?size=1&size=1", "size"],
    ["/0", "toonId"], ["/abc", "toonId"], ["/9223372036854775808", "toonId"],
  ]) {
    const error = await get(path, 400);
    assert.equal(error.code, invalid.code);
    assert.equal(error.field, field);
    assert.ok(error.message);
  }
});
