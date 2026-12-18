<script setup>
import { Bookmark, Heart, MessageSquare } from "lucide-vue-next";

defineProps({ toon: { type: Object, required: true } });
const emit = defineEmits(["like", "bookmark"]);
</script>

<template>
  <div class="flex items-center gap-4 pt-1 text-[11.5px] text-[#7A7870] dark:text-[#8E8C84]">
    <button
      type="button" class="font-mono-num inline-flex items-center gap-1 disabled:opacity-50"
      aria-label="좋아요" :aria-pressed="toon.liked" :disabled="toon.busy"
      @click="emit('like', toon.id)"
    >
      <Heart :stroke-width="1.75" class="w-3.5 h-3.5" :class="{ 'text-[#D9381E] fill-current': toon.liked }" />
      {{ toon.unavailable ? '다시 확인' : toon.likesCount?.toLocaleString() ?? '좋아요' }}
    </button>
    <span class="font-mono-num inline-flex items-center gap-1">
      <MessageSquare :stroke-width="1.75" class="w-3.5 h-3.5" />
      {{ toon.commentsCount }}
    </span>
    <button
      type="button" class="inline-flex items-center gap-1 font-medium hover:text-[#171717] dark:hover:text-[#EDEDEA] disabled:opacity-50"
      :aria-pressed="toon.bookmarked" :disabled="toon.busy"
      @click="emit('bookmark', toon.id)"
    >
      <Bookmark :stroke-width="1.75" class="w-3.5 h-3.5" :class="{ 'fill-current': toon.bookmarked }" />
      <span>{{ toon.unavailable ? '다시 확인' : toon.bookmarked ? '저장됨' : '저장' }}</span>
    </button>
  </div>
</template>
