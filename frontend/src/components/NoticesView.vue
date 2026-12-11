<script setup>
import { computed, ref, watch } from "vue";
import { ArrowLeft, Megaphone, Pin, Search, X } from "lucide-vue-next";
import { NOTICE_CATEGORIES } from "../data/adminData.js";

const props = defineProps({
  notices: { type: Array, required: true },
  initialNoticeId: { type: String, default: null },
});

const emit = defineEmits(["viewNotice", "clearInitialNotice"]);

const selectedCategory = ref("ALL");
const searchQuery = ref("");
const selectedNoticeId = ref(props.initialNoticeId);

watch(
  () => props.initialNoticeId,
  (id) => {
    if (id) {
      selectedNoticeId.value = id;
      emit("viewNotice", id);
    }
  },
  { immediate: true }
);

const publishedNotices = computed(() =>
  props.notices
    .filter((n) => n.status === "PUBLISHED")
    .sort((a, b) => {
      if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
      return b.createdAt.localeCompare(a.createdAt);
    })
);

const filteredNotices = computed(() => {
  const q = searchQuery.value.trim().toLowerCase();
  return publishedNotices.value.filter((n) => {
    if (selectedCategory.value !== "ALL" && n.category !== selectedCategory.value) {
      return false;
    }
    if (!q) return true;
    return (
      n.title.toLowerCase().includes(q) ||
      n.content.toLowerCase().includes(q) ||
      n.author.toLowerCase().includes(q)
    );
  });
});

const selectedNotice = computed(() =>
  publishedNotices.value.find((n) => n.id === selectedNoticeId.value) || null
);

function openNotice(notice) {
  selectedNoticeId.value = notice.id;
  emit("viewNotice", notice.id);
}

function closeNotice() {
  selectedNoticeId.value = null;
  emit("clearInitialNotice");
}
</script>

<template>
  <div class="max-w-4xl mx-auto px-4 sm:px-6 py-6 pb-24 lg:pb-12 space-y-6">
    <!-- Masthead -->
    <div class="flex flex-wrap items-end justify-between gap-3 pb-3 border-b-2 border-[#171717] dark:border-[#EDEDEA]">
      <div>
        <h1
          class="font-editorial text-xl sm:text-2xl font-extrabold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-2"
        >
          <Megaphone :stroke-width="1.75" class="w-5 h-5 text-[#D9381E]" />
          <span>공지사항</span>
        </h1>
        <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84] mt-1">
          뉴스툰 서비스 업데이트, 정기 발행 일정 및 운영 정책 안내입니다.
        </p>
      </div>
      <span class="font-mono-num text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
        총 {{ publishedNotices.length }}건
      </span>
    </div>

    <!-- Notice Detail View -->
    <article
      v-if="selectedNotice"
      class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
    >
      <div class="px-5 py-3.5 border-b border-[#E8E5DC] dark:border-[#2A2926] flex items-center justify-between">
        <button
          type="button"
          class="inline-flex items-center gap-1.5 text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA] transition-colors"
          @click="closeNotice"
        >
          <ArrowLeft :stroke-width="1.75" class="w-4 h-4" />
          <span>공지 목록으로 돌아가기</span>
        </button>
        <span class="font-mono-num text-[11.5px] text-[#7A7870] dark:text-[#8E8C84]">
          조회 {{ selectedNotice.views.toLocaleString() }}
        </span>
      </div>

      <div class="p-6 space-y-5">
        <header class="space-y-2 pb-4 border-b border-[#E8E5DC] dark:border-[#2A2926]">
          <div class="flex items-center gap-2 text-xs text-[#6E6C64] dark:text-[#8E8C84]">
            <span
              v-if="selectedNotice.isPinned"
              class="inline-flex items-center gap-1 font-bold text-[#D9381E]"
            >
              <Pin :stroke-width="1.75" class="w-3.5 h-3.5" />
              <span>고정 공지</span>
            </span>
            <span v-if="selectedNotice.isPinned" aria-hidden="true">·</span>
            <span class="font-bold text-[#171717] dark:text-[#EDEDEA]">
              {{ selectedNotice.categoryLabel }}
            </span>
            <span aria-hidden="true">·</span>
            <span>{{ selectedNotice.author }}</span>
            <span aria-hidden="true">·</span>
            <span class="font-mono-num">{{ selectedNotice.createdAt }}</span>
          </div>
          <h2
            class="font-editorial text-xl font-extrabold text-[#171717] dark:text-[#EDEDEA] leading-snug text-balance"
          >
            {{ selectedNotice.title }}
          </h2>
        </header>

        <div
          class="text-[14px] text-[#2E2D2A] dark:text-[#D7D5CE] leading-[1.8] whitespace-pre-line min-h-[140px]"
        >
          {{ selectedNotice.content }}
        </div>
      </div>
    </article>

    <!-- Notice List View -->
    <template v-else>
      <!-- Filter & Search Bar -->
      <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div
          class="flex items-center gap-1 p-1 rounded-md bg-[#EFECE4] dark:bg-[#23221F] border border-[#E2DFD6] dark:border-[#2E2D29] overflow-x-auto no-scrollbar"
        >
          <button
            v-for="cat in NOTICE_CATEGORIES"
            :key="cat.key"
            type="button"
            :class="[
              'px-3 py-1.5 rounded text-xs font-semibold transition-colors whitespace-nowrap shrink-0',
              selectedCategory === cat.key
                ? 'bg-[#FFFFFF] dark:bg-[#171614] text-[#171717] dark:text-[#EDEDEA] shadow-xs'
                : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="selectedCategory = cat.key"
          >
            {{ cat.label }}
          </button>
        </div>

        <div class="relative flex items-center sm:w-64">
          <Search
            :stroke-width="1.75"
            class="w-3.5 h-3.5 text-[#8E8C84] absolute left-3 pointer-events-none"
          />
          <input
            v-model="searchQuery"
            type="text"
            placeholder="공지 제목, 내용 검색"
            class="w-full pl-8 pr-7 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none"
          />
          <button
            v-if="searchQuery"
            type="button"
            class="absolute right-2 text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
            aria-label="검색어 지우기"
            @click="searchQuery = ''"
          >
            <X :stroke-width="1.75" class="w-3.5 h-3.5" />
          </button>
        </div>
      </div>

      <!-- Empty State -->
      <div
        v-if="filteredNotices.length === 0"
        class="rounded-lg border border-dashed border-[#D5D2C8] dark:border-[#363530] bg-[#FFFFFF] dark:bg-[#1C1B19] p-12 text-center space-y-2.5"
      >
        <p class="font-editorial text-base font-bold text-[#171717] dark:text-[#EDEDEA]">
          조건에 맞는 공지사항이 없습니다
        </p>
        <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">
          검색어를 지우거나 전체 분류를 선택해 보세요.
        </p>
        <button
          type="button"
          class="px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold"
          @click="
            selectedCategory = 'ALL';
            searchQuery = '';
          "
        >
          전체 공지 보기
        </button>
      </div>

      <!-- Clean Hairline-Divided Editorial Notice List -->
      <div
        v-else
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] divide-y divide-[#E8E5DC] dark:divide-[#2A2926]"
      >
        <button
          v-for="notice in filteredNotices"
          :key="notice.id"
          type="button"
          class="w-full text-left px-5 py-4 hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 group"
          @click="openNotice(notice)"
        >
          <div class="min-w-0 space-y-1">
            <div class="flex items-center gap-2 text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
              <span
                v-if="notice.isPinned"
                class="inline-flex items-center gap-0.5 font-bold text-[#D9381E]"
              >
                <Pin :stroke-width="1.75" class="w-3 h-3" />
                <span>고정</span>
              </span>
              <span v-if="notice.isPinned" aria-hidden="true">·</span>
              <span class="font-semibold text-[#171717] dark:text-[#EDEDEA]">
                {{ notice.categoryLabel }}
              </span>
              <span aria-hidden="true">·</span>
              <span>{{ notice.author }}</span>
            </div>
            <h2
              class="font-editorial text-[15.5px] font-bold text-[#171717] dark:text-[#EDEDEA] group-hover:text-[#D9381E] transition-colors truncate"
            >
              {{ notice.title }}
            </h2>
          </div>

          <div
            class="flex items-center gap-3 text-[11.5px] font-mono-num text-[#7A7870] dark:text-[#8E8C84] shrink-0"
          >
            <span>조회 {{ notice.views.toLocaleString() }}</span>
            <span aria-hidden="true">·</span>
            <span>{{ notice.createdAt }}</span>
          </div>
        </button>
      </div>
    </template>
  </div>
</template>
