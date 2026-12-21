<script setup>
import { ArrowUpRight } from "lucide-vue-next";
defineProps({ toon: { type: Object, required: true } });
</script>

<template>
  <section class="source">
    <h3>출처 및 참고문헌</h3>
    <p>[1] {{ toon.sourceAuthor ? toon.sourceAuthor + ' · ' : '' }}{{ toon.sourceName }} · {{ toon.publishedAt }}</p>
    <a :href="toon.sourceUrl" target="_blank" rel="noopener noreferrer">{{ toon.fullArticleContext || toon.title }}</a>
    <p>
      <a v-if="toon.licenseUrl" :href="toon.licenseUrl" target="_blank" rel="noopener noreferrer">{{ toon.licenseType }}</a>
      <span v-else>{{ toon.licenseType }}</span>
      {{ toon.adaptation }}
    </p>
    <a class="original" :href="toon.sourceUrl" target="_blank" rel="noopener noreferrer">원문 바로 보기 <ArrowUpRight :size="16" /></a>
  </section>
</template>

<style scoped>
.source { padding: 16px; border-radius: 16px; background: var(--soft); color: var(--secondary); font-size: 13px; line-height: 1.55; overflow-wrap: anywhere; }
h3 { font-weight: 750; color: var(--ink); font-size: 15px; }
p { margin-block: 5px; color: var(--muted); }
a:hover { text-decoration: underline; }
.original { color: var(--blue); font-size: 15px; font-weight: 700; display: inline-flex; align-items: center; gap: 3px; margin-top: 5px; }
</style>
