<script setup>
import { computed, ref, watch } from "vue";
import CutOverview from "./CutOverview.vue";
import ComicImageWithFallback from "./ComicImageWithFallback.vue";

const props = defineProps({
  cuts: { type: Array, required: true },
  activeCutIndex: { type: Number, required: true },
  questions: Boolean,
  viewMode: { type: String, required: true },
  stylePreset: { type: Object, required: true },
});

const emit = defineEmits(["ask", "selectCut", "nextCut", "previousCut"]);

const currentCut = computed(() => props.cuts[props.activeCutIndex] || props.cuts[0]);
const single = ref(null);
watch(() => props.viewMode, mode => {
  if (mode === "reels") single.value?.focus({ preventScroll: true });
}, { flush: "post" });
</script>

<template>
  <CutOverview v-if="viewMode === 'grid'" :cuts="cuts" :active-cut-index="activeCutIndex"
    artwork-only :questions="questions" @ask="emit('ask', $event)" :filter-style="stylePreset.imageFilter" @select="emit('selectCut', $event)" />

  <!-- Single Cut Reels Stage -->
  <div
    v-else ref="single" tabindex="-1" role="group"
    :aria-label="currentCut.cutOrder + '컷, ' + currentCut.primaryDialogue"
    class="relative w-full h-full overflow-hidden bg-[var(--soft)] select-none focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-[var(--blue)]"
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
        img-class="size-full object-contain"
      />
    </div>

    <!-- Left/Right Tap Navigation Zones -->
    <button
      type="button"
      class="absolute inset-y-0 left-0 w-1/3 cursor-pointer bg-transparent focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-[var(--blue)]"
      aria-label="이전 컷 보기"
      @click="emit('previousCut')"
    />
    <button
      type="button"
      class="absolute inset-y-0 right-0 w-2/3 cursor-pointer bg-transparent focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-[var(--blue)]"
      :aria-label="activeCutIndex === 3 ? '마무리와 출처 보기' : '다음 컷 보기'"
      @click="emit('nextCut')"
    />
  </div>
</template>
