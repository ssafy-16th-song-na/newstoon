<script setup>
import {
  Bookmark,
  House,
  Clapperboard,
  Megaphone,
} from "lucide-vue-next";

defineProps({
  activeSection: { type: String, required: true },
  bookmarksCount: { type: Number, required: true },
});

const emit = defineEmits(["selectSection"]);

const MOBILE_TABS = [
  { id: "home", label: "홈", icon: House },
  { id: "reels", label: "4컷 릴스", icon: Clapperboard },
  { id: "bookmarks", label: "저장함", icon: Bookmark },
  { id: "notices", label: "공지", icon: Megaphone },
];
</script>

<template>
  <nav
    class="lg:hidden fixed bottom-0 left-0 right-0 z-40 h-[calc(56px+env(safe-area-inset-bottom))] pb-[env(safe-area-inset-bottom)] bg-[var(--paper)] border-t border-[var(--line)]"
    aria-label="모바일 하단 내비게이션"
  >
    <div class="grid grid-cols-4 h-full max-w-lg mx-auto">
      <button
        v-for="tab in MOBILE_TABS"
        :key="tab.id" :aria-current="activeSection === tab.id ? 'page' : undefined"
        type="button"
        :class="[
          'relative flex flex-col items-center justify-center gap-0.5 min-h-[44px] transition-colors',
          activeSection === tab.id
            ? 'text-[var(--blue)] font-bold'
            : 'text-[var(--secondary)] font-medium',
        ]"
        @click="emit('selectSection', tab.id)"
      >
        <span
          v-if="activeSection === tab.id"
          class="absolute top-0 left-4 right-4 h-[2px] bg-[var(--blue)]"
          aria-hidden="true"
        />
        <div class="relative">
          <component :is="tab.icon" :stroke-width="1.75" class="w-[19px] h-[19px]" />
          <span
            v-if="tab.id === 'bookmarks' && bookmarksCount > 0"
            class="absolute -top-1 -right-2.5 text-[9.5px] tabular-nums font-bold text-[var(--ink)]"
          >
            {{ bookmarksCount }}
          </span>
        </div>
        <span class="text-xs whitespace-nowrap">{{ tab.label }}</span>
      </button>
    </div>
  </nav>
</template>
