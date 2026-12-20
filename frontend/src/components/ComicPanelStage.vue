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

const emit = defineEmits(["selectCut", "nextCut", "previousCut"]);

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

    <div class="pointer-events-none absolute inset-x-3 top-3 z-10 flex justify-end">
      <p class="max-w-[80%] bg-white text-stone-900 border border-black px-2 py-1 text-xs font-bold line-clamp-2 [overflow-wrap:anywhere]">
        {{ currentCut.sceneBanner }}
      </p>
    </div>
    <div :key="currentCut.cutOrder" tabindex="0" data-caption aria-label="컷 대사"
      class="absolute bottom-4 inset-x-5 z-30 max-h-[42%] overflow-y-auto space-y-2 px-1 pb-1 text-sm leading-relaxed text-stone-950 [overflow-wrap:anywhere]">
      <p class="w-fit max-w-[94%] rounded-2xl rounded-bl-sm border-2 border-black bg-white px-3 py-2 shadow-sm">
        <strong v-if="currentCut.speakerName" class="block text-xs">{{ currentCut.speakerName }}</strong>
        {{ currentCut.primaryDialogue }}
      </p>
      <p v-if="currentCut.secondaryDialogue"
        class="ml-auto w-fit max-w-[94%] rounded-2xl rounded-br-sm border-2 border-black bg-amber-50 px-3 py-2 shadow-sm">
        <strong v-if="currentCut.secondarySpeaker" class="block text-xs">{{ currentCut.secondarySpeaker }}</strong>
        {{ currentCut.secondaryDialogue }}
      </p>
    </div>

    <!-- Left/Right Tap Navigation Zones -->
    <button
      type="button"
      class="absolute inset-y-0 left-0 w-1/3 z-20 cursor-pointer bg-transparent focus-visible:outline-none"
      aria-label="이전 컷 보기"
      @click="emit('previousCut')"
    />
    <button
      type="button"
      class="absolute inset-y-0 right-0 w-2/3 z-20 cursor-pointer bg-transparent focus-visible:outline-none"
      :aria-label="activeCutIndex === 3 ? '마무리와 출처 보기' : '다음 컷 보기'"
      @click="emit('nextCut')"
    />
  </div>
</template>
