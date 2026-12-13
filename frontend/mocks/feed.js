import { Router } from "express";
import schema from "../../docs/api/feed.schema.json" with { type: "json" };
import feed from "../../docs/api/examples/feed.json" with { type: "json" };
import policy from "../../docs/api/examples/policy-briefing.json" with { type: "json" };
import globalVoices from "../../docs/api/examples/global-voices.json" with { type: "json" };
import invalid from "../../docs/api/examples/invalid-parameter.json" with { type: "json" };
import missing from "../../docs/api/examples/toon-not-found.json" with { type: "json" };

const card = schema.$defs.card.properties;
const bounds = schema.$defs.page.properties;
const categories = new Set(["ALL", "DOMESTIC", ...card.category.enum]);
const idPattern = new RegExp(card.id.pattern);
const imagePattern = new RegExp(schema.$defs.image.pattern);
const details = new Map();

export function assertCutImages({ id, thumbnailUrl, cuts }) {
  const folder = thumbnailUrl.slice(0, thumbnailUrl.lastIndexOf("/") + 1);
  const expected = ["01.jpg", "02.jpg", "03.jpg", "04.jpg"];
  if (
    !imagePattern.test(thumbnailUrl) ||
    thumbnailUrl !== folder + expected[0] ||
    cuts.length !== expected.length ||
    expected.some((name, i) => cuts[i].imageUrl !== folder + name)
  ) {
    throw new Error(`뉴스툰 ${id}의 대표 이미지와 네 컷의 생성 폴더 또는 순서를 확인하세요.`);
  }
}

for (const toon of [policy, globalVoices]) {
  assertCutImages(toon);
  details.set(toon.id, toon);
}

function isPageNumber(value, { minimum, maximum }) {
  return typeof value === "string" && /^(0|[1-9]\d*)$/.test(value)
    && Number(value) >= minimum && Number(value) <= maximum;
}

function badRequest(res, field, message) {
  return res.status(400).json({ ...invalid, field, message });
}

function invalidToonId(res) {
  return badRequest(res, "toonId", "toonId는 양의 64비트 정수여야 합니다.");
}

export const feedMock = Router();

feedMock.get("/", (req, res) => {
  const { category = "ALL", page = "0", size = String(feed.size) } = req.query;
  if (!categories.has(category)) {
    return badRequest(res, "category", "지원하지 않는 카테고리입니다.");
  }
  if (!isPageNumber(page, bounds.page)) {
    return badRequest(res, "page", "page는 0부터 2147483647까지의 정수여야 합니다.");
  }
  if (!isPageNumber(size, bounds.size)) {
    return res.status(400).json(invalid);
  }

  const items = feed.items.filter((item) => {
    if (category === "ALL") return true;
    if (category === "DOMESTIC") return item.category !== "GLOBAL";
    return category === item.category;
  });
  const start = Number(page) * Number(size);
  const end = start + Number(size);
  res.json({
    items: items.slice(start, end),
    page: Number(page),
    size: Number(size),
    totalElements: items.length,
    hasNext: end < items.length,
  });
});

feedMock.get("/:toonId", (req, res) => {
  const { toonId } = req.params;
  if (!idPattern.test(toonId) || BigInt(toonId) > 9223372036854775807n) {
    return invalidToonId(res);
  }
  const toon = details.get(toonId);
  if (!toon) return res.status(404).json(missing);
  res.json(toon);
});

// Express는 경로 매개변수를 디코딩한 뒤에만 위의 조회 핸들러를 호출한다.
feedMock.use((error, req, res, next) => {
  if (error instanceof URIError && error.status === 400) {
    return invalidToonId(res);
  }
  next(error);
});
