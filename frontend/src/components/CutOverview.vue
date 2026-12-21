<script setup>
import { onMounted, ref, watch } from "vue";
import { Sparkles } from "lucide-vue-next";
import { isReaderInput } from "../reelNavigation.js";
import ComicImageWithFallback from "./ComicImageWithFallback.vue";

const props = defineProps({
  cuts: { type: Array, required: true },
  activeCutIndex: { type: Number, required: true },
  artworkOnly: Boolean,
  questions: Boolean,
  filterStyle: { type: String, default: "" },
  styleLabel: { type: String, default: "" },
});
const emit = defineEmits(["select", "ask"]);
const steps = ["기", "승", "전", "결"];
const board = ref(null);
function focusCurrent() {
  board.value?.querySelector('[aria-current="step"]')?.focus({ preventScroll: true });
}
onMounted(() => {
  // A search can remount the overview after an empty result. Keep the caret in the field.
  if (!isReaderInput(document.activeElement)) focusCurrent();
});
watch(() => props.activeCutIndex, () => {
  if (board.value?.contains(document.activeElement)) focusCurrent();
}, { flush: "post" });
</script>

<template>
  <section class="flex h-full flex-col gap-2 bg-[var(--paper)]" :class="artworkOnly ? 'p-1' : 'p-3'" aria-label="4컷 한눈에 보기">
    <header v-if="!artworkOnly" class="flex items-center justify-between gap-2 text-[11.5px]">
      <strong class="truncate text-[#171717] dark:text-stone-100">{{ styleLabel || "4컷 만화" }}</strong>
      <span class="text-[#575650] dark:text-stone-300">← → 이동 · Enter로 한 컷 보기</span>
    </header>
    <div ref="board" class="grid min-h-0 flex-1 grid-cols-2 grid-rows-2 gap-2">
      <div v-for="(cut, i) in cuts" :key="cut.cutOrder" class="relative min-h-0 min-w-0">
        <button type="button"
          :tabindex="activeCutIndex === i ? 0 : -1"
          :aria-current="activeCutIndex === i ? 'step' : undefined"
          :aria-label="cut.cutOrder + '컷 한 컷씩 보기, ' + (cut.speakerName || '내레이션') + ', ' + cut.primaryDialogue"
          :title="cut.sceneBanner"
          class="flex size-full min-h-0 min-w-0 cursor-pointer items-stretch overflow-hidden rounded-md border bg-white text-left text-[#171717] transition-colors focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-[var(--blue)] dark:bg-[#22211f] dark:text-stone-100"
          :class="activeCutIndex === i ? 'border-[var(--blue)]' : 'border-[#CAC7BC] dark:border-stone-600 hover:border-current'"
          @click="emit('select', i)">
          <span class="relative shrink-0 overflow-hidden bg-[var(--soft)] dark:bg-stone-800" :class="artworkOnly ? 'w-full' : 'w-[39%]'">
            <ComicImageWithFallback :src="cut.imageUrl" :alt="cut.sceneBanner" :filter-style="filterStyle"
              img-class="absolute inset-0 size-full object-contain" />
          </span>
          <span v-if="artworkOnly" class="grid-caption">
            <strong>{{ cut.cutOrder }}컷</strong> {{ cut.primaryDialogue }}
          </span>
          <span v-else class="flex min-w-0 flex-1 flex-col justify-center gap-1.5 px-2 py-1">
            <span class="flex items-center gap-1.5 text-[11px]">
              <strong class="shrink-0 font-mono-num" :class="activeCutIndex === i ? 'text-[#C6351C] dark:text-orange-300' : ''">
                0{{ cut.cutOrder }} · {{ steps[i] }}
              </strong>
              <span class="truncate text-[#64635C] dark:text-stone-300">{{ cut.speakerName || "내레이션" }}</span>
            </span>
            <span class="line-clamp-5 text-xs font-semibold leading-[1.45] [overflow-wrap:anywhere]">{{ cut.primaryDialogue }}</span>
          </span>
        </button>
        <button v-if="questions" class="ask-cut" :aria-label="cut.cutOrder + '컷 AI에게 질문하기'" @click="emit('ask', i)">
          <Sparkles :size="15" /> 질문
        </button>
      </div>
    </div>
  </section>
</template>

<style scoped>
.grid-caption { position: absolute; bottom: 6px; left: 6px; right: 6px; padding: 8px; background: var(--paper); color: var(--ink); border-radius: 11px; font-size: clamp(12px, 1.55dvh, 15px); line-height: 1.36; font-weight: 600; max-height: 44%; overflow: hidden; overflow-wrap: anywhere; box-shadow: var(--shadow); }
.grid-caption strong { color: var(--blue); }
.ask-cut { position: absolute; top: 8px; right: 8px; display: flex; align-items: center; gap: 4px; padding: 8px 10px; font-size: 12px; border-radius: 16px; color: var(--blue); font-weight: 700; background: var(--paper); box-shadow: var(--shadow); }
</style>
