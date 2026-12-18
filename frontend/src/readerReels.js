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

export async function loadReel(id, request = fetch, signal = AbortSignal.timeout(15000)) {
  if (!publicId(id)) throw new Error();
  const response = await request("/api/toons/" + id, { signal });
  if (!response.ok) throw new Error();
  const { id: detailId, title, summary, category, source, cuts } = await response.json();
  if (detailId !== id || !Array.isArray(cuts) || cuts.length !== 4 ||
      !/^https?:\/\//i.test(source.url)) throw new Error();
  return {
    id, title, subtitle: summary, category, categoryLabel: categories[category] ?? category,
    sourceName: source.publisher, sourceUrl: source.url, sourceLang: source.language,
    licenseType: source.license.code, publishedAt: source.publishedDate,
    fullArticleContext: source.title, aiSummaryTitle: "기사 요약", aiSummaryPoints: [summary],
    likesCount: null, commentsCount: 0, hashtags: [],
    cuts: cuts.map(cut => ({
      ...cut, sceneBanner: cut.altText, primaryDialogue: cut.captionText, speakerName: cut.speakerName ?? "",
    })),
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
