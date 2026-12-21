<script setup>
import { Bookmark, Heart } from "lucide-vue-next";
defineProps({ toon: { type: Object, required: true } });
const emit = defineEmits(["like", "bookmark"]);
</script>

<template>
  <div class="flex items-center gap-1">
    <button class="round-action like" aria-label="좋아요" :title="toon.unavailable ? '다시 확인' : '좋아요'"
      :aria-pressed="toon.liked" :disabled="toon.busy" @click="emit('like', toon.id)">
      <Heart :fill="toon.liked ? 'currentColor' : 'none'" />
      <span v-if="toon.likesCount != null">{{ toon.likesCount.toLocaleString() }}</span>
    </button>
    <button class="round-action" aria-label="저장" :title="toon.unavailable ? '다시 확인' : toon.bookmarked ? '저장 취소' : '저장'"
      :aria-pressed="toon.bookmarked" :disabled="toon.busy" @click="emit('bookmark', toon.id)">
      <Bookmark :fill="toon.bookmarked ? 'currentColor' : 'none'" />
    </button>
  </div>
</template>

<style scoped>
.round-action { height: 36px; width: 36px; }
.round-action svg { width: 19px; height: 19px; }
.like { display: flex; justify-content: center; min-width: 36px; width: auto; padding: 0 6px; gap: 4px; border-radius: 20px; font-size: 13px; }
.like[aria-pressed=true] { color: #ed4864; background: #ed486412; }
</style>
