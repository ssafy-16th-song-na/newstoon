<script setup>
defineProps({ state: { type: Object, required: true } });
const emit = defineEmits(["page"]);
</script>

<template>
  <nav v-if="state.total > state.size" aria-label="공지 페이지" class="flex items-center justify-center gap-5 text-sm text-[var(--secondary)]">
    <button type="button" class="reader-chip" :disabled="!state.page" @click="emit('page', state.page - 1)">이전</button>
    <span>{{ state.page + 1 }} / {{ Math.ceil(state.total / state.size) }}</span>
    <button type="button" class="reader-chip" :disabled="!state.hasNext" @click="emit('page', state.page + 1)">다음</button>
  </nav>
</template>
