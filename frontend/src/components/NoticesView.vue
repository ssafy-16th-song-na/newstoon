<script setup>
import { computed, onMounted, onUnmounted, watch } from "vue";
import { ArrowLeft, Megaphone, Pin, Search, SearchX, X } from "lucide-vue-next";
import { NOTICE_CATEGORIES } from "../data/adminData.js";
import { createNoticeReader, useNoticeFilters } from "../notices.js";
import ReaderState from "./ReaderState.vue";
import NoticePager from "./NoticePager.vue";

const props = defineProps({
  initialNoticeId: { type: String, default: null },
  change: { type: Object, default: null },
});
const emit = defineEmits(["refreshHome", "clearInitialNotice"]);
const { list, reader, open, close, invalidate, recheck, dispose } = createNoticeReader(() => emit("refreshHome"));
const { state, load } = list;
const selectedNotice = computed(() => reader.detail);

const filtered = computed(() => Boolean(state.q.trim()) || state.category !== "ALL");
function resetFilters() {
  state.category = "ALL";
  state.q = "";
}

useNoticeFilters(list);
watch(() => props.change, change => invalidate(change.id));
onMounted(() => {
  if (props.initialNoticeId) {
    open(props.initialNoticeId);
    emit("clearInitialNotice");
  } else load();
  window.addEventListener("focus", recheck);
});
onUnmounted(() => {
  window.removeEventListener("focus", recheck);
  dispose();
});
</script>

<template>
  <div class="reader-page">
    <header class="reader-heading">
      <div>
        <h1>공지사항
          <span v-if="!selectedNotice && !reader.opening && !state.loading && !state.error" class="reader-count">
            {{ state.total }}건
          </span>
        </h1>
        <p>뉴스툰 업데이트와 발행 일정, 운영 정책을 알려드려요.</p>
      </div>
    </header>

    <p v-if="reader.error" role="status" class="text-[var(--danger)]">{{ reader.error }}</p>
    <ReaderState v-if="reader.opening" busy title="공지를 불러오고 있어요" />
    <article v-else-if="selectedNotice" class="reader-sheet">
      <div class="detail-top">
        <button @click="close()"><ArrowLeft :size="18" /> 공지 목록으로 돌아가기</button>
        <span>조회 {{ selectedNotice.views.toLocaleString() }}</span>
      </div>
      <header>
        <div class="meta">
          <b v-if="selectedNotice.isPinned"><Pin :size="14" /> 고정 공지</b>
          <b>{{ selectedNotice.categoryLabel }}</b>
          <span>{{ selectedNotice.author }}</span>
          <span>{{ selectedNotice.createdAt.slice(0, 10) }}</span>
        </div>
        <h2>{{ selectedNotice.title }}</h2>
      </header>
      <p>{{ selectedNotice.content }}</p>
    </article>

    <template v-else>
      <div class="tools">
        <nav aria-label="공지 분류">
          <button v-for="cat in NOTICE_CATEGORIES" :key="cat.key" :aria-pressed="state.category === cat.key"
            @click="state.category = cat.key">{{ cat.label }}</button>
        </nav>
        <div class="search">
          <Search :size="18" />
          <input v-model="state.q" aria-label="공지 검색" placeholder="제목, 본문, 작성 부서 검색" />
          <button v-if="state.q" class="round-action" aria-label="검색어 지우기" @click="state.q = ''"><X /></button>
        </div>
      </div>
      <ReaderState v-if="state.loading" busy title="공지 목록을 불러오고 있어요" />
      <ReaderState v-else-if="state.error" error :title="state.error" action="다시 시도" @action="load(state.page)" />
      <ReaderState v-else-if="!state.items.length && filtered" :icon="SearchX" title="조건에 맞는 공지가 없어요"
        description="검색어나 분류를 바꿔 보세요." action="전체 공지 보기" @action="resetFilters" />
      <ReaderState v-else-if="!state.items.length" :icon="Megaphone" title="아직 등록된 공지가 없어요"
        description="새 소식이 올라오면 이곳에서 확인할 수 있어요." />
      <div v-else class="reader-sheet reader-list">
        <button v-for="notice in state.items" :key="notice.id" @click="open(notice.id)">
          <span class="meta">
            <b v-if="notice.isPinned"><Pin :size="14" /> 고정</b>
            <b>{{ notice.categoryLabel }}</b>
            <span>{{ notice.author }}</span>
            <span>{{ notice.createdAt.slice(0, 10) }}</span>
            <span>조회 {{ notice.views.toLocaleString() }}</span>
          </span>
          <strong class="line-clamp-2">{{ notice.title }}</strong>
        </button>
      </div>
      <NoticePager :state="state" @page="load" />
    </template>
  </div>
</template>

<style scoped>
.tools, nav, .search, .detail-top, .detail-top button, .meta, .meta b { display: flex; align-items: center; }
.tools, .detail-top { justify-content: space-between; gap: 14px; }
nav { gap: 4px; }
nav button { font-size: 15px; font-weight: 650; padding: 10px 15px; border-radius: 24px; color: var(--secondary); }
nav button:hover { color: var(--blue); }
nav button[aria-pressed=true] { background: var(--ink); color: var(--paper); }
.search { background: var(--paper); padding-left: 15px; height: 44px; border-radius: 15px; color: var(--muted); width: 295px; }
.search:focus-within { box-shadow: 0 0 0 2px var(--blue); }
input { flex: 1; min-width: 0; font-size: 15px; margin-left: 10px; outline: none; color: var(--ink); }
input::placeholder { color: var(--muted); }
.meta { gap: 5px 12px; flex-wrap: wrap; color: var(--muted); font-size: 13px; }
.meta b { color: var(--blue); gap: 4px; }
strong { margin-top: 7px; font-size: 17px; }
article { padding: 0 clamp(18px, 4vw, 34px) 34px; overflow-wrap: anywhere; }
.detail-top { padding-block: 18px; font-size: 14px; color: var(--secondary); border-bottom: 1px solid var(--line); }
.detail-top button { gap: 6px; color: var(--blue); font-weight: 650; }
article header { margin-block: 26px 18px; }
article h2 { margin-top: 8px; font-size: 22px; font-weight: 750; }
article p { color: var(--secondary); white-space: pre-wrap; line-height: 1.8; }
@media (max-width: 740px) {
  .tools { flex-direction: column; gap: 12px; }
  nav { width: 100%; justify-content: space-between; }
  nav button { padding-inline: clamp(5px, 2.5vw, 15px); font-size: 14px; }
  .search { width: 100%; }
  input { font-size: 16px; }
}
</style>
