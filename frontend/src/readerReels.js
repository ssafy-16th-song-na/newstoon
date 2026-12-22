import { publicId } from "./readerChat.js";

const categories = {
  ALL: "전체", DOMESTIC: "국내", POLICY: "정책", ECONOMY: "경제",
  IT: "IT·과학", SOCIETY: "사회", GLOBAL: "해외 외신",
};
export const CATEGORY_TABS = Object.entries(categories).map(([key, label]) => ({ key, label }));

export function toBookmarkCard({ id, title, thumbnailUrl, category, source }) {
  if (!publicId(id) || !title || !thumbnailUrl || !source?.publisher) throw new Error();
  return {
    id, title, thumbnailUrl, categoryLabel: categories[category] ?? category,
    sourceName: source.publisher, publishedAt: source.publishedDate,
  };
}

const beats = ["SETUP", "DEVELOPMENT", "TURN", "RESOLUTION"];

// Both readers use the story panels only. Keep the original detail response intact.
export function toReelCuts({ cuts, thumbnailUrl }) {
  const folder = /^\/images\/toons\/[a-zA-Z0-9_-]+\//.exec(thumbnailUrl)?.[0];
  if (!folder || thumbnailUrl !== folder + "01.jpg" || !Array.isArray(cuts) || cuts.length !== 4) {
    throw new Error("네 컷과 대표 이미지를 확인해 주세요.");
  }
  const ordered = [...cuts].sort((a, b) => a.cutOrder - b.cutOrder);
  return ordered.map((cut, i) => {
    if (cut.cutOrder !== i + 1 || cut.beat !== beats[i] ||
        cut.imageUrl !== folder + "0" + (i + 1) + ".jpg" ||
        ![cut.altText, cut.captionText].every(t => typeof t === "string" && t.trim())) {
      throw new Error("컷 순서와 이미지, 대사를 확인해 주세요.");
    }
    return {
      ...cut, sceneBanner: cut.altText, primaryDialogue: cut.captionText,
      speakerName: cut.speakerName ?? "",
    };
  });
}

export async function loadReel(id, request = fetch, signal = AbortSignal.timeout(15000)) {
  if (!publicId(id)) throw new Error();
  const response = await request("/api/toons/" + id, { signal });
  if (!response.ok) throw new Error();
  const detail = await response.json();
  const { title, summary, category, source } = detail;
  if (detail.id !== id || !/^https?:\/\//i.test(source?.url)) throw new Error();
  return {
    id, title, thumbnailUrl: detail.thumbnailUrl, subtitle: summary, category, categoryLabel: categories[category] ?? category,
    sourceName: source.publisher, sourceUrl: source.url,
    licenseType: source.license.code, publishedAt: source.publishedDate,
    sourceAuthor: source.author, adaptation: source.adaptation,
    licenseUrl: /^https?:\/\//i.test(source.license.url) ? source.license.url : null,
    fullArticleContext: source.title, aiSummaryPoints: [summary],
    likesCount: null, hashtags: [],
    cuts: toReelCuts(detail),
  };
}

export function feedRoute(path) {
  const [, section, category] = /^\/(home|reels)(?:\/(DOMESTIC|POLICY|ECONOMY|IT|SOCIETY|GLOBAL))?\/?$/.exec(path) ?? [];
  return { section: section ?? "home", category: category ?? "ALL" };
}

export function matchesCategory(toon, filter) {
  if (filter === "DOMESTIC") return toon.category !== "GLOBAL";
  return filter === "ALL" || filter === toon.category;
}

// Bound concurrent detail requests, keep the server's order and ignore duplicate page boundaries.
export async function loadReels(request = fetch) {
  const ids = new Set();
  const reels = [];
  for (let page = 0; ; page++) {
    const response = await request("/api/toons?size=50&page=" + page, { signal: AbortSignal.timeout(15000) });
    if (!response.ok) throw new Error();
    if (response.headers.get("X-NewsToon-Mock")) return [];
    const { items, hasNext } = await response.json();
    const fresh = items.filter(({ id }) => publicId(id) && !ids.has(id) && ids.add(id));
    if (!fresh.length && (hasNext || items.length)) throw new Error();
    for (let i = 0; i < fresh.length; i += 5) {
      const results = await Promise.allSettled(fresh.slice(i, i + 5).map(({ id }) => loadReel(id, request)));
      for (const result of results) if (result.status === "fulfilled") reels.push(result.value);
    }
    if (!hasNext) break;
  }
  if (ids.size && !reels.length) throw new Error();
  return reels;
}
