<script setup>
import { onMounted, ref, watch } from "vue";
import { isReaderInput } from "../reelNavigation.js";
import ComicImageWithFallback from "./ComicImageWithFallback.vue";

const props = defineProps({
  cuts: { type: Array, required: true },
  activeCutIndex: { type: Number, required: true },
  artworkOnly: Boolean,
  filterStyle: { type: String, default: "" },
  styleLabel: { type: String, default: "" },
});
const emit = defineEmits(["select"]);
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
  <section class="flex h-full flex-col gap-2 bg-[#F6F5F0] dark:bg-[#191816]" :class="artworkOnly ? 'p-1' : 'p-3'" aria-label="4컷 한눈에 보기">
    <header v-if="!artworkOnly" class="flex items-center justify-between gap-2 text-[11.5px]">
      <strong class="truncate text-[#171717] dark:text-stone-100">{{ styleLabel || "4컷 만화" }}</strong>
      <span class="text-[#575650] dark:text-stone-300">← → 이동 · Enter로 한 컷 보기</span>
    </header>
    <div ref="board" class="grid min-h-0 flex-1 grid-cols-2 grid-rows-2 gap-2">
      <button v-for="(cut, i) in cuts" :key="cut.cutOrder" type="button"
        :tabindex="activeCutIndex === i ? 0 : -1"
        :aria-current="activeCutIndex === i ? 'step' : undefined"
        :aria-label="cut.cutOrder + '컷 한 컷씩 보기, ' + (cut.speakerName || '내레이션') + ', ' + cut.primaryDialogue"
        :title="cut.sceneBanner"
        class="flex min-h-0 min-w-0 cursor-pointer items-stretch overflow-hidden rounded-md border bg-white text-left text-[#171717] transition-colors focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-[#D9381E] dark:bg-[#22211f] dark:text-stone-100"
        :class="activeCutIndex === i ? 'border-[#D9381E]' : 'border-[#CAC7BC] dark:border-stone-600 hover:border-current'"
        @click="emit('select', i)">
        <span class="relative shrink-0 overflow-hidden bg-[#EDEAE2] dark:bg-stone-800" :class="artworkOnly ? 'w-full' : 'w-[39%]'">
          <ComicImageWithFallback :src="cut.imageUrl" :alt="cut.sceneBanner" :filter-style="filterStyle"
            img-class="absolute inset-0 size-full object-contain" />
        </span>
        <span v-if="!artworkOnly" class="flex min-w-0 flex-1 flex-col justify-center gap-1.5 px-2 py-1">
          <span class="flex items-center gap-1.5 text-[11px]">
            <strong class="shrink-0 font-mono-num" :class="activeCutIndex === i ? 'text-[#C6351C] dark:text-orange-300' : ''">
              0{{ cut.cutOrder }} · {{ steps[i] }}
            </strong>
            <span class="truncate text-[#64635C] dark:text-stone-300">{{ cut.speakerName || "내레이션" }}</span>
          </span>
          <span class="line-clamp-5 text-xs font-semibold leading-[1.45] [overflow-wrap:anywhere]">{{ cut.primaryDialogue }}</span>
        </span>
      </button>
    </div>
  </section>
</template>
