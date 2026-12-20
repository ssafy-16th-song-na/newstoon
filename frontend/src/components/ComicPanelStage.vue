<script setup>
import { computed, ref, watch } from "vue";
import CutOverview from "./CutOverview.vue";
import ComicImageWithFallback from "./ComicImageWithFallback.vue";

const props = defineProps({
  cuts: { type: Array, required: true },
  activeCutIndex: { type: Number, required: true },
  viewMode: { type: String, required: true },
  stylePreset: { type: Object, required: true },
  customStyleLabel: { type: String, default: "" },
});

const emit = defineEmits(["selectCut", "nextCut"]);

const currentCut = computed(() => props.cuts[props.activeCutIndex] || props.cuts[0]);
const single = ref(null);
watch(() => props.viewMode, mode => {
  if (mode === "reels") single.value?.focus({ preventScroll: true });
}, { flush: "post" });
</script>

<template>
  <CutOverview v-if="viewMode === 'grid'" :cuts="cuts" :active-cut-index="activeCutIndex"
    :style-label="customStyleLabel || stylePreset.displayName" @select="emit('selectCut', $event)" />

  <!-- Single Cut Reels Stage -->
  <div
    v-else ref="single" tabindex="-1" role="group"
    :aria-label="currentCut.cutOrder + '컷, ' + currentCut.primaryDialogue"
    class="relative w-full h-full overflow-hidden bg-[#EFECE4] dark:bg-[#1E1D1A] select-none focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-[#D9381E]"
  >
    <!-- Main Artwork -->
    <div
      :key="`${currentCut.cutOrder}-${currentCut.imageUrl}`"
      class="w-full h-full"
    >
      <ComicImageWithFallback
        :src="currentCut.imageUrl"
        :alt="currentCut.sceneBanner"
        :filter-style="stylePreset.imageFilter"
        :img-class="`w-full h-full object-cover ${currentCut.imagePosition || 'object-center'}`"
      />
    </div>

    <!-- Crisp Print Comic Ink Border -->
    <div
      class="pointer-events-none absolute inset-0 border-2 border-[#171717]/85 dark:border-[#3A3934]"
      aria-hidden="true"
    />

    <!-- Top-Right Scene Narration Box -->
    <div class="pointer-events-none absolute top-3 right-3 z-10 max-w-[66%]">
      <div
        class="bg-[#FFFFFF] text-[#171717] border-[1.75px] border-[#171717] px-2.5 py-1 shadow-[2px_2px_0px_#171717]"
      >
        <p class="text-[11.5px] font-bold tracking-tight leading-tight">
          {{ currentCut.sceneBanner }}
        </p>
      </div>
    </div>

    <!-- Primary Comic Speech Bubble (Left-Top) -->
    <div class="pointer-events-none absolute top-11 left-3 z-10 max-w-[62%]">
      <div
        :class="[
          'relative rounded-lg border-[1.75px] px-3.5 py-2.5 shadow-[2px_3px_0px_rgba(23,23,23,0.9)]',
          stylePreset.bubbleClass,
        ]"
      >
        <p v-if="currentCut.speakerName" class="text-[10px] font-bold text-[#6E6C64] mb-0.5 leading-none">
          {{ currentCut.speakerName }}
        </p>
        <p class="text-[13px] font-bold leading-[1.38] tracking-tight break-keep">
          {{ currentCut.primaryDialogue }}
        </p>
        <svg v-if="currentCut.bubbleType !== 'NARRATION'"
          class="absolute -bottom-2.5 left-6 w-4 h-3 text-white"
          viewBox="0 0 18 12"
          fill="currentColor"
          aria-hidden="true"
        >
          <path
            d="M2 0 L16 0 L6 11 Z"
            stroke="#171717"
            stroke-width="1.75"
            stroke-linejoin="round"
          />
        </svg>
      </div>
    </div>

    <!-- Secondary Comic Speech Bubble (Right-Mid) -->
    <div
      v-if="currentCut.secondaryDialogue"
      class="pointer-events-none absolute top-[35%] right-3 z-10 max-w-[58%]"
    >
      <div
        :class="[
          'relative rounded-lg border-[1.75px] px-3 py-2 shadow-[2px_3px_0px_rgba(23,23,23,0.9)]',
          stylePreset.bubbleClass,
        ]"
      >
        <p
          v-if="currentCut.secondarySpeaker"
          class="text-[9.5px] font-bold text-[#6E6C64] mb-0.5 leading-none"
        >
          {{ currentCut.secondarySpeaker }}
        </p>
        <p class="text-[12.5px] font-bold leading-[1.38] tracking-tight break-keep">
          {{ currentCut.secondaryDialogue }}
        </p>
        <svg
          class="absolute -bottom-2.5 right-7 w-4 h-3 text-white"
          viewBox="0 0 18 12"
          fill="currentColor"
          aria-hidden="true"
        >
          <path
            d="M2 0 L16 0 L12 11 Z"
            stroke="#171717"
            stroke-width="1.75"
            stroke-linejoin="round"
          />
        </svg>
      </div>
    </div>

    <!-- Left/Right Tap Navigation Zones -->
    <button
      type="button"
      class="absolute inset-y-0 left-0 w-1/3 z-20 cursor-pointer bg-transparent focus-visible:outline-none"
      aria-label="이전 컷 보기"
      @click="emit('selectCut', activeCutIndex > 0 ? activeCutIndex - 1 : cuts.length - 1)"
    />
    <button
      type="button"
      class="absolute inset-y-0 right-0 w-2/3 z-20 cursor-pointer bg-transparent focus-visible:outline-none"
      :aria-label="activeCutIndex === 3 ? '마무리와 출처 보기' : '다음 컷 보기'"
      @click="emit('nextCut')"
    />
  </div>
</template>
