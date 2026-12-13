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
const details = new Map([policy, globalVoices].map((toon) => [toon.id, toon]));

function isPageNumber(value, { minimum, maximum }) {
  return typeof value === "string" && /^(0|[1-9]\d*)$/.test(value)
    && Number(value) >= minimum && Number(value) <= maximum;
}

function badRequest(res, field, message) {
  return res.status(400).json({ ...invalid, field, message });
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
    return badRequest(res, "toonId", "toonId는 양의 64비트 정수여야 합니다.");
  }
  const toon = details.get(toonId);
  if (!toon) return res.status(404).json(missing);
  res.json(toon);
});
