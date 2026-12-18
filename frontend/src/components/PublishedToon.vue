<script setup>
import { computed, onMounted, ref } from "vue";

import { useReaderChat } from "../readerChat.js";
import ArticleChat from "./ArticleChat.vue";

const props = defineProps({ id: { type: String, required: true } });
const toon = ref(null);
const chat = useReaderChat(() => toon.value?.id);
const error = ref("");
const index = ref(0);
const cut = computed(() => toon.value?.cuts[index.value - 1]);
const external = link => /^https?:\/\//i.test(link) ? link : undefined;

onMounted(async () => {
  try {
    const response = await fetch("/api/toons/" + props.id, { signal: AbortSignal.timeout(15000) });
    const data = await response.json();
    if (!response.ok || data.id !== props.id || data.cuts?.length !== 4 || !data.source) {
      throw new Error();
    }
    toon.value = data;
    if (response.headers.get("X-NewsToon-Mock")) toon.value.mock = true;
  } catch {
    error.value = "공개본을 불러올 수 없습니다. 게시 상태와 서버 연결을 확인해 주세요.";
  }
});
</script>

<template>
  <main class="mx-auto max-w-lg p-6 space-y-4">
    <nav class="flex justify-between text-sm">
      <a class="underline" href="/">뉴스툰 홈</a>
      <a class="underline" href="/admin/batch">배치 현황</a>
    </nav>
    <p v-if="!toon" role="status">{{ error || '공개본을 불러오고 있습니다.' }}</p>
    <template v-else>
      <h1 class="font-editorial font-bold text-xl">{{ toon.title }}</h1>
      <article :key="index" class="space-y-4" aria-live="polite">
        <img v-if="index < 5" class="w-full max-h-[60vh] object-contain rounded-md"
          :src="cut?.imageUrl ?? toon.thumbnailUrl" :alt="cut?.altText ?? toon.title" />
        <template v-if="cut">
          <p class="font-bold">{{ cut.speakerName }} {{ cut.captionText }}</p>
          <p v-if="cut.note" class="text-sm">{{ cut.note }}</p>
        </template>
        <template v-else>
          <p v-if="index === 5">{{ toon.summary }}</p>
          <p class="text-sm leading-relaxed">[1] {{ toon.source.author }} {{ toon.source.publisher }} ({{ toon.source.publishedDate }}).
            <a class="underline" :href="external(toon.source.url)" target="_blank" rel="noopener noreferrer">{{ toon.source.title }}</a>
            · <a class="underline" :href="external(toon.source.license.url)" target="_blank" rel="noopener noreferrer">{{ toon.source.license.code }}</a>
            · {{ toon.source.adaptation }}
          </p>
        </template>
      </article>
      <div class="flex items-center justify-between text-sm font-semibold">
        <button class="border rounded-md px-4 py-2 disabled:opacity-40" :disabled="index === 0" @click="index--">이전</button>
        {{ index === 0 ? "표지" : index === 5 ? "마무리와 출처" : index + " / 4" }}
        <button class="border rounded-md px-4 py-2 disabled:opacity-40" :disabled="index === 5" @click="index++">다음</button>
      </div>
      <ArticleChat v-if="!toon.mock" :chat="chat" :source-url="toon.source.url" />
    </template>
  </main>
</template>
