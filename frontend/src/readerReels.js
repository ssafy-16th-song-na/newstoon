import { publicId } from "./readerChat.js";

const categories = {
  POLICY: "정책", GLOBAL: "해외 외신", IT: "IT·과학", ECONOMY: "경제", SOCIETY: "사회",
};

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
    id, title, subtitle: summary, category, categoryLabel: categories[category] ?? category,
    sourceName: source.publisher, sourceUrl: source.url, sourceLang: source.language,
    licenseType: source.license.code, publishedAt: source.publishedDate,
    sourceAuthor: source.author, adaptation: source.adaptation,
    licenseUrl: /^https?:\/\//i.test(source.license.url) ? source.license.url : null,
    fullArticleContext: source.title, aiSummaryTitle: "기사 요약", aiSummaryPoints: [summary],
    likesCount: null, commentsCount: 0, hashtags: [],
    cuts: toReelCuts(detail),
  };
}

// Keep the initial shelf bounded, like the five local examples. A card alone has no cuts.
export async function loadReels(request = fetch) {
  const signal = AbortSignal.timeout(15000);
  const page = await request("/api/toons?size=5", { signal });
  if (!page.ok) throw new Error();
  if (page.headers.get("X-NewsToon-Mock")) return [];
  const { items } = await page.json();
  const results = await Promise.allSettled(items.slice(0, 5).map(({ id }) => loadReel(id, request, signal)));
  const reels = results.filter(r => r.status === "fulfilled").map(r => r.value);
  if (items.length && !reels.length) throw new Error();
  return reels;
}
