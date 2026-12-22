<script setup>
import { Bookmark, BookmarkCheck } from "lucide-vue-next";
import ReaderState from "./ReaderState.vue";

defineProps({
  bookmarkedToons: { type: Array, required: true },
  status: { type: String, required: true },
  pending: { type: Object, required: true },
  demo: Boolean,
});

const emit = defineEmits(["openToonInReels", "removeBookmark", "exploreReels", "login", "retry"]);
</script>

<template>
  <div class="reader-page">
    <header class="reader-heading">
      <div>
        <h1>저장함 <span v-if="status === 'ready'" class="reader-count">{{ bookmarkedToons.length }}편</span></h1>
        <p>나중에 읽고 싶은 뉴스툰을 모아두는 곳이에요.</p>
      </div>
    </header>
    <ReaderState v-if="status === 'idle' && demo" :icon="Bookmark" title="일반 실행에서 저장함을 이용할 수 있어요" />
    <ReaderState v-else-if="status === 'idle'" :icon="Bookmark" title="저장한 기사를 다시 읽어보세요"
      description="로그인하면 저장한 뉴스툰을 한곳에서 볼 수 있어요."
      action="로그인 · 회원가입" @action="emit('login')" />
    <ReaderState v-else-if="status === 'loading'" busy title="저장한 기사를 불러오고 있어요" />
    <ReaderState v-else-if="status === 'error'" error title="저장함을 불러오지 못했어요"
      action="다시 시도" @action="emit('retry')" />
    <ReaderState v-else-if="!bookmarkedToons.length" :icon="Bookmark" title="아직 저장한 기사가 없어요"
      description="홈이나 릴스에서 책갈피를 누르면 여기에 모여요."
      action="릴스 둘러보기" @action="emit('exploreReels')" />
    <div v-else class="reader-sheet reader-list">
      <article v-for="toon in bookmarkedToons" :key="toon.id">
        <button class="story" @click="emit('openToonInReels', toon.id)">
          <img :src="toon.thumbnailUrl" alt="" loading="lazy" referrerpolicy="no-referrer" />
          <span>
            <span class="meta"><b>{{ toon.categoryLabel }}</b> · {{ toon.sourceName }}</span>
            <strong class="line-clamp-2">{{ toon.title }}</strong>
            <span class="meta">{{ toon.publishedAt }}</span>
          </span>
        </button>
        <button class="round-action" title="저장 해제" :aria-label="toon.title + ' 저장 해제'"
          :disabled="pending[toon.id]" @click="emit('removeBookmark', toon.id)">
          <BookmarkCheck />
        </button>
      </article>
    </div>
  </div>
</template>

<style scoped>
article, .story { display: flex; align-items: center; gap: 16px; }
article { padding: 18px 22px; }
.story { flex: 1; text-align: left; min-width: 0; overflow-wrap: anywhere; }
.story img { width: clamp(80px, 21vw, 124px); aspect-ratio: 4 / 3; flex: none; object-fit: cover; border-radius: 14px; background: var(--soft); }
.meta { font-size: 13px; color: var(--muted); }
strong { font-size: 18px; margin-block: 4px; line-height: 1.4; }
b, .round-action, .story:hover strong { color: var(--blue); }
@media (max-width: 580px) {
  article { padding: 15px 9px 15px 15px; gap: 4px; }
  .story { gap: 12px; }
  strong { font-size: 16px; }
  .meta { font-size: 12px; }
}
</style>
