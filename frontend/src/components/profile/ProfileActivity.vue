<script setup>
import { computed } from "vue";
import { Bookmark, Heart, MessageSquare } from "lucide-vue-next";

const props = defineProps({
  bookmarkStatus: { type: String, required: true },
  bookmarkedToons: { type: Array, required: true },
  likedToons: { type: Array, required: true },
  myComments: { type: Array, required: true },
});
const emit = defineEmits(["retryBookmarks", "openToonInReels"]);

const lists = computed(() => [
  {
    title: "저장한 4컷 기사", icon: Bookmark, items: props.bookmarkedToons,
    status: props.bookmarkStatus, empty: "아직 저장한 기사가 없습니다.",
  },
  {
    title: "현재 피드에서 좋아요한 기사", icon: Heart, items: props.likedToons,
    status: "ready", empty: "현재 피드에서 좋아요를 누른 기사가 여기에 모입니다.",
  },
]);
</script>

<template>
  <section class="space-y-5">
    <div v-for="list in lists" :key="list.title" class="reader-sheet overflow-hidden">
      <div class="px-5 py-3.5 border-b border-[var(--line)] flex items-center justify-between">
        <h2 class="text-sm font-bold text-[var(--ink)] flex items-center gap-1.5">
          <component :is="list.icon" :stroke-width="1.75" class="w-4 h-4 text-[var(--blue)]" />
          <span>{{ list.title }}</span>
        </h2>
        <span v-if="list.status === 'ready'" class="tabular-nums text-sm text-[var(--secondary)]">
          {{ list.items.length }}편
        </span>
      </div>
      <p v-if="list.status === 'loading'" role="status" class="p-6 text-center text-sm">저장함을 불러오는 중입니다.</p>
      <div v-else-if="list.status === 'error'" role="alert" class="p-6 text-center text-sm">
        저장함을 불러오지 못했습니다.
        <button type="button" class="underline" @click="emit('retryBookmarks')">다시 시도</button>
      </div>
      <div
        v-else-if="list.items.length === 0"
        class="p-6 text-center text-sm text-[var(--secondary)]"
      >
        {{ list.empty }}
      </div>
      <div v-else class="divide-y divide-[var(--line)]">
        <button
          v-for="toon in list.items"
          :key="toon.id"
          type="button"
          class="w-full text-left px-5 py-3.5 hover:bg-[var(--soft)] transition-colors flex items-center justify-between gap-3"
          @click="emit('openToonInReels', toon.id)"
        >
          <div class="min-w-0">
            <p class="text-[11px] text-[var(--secondary)]">
              {{ toon.categoryLabel }} · {{ toon.sourceName }}
            </p>
            <p class="text-sm font-bold text-[var(--ink)] truncate mt-0.5">
              {{ toon.title }}
            </p>
          </div>
          <span class="text-sm font-semibold text-[var(--blue)] shrink-0">보기</span>
        </button>
      </div>
    </div>

    <div class="reader-sheet overflow-hidden">
      <div class="px-5 py-3.5 border-b border-[var(--line)] flex items-center justify-between">
        <h2 class="text-sm font-bold text-[var(--ink)] flex items-center gap-1.5">
          <MessageSquare :stroke-width="1.75" class="w-4 h-4 text-[var(--blue)]" />
          <span>작성한 댓글</span>
        </h2>
        <span class="tabular-nums text-sm text-[var(--secondary)]">
          {{ myComments.length }}건
        </span>
      </div>
      <div
        v-if="myComments.length === 0"
        class="p-6 text-center text-sm text-[var(--secondary)]"
      >
        작성한 댓글이 없습니다.
      </div>
      <div v-else class="divide-y divide-[var(--line)]">
        <button
          v-for="item in myComments"
          :key="item.id"
          type="button"
          class="w-full text-left px-5 py-3.5 hover:bg-[var(--soft)] transition-colors space-y-1"
          @click="emit('openToonInReels', item.toonId)"
        >
          <div class="flex items-center justify-between gap-2 text-[11px] text-[var(--secondary)]">
            <span class="font-semibold truncate">{{ item.toonTitle }}</span>
            <span class="shrink-0">{{ item.createdAt }}</span>
          </div>
          <p class="text-[13px] text-[var(--ink)]">
            {{ item.content }}
          </p>
        </button>
      </div>
    </div>
  </section>
</template>
