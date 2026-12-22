<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from "vue";
import { adjacentCut, motionReduced, readerKey } from "../reelNavigation.js";
import { toReelCuts } from "../readerReels.js";
import { useViewExposure } from "../viewExposure.js";
import CutOverview from "./CutOverview.vue";

import { useReaderChat } from "../readerChat.js";
import ArticleChat from "./ArticleChat.vue";

const props = defineProps({
  id: { type: String, required: true },
  events: { type: Object, default: null },
});
const toon = ref(null);
const chat = useReaderChat(() => toon.value?.id);
const error = ref("");
const index = ref(0);
const cut = computed(() => toon.value?.cuts[index.value - 1]);
const external = link => /^https?:\/\//i.test(link) ? link : undefined;

const overview = ref(false);
const article = ref(null);
const foreground = useViewExposure(article, () => ({
  events: toon.value?.mock ? null : props.events, id: toon.value?.id,
  cuts: overview.value ? toon.value.cuts : cut.value ? [cut.value] : [],
  ending: !overview.value && index.value === 5,
}));
const gridIndex = computed(() => Math.min(3, Math.max(0, index.value - 1)));

const playing = ref(!motionReduced());
function togglePlay() {
  if (index.value === 5) index.value = 0;
  playing.value = !playing.value;
}
watch([index, playing, foreground, overview, toon], (_, __, cleanup) => {
  if (overview.value || index.value === 5) playing.value = false;
  if (!playing.value || !foreground.value || !toon.value) return;
  const timer = window.setTimeout(() => index.value++, 3500);
  cleanup(() => window.clearTimeout(timer));
});

async function openCut(i) {
  index.value = i + 1;
  overview.value = false;
  await nextTick();
  article.value?.focus({ preventScroll: true });
}

function onKeyDown(event) {
  const key = readerKey(event, overview.value);
  if (key === "play") {
    event.preventDefault();
    togglePlay();
  } else if (key === "openCut") {
    event.preventDefault();
    openCut(gridIndex.value);
  } else if (key === "previousCut" || key === "nextCut") {
    event.preventDefault();
    const delta = key === "nextCut" ? 1 : -1;
    index.value = overview.value ? adjacentCut(gridIndex.value, delta) + 1
      : Math.min(5, Math.max(0, index.value + delta));
  }
}

onUnmounted(() => window.removeEventListener("keydown", onKeyDown));
onMounted(async () => {
  window.addEventListener("keydown", onKeyDown);
  try {
    const response = await fetch("/api/toons/" + props.id, { signal: AbortSignal.timeout(15000) });
    const data = await response.json();
    if (!response.ok || data.id !== props.id || !data.source) {
      throw new Error();
    }
    toon.value = { ...data, cuts: toReelCuts(data) };
    if (response.headers.get("X-NewsToon-Mock")) toon.value.mock = true;
  } catch {
    error.value = "공개본을 불러올 수 없습니다. 게시 상태와 서버 연결을 확인해 주세요.";
  }
});
</script>

<template>
  <main class="mx-auto max-w-xl p-5 sm:p-7 space-y-5 text-[var(--ink)] bg-[var(--paper)] min-h-dvh" @focusin="$event.target.matches('input, textarea, a') && (playing = false)">
    <nav class="flex justify-between text-sm">
      <a class="font-semibold text-[var(--blue)] hover:underline" href="/">뉴스툰 홈</a>
      <a class="font-semibold text-[var(--blue)] hover:underline" href="/admin/batch">배치 현황</a>
    </nav>
    <p v-if="!toon" role="status">{{ error || '공개본을 불러오고 있습니다.' }}</p>
    <template v-else>
      <h1 class="font-bold text-2xl">{{ toon.title }}</h1>
      <div class="flex items-center justify-between text-sm">
        <button type="button" class="bg-[var(--tint)] text-[var(--blue)] rounded-xl px-3 py-1.5 font-bold" :aria-pressed="overview"
          @click="overview ? openCut(gridIndex) : (overview = true)">
          {{ overview ? "한 컷씩" : "4컷 판" }}
        </button>
        <button v-if="!overview" type="button" class="font-bold text-[var(--blue)]" @click="togglePlay">{{ playing ? "일시정지" : index === 5 ? "다시 보기" : "재생" }}</button>
        <a class="font-semibold text-[var(--blue)] hover:underline" :href="external(toon.source.url)" target="_blank" rel="noopener noreferrer">
          [1] {{ toon.source.publisher }} 원문
        </a>
      </div>
      <article ref="article" tabindex="-1" class="space-y-4" :aria-label="toon.title">
        <div v-if="overview" class="h-[min(65vh,490px)] min-h-[340px]">
          <CutOverview :cuts="toon.cuts" :active-cut-index="gridIndex" @select="openCut" />
        </div>
        <img v-else-if="index < 5" :key="index" class="w-full max-h-[60vh] object-contain rounded-xl"
          :src="cut?.imageUrl ?? toon.thumbnailUrl" :alt="cut?.altText ?? toon.title" />
        <template v-if="!overview && cut">
          <p class="rounded-2xl bg-[var(--soft)] p-4 font-bold [overflow-wrap:anywhere]">{{ cut.speakerName }} {{ cut.captionText }}</p>
          <p v-if="cut.note" class="text-sm">{{ cut.note }}</p>
        </template>
        <template v-else>
          <p v-if="!overview && index === 5">{{ toon.summary }}</p>
          <h2 v-if="!overview && index === 5" class="font-bold">참고문헌</h2>
          <p :data-view-end="!overview && index === 5 ? '' : null" class="text-sm leading-relaxed [overflow-wrap:anywhere]">[1] {{ toon.source.author }} {{ toon.source.publisher }} ({{ toon.source.publishedDate }}).
            <a class="font-semibold text-[var(--blue)] hover:underline" :href="external(toon.source.url)" target="_blank" rel="noopener noreferrer">{{ toon.source.title }}</a>
            · <a class="font-semibold text-[var(--blue)] hover:underline" :href="external(toon.source.license.url)" target="_blank" rel="noopener noreferrer">{{ toon.source.license.code }}</a>
            · {{ toon.source.adaptation }}
          </p>
        </template>
      </article>
      <div v-if="!overview" class="flex items-center justify-between text-sm font-semibold" aria-live="polite">
        <button class="bg-[var(--tint)] text-[var(--blue)] rounded-xl px-4 py-2 disabled:opacity-40" :disabled="index === 0" @click="index--">이전</button>
        {{ index === 0 ? "표지" : index === 5 ? "마무리와 출처" : index + " / 4" }}
        <button class="bg-[var(--tint)] text-[var(--blue)] rounded-xl px-4 py-2 disabled:opacity-40" :disabled="index === 5" @click="index++">다음</button>
      </div>
      <ArticleChat v-if="!toon.mock" :chat="chat" />
    </template>
  </main>
</template>
