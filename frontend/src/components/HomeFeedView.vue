<script setup>
import { ArrowRight, ChevronDown, ChevronRight, Megaphone, Sparkles, X } from "lucide-vue-next";
import FeedReactions from "./FeedReactions.vue";
import ComicImageWithFallback from "./ComicImageWithFallback.vue";

defineProps({
  notices: { type: Array, default: () => [] },
  banner: Object,
  toons: { type: Array, required: true },
  categories: { type: Array, required: true },
  category: { type: String, required: true },
  query: String,
});
const order = defineModel("order", { type: String, default: "feed" });
const emit = defineEmits([
  "openNotice", "dismissBanner", "openToonInReels", "toggleLike", "toggleBookmark",
  "resetFilters", "selectCategory",
]);
</script>

<template>
  <div class="page-width edition">
    <h1 class="sr-only">오늘의 뉴스툰</h1>
    <div class="filters">
      <nav aria-label="기사 분야" class="no-scrollbar">
        <button v-for="item in categories" :key="item.key" :aria-pressed="category === item.key"
          @click="emit('selectCategory', item.key)">{{ item.label }}</button>
      </nav>
      <label>
        <select v-model="order" aria-label="기사 정렬">
          <option value="feed">주요 뉴스순</option>
          <option value="latest">최신순</option>
          <option value="oldest">과거순</option>
        </select>
        <ChevronDown :size="16" />
      </label>
    </div>
    <div v-if="banner" class="announcement">
      <Megaphone :size="17" />
      <button class="truncate" @click="emit('openNotice', banner.id)">{{ banner.title }}</button>
      <button class="ml-auto" aria-label="공지 배너 닫기" @click="emit('dismissBanner')"><X :size="17" /></button>
    </div>
    <button v-if="query" class="search-info" @click="emit('resetFilters')">
      <span class="truncate">‘{{ query }}’ 검색 결과 {{ toons.length }}건</span><X :size="16" />
    </button>
    <section v-if="!toons.length" class="empty" role="status">
      <h2>조건에 맞는 기사가 없어요</h2>
      <button class="action-blue" @click="emit('resetFilters')">전체 뉴스 보기</button>
    </section>
    <section v-else aria-label="뉴스 지면" class="paper-grid" :class="{ pair: toons.length === 2, single: toons.length === 1 }">
      <article v-for="(toon, i) in toons" :key="toon.id" :class="i === 0 || toons.length === 2 ? 'lead' : i < 3 ? 'feature' : 'digest'">
        <div class="byline">
          <span class="category">{{ toon.categoryLabel }}</span>
          <span class="truncate">{{ toon.sourceName }}</span>
          <time>{{ toon.publishedAt?.replaceAll('-', '.') }}</time>
          <FeedReactions class="ml-auto" :toon="toon" @like="emit('toggleLike', $event)" @bookmark="emit('toggleBookmark', $event)" />
        </div>
        <button class="photo" :aria-label="toon.title + ' 읽기'" @click="emit('openToonInReels', toon.id)">
          <ComicImageWithFallback :src="toon.thumbnailUrl || toon.cuts[0].imageUrl" :alt="toon.cuts[0].sceneBanner"
            :loading="i < 3 ? 'eager' : 'lazy'" img-class="size-full object-cover" />
        </button>
        <div class="headline">
          <h2><button @click="emit('openToonInReels', toon.id)">{{ toon.title }}</button></h2>
          <p v-if="i < 3">{{ toon.subtitle }}</p>
        </div>
        <div v-if="i === 0 || toons.length === 2" class="start">
          <button class="action-blue" @click="emit('openToonInReels', toon.id)">4컷으로 보기 <ArrowRight :size="18" /></button>
          <button class="ask" @click="emit('openToonInReels', toon.id, true)"><Sparkles :size="17" /> AI 질문</button>
        </div>
        <div v-else class="lines">
          <button v-for="cut in toon.cuts.slice(1, 3)" :key="cut.cutOrder"
            @click="emit('openToonInReels', toon.id, false, cut.cutOrder - 1)">
            <span class="truncate">{{ cut.primaryDialogue }}</span><ChevronRight :size="15" />
          </button>
        </div>
      </article>
    </section>
    <section v-if="notices.length" class="notice-list">
      <button class="font-bold" @click="emit('openNotice', null)">공지사항 <ChevronRight :size="16" /></button>
      <button v-for="notice in notices" :key="notice.id" @click="emit('openNotice', notice.id)">
        <span class="truncate">{{ notice.title }}</span><time>{{ notice.createdAt.slice(0, 10) }}</time>
      </button>
    </section>
  </div>
</template>

<style scoped>
.edition { padding: 24px 0 64px; }
.filters, nav, .filters label, .byline, .start, .ask, .lines button, .announcement, .notice-list button, .search-info {
  display: flex; align-items: center; gap: 9px;
}
.filters { justify-content: space-between; margin-bottom: 19px; }
nav { overflow-x: auto; padding: 3px; margin: -3px; }
nav button { flex: none; border-radius: 24px; padding: 10px 20px; background: var(--paper); color: var(--secondary); font-size: 15px; font-weight: 650; }
nav button:hover { color: var(--blue); }
nav button[aria-pressed=true] { color: var(--paper); background: var(--ink); }
.filters label { position: relative; color: var(--secondary); font-size: 14px; font-weight: 600; }
.filters select { appearance: none; padding: 8px 21px 8px 4px; width: 6.4em; }
.filters label svg { position: absolute; right: 0; pointer-events: none; }
.announcement, .search-info { margin-bottom: 15px; font-size: 14px; color: var(--blue); max-width: 100%; font-weight: 650; }
svg, time { flex: none; }
.paper-grid { display: grid; grid-template-columns: minmax(0, 43fr) minmax(0, 57fr); gap: 18px; }
article, .empty, .notice-list { min-width: 0; background: var(--paper); border-radius: 20px; box-shadow: var(--shadow); }
article { overflow: hidden; display: grid; padding: 14px 20px 9px; column-gap: 20px; grid-template-columns: 42% minmax(0,1fr); grid-template-rows: auto 1fr auto; grid-template-areas: "by by" "pic head" "lines lines"; }
.byline { grid-area: by; min-width: 0; margin-bottom: 10px; color: var(--secondary); font-weight: 650; font-size: 14px; }
.category { flex: none; font-size: 12px; font-weight: 750; background: var(--tint); color: var(--blue); border-radius: 8px; padding: 4px 8px; }
time { color: var(--muted); font-size: 13px; font-weight: 500; }
.photo { grid-area: pic; overflow: hidden; position: relative; background: var(--soft); border-radius: 13px; }
.photo :deep(img) { position: absolute; inset: 0; object-position: 50% 44%; }
.headline { grid-area: head; min-width: 0; align-self: center; }
h2 { font-size: clamp(19px, 1.8vw, 25px); line-height: 1.32; letter-spacing: -.04em; font-weight: 770; word-break: keep-all; overflow-wrap: anywhere; }
h2 button, .headline p { text-align: left; display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; overflow: hidden; }
h2 button:hover, .lines button:hover, .notice-list button:hover { color: var(--blue); }
.headline p { color: var(--secondary); font-size: 15px; line-height: 1.55; margin-top: 10px; word-break: keep-all; overflow-wrap: anywhere; }
.lines { grid-area: lines; margin-top: 12px; min-width: 0; }
.lines button { width: 100%; justify-content: space-between; color: var(--secondary); font-size: 14px; border-top: 1px solid var(--line); min-height: 37px; }
.lines svg { color: var(--muted); }
.lead { grid-row: span 2; display: flex; flex-direction: column; padding: 0 26px 24px; }
.lead .photo { order: -1; margin: 0 -26px 17px; min-height: clamp(240px, 23vw, 325px); flex: 1; border-radius: 0; }
.lead .headline { width: 100%; }
.lead .photo :deep(img) { object-position: 50% 50%; }
.lead h2 { font-size: clamp(27px, 2.45vw, 35px); }
.lead p { font-size: 16px; }
.start { margin-top: 22px; gap: 20px; font-size: 15px; }
.ask { color: var(--blue); font-weight: 650; gap: 6px; }
.feature .photo { min-height: clamp(130px, 12vw, 169px); }
.digest { grid-template-areas: "pic by" "pic head" "pic lines"; grid-template-columns: 25% minmax(0,1fr); padding-block: 15px; gap: 0 17px; }
.digest h2 { font-size: 19px; }
.digest .byline { margin-bottom: 5px; }
.digest .lines { margin-top: 8px; }
.digest .lines button { min-height: 32px; }
.pair { grid-template-columns: repeat(2,minmax(0,1fr)); }
.single { grid-template-columns: minmax(0, 680px); justify-content: center; }
.empty { text-align: center; padding: 80px 20px; }
.empty h2 { margin-bottom: 22px; }
.notice-list { padding: 18px 24px; margin-top: 18px; }
.notice-list button { width: 100%; justify-content: space-between; padding: 6px 0; color: var(--secondary); }
@media (max-width: 1023px) {
  .edition { padding: 16px 0 88px; }
  .paper-grid { gap: 14px; }
  .digest .byline time { display: none; }
  nav button { padding: 9px 15px; font-size: 14px; }
  .byline { font-size: 13px; gap: 6px; }
  .feature { padding-inline: 15px; column-gap: 13px; }
}
@media (max-width: 820px) {
  .paper-grid { grid-template-columns: minmax(0,1fr); }
  .lead { padding: 0 18px 19px; }
  .lead .photo { margin: 0 -18px 12px; min-height: clamp(194px, 53vw, 330px); }
  .lead h2 { font-size: 25px; }
  .lead p { font-size: 15px; }
  .start { margin-top: 16px; }
  .filters { margin-bottom: 14px; }
  .filters label { font-size: 12px; }
  .feature .photo { min-height: 108px; }
  .feature .headline p { font-size: 13px; margin-top: 6px; }
  .digest { grid-template-columns: 28% minmax(0,1fr); padding: 12px; column-gap: 12px; }
  .digest .byline { margin-bottom: 2px; }
  .digest h2 { font-size: 17px; }
  .digest .lines button { font-size: 13px; }
  .digest .category { display: none; }
  time { font-size: 11px; }
}
</style>
