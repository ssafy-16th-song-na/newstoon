<script setup>
import { computed, ref, watch } from "vue";
import CutOverview from "./CutOverview.vue";
import ComicImageWithFallback from "./ComicImageWithFallback.vue";

const props = defineProps({
  cuts: { type: Array, required: true },
  activeCutIndex: { type: Number, required: true },
  questions: Boolean,
  viewMode: { type: String, required: true },
});

const emit = defineEmits(["ask", "selectCut", "nextCut", "previousCut"]);

const currentCut = computed(() => props.cuts[props.activeCutIndex] || props.cuts[0]);
const cutTransition = ref("cut-next");
watch(() => props.activeCutIndex, (next, prev) => {
  if (prev == null || next === prev) return;
  cutTransition.value = next > prev ? "cut-next" : "cut-prev";
});
const single = ref(null);
watch(() => props.viewMode, mode => {
  if (mode === "reels") single.value?.focus({ preventScroll: true });
}, { flush: "post" });
</script>

<template>
  <CutOverview v-if="viewMode === 'grid'" :cuts="cuts" :active-cut-index="activeCutIndex"
    artwork-only :questions="questions" @ask="emit('ask', $event)" @select="emit('selectCut', $event)" />

  <!-- Single Cut Reels Stage -->
  <div
    v-else ref="single" tabindex="-1" role="group"
    :aria-label="currentCut.cutOrder + '컷, ' + currentCut.primaryDialogue"
    class="relative w-full h-full overflow-hidden bg-[var(--soft)] select-none focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-[var(--blue)]"
  >
    <!-- Main Artwork -->
    <Transition :name="cutTransition">
      <div
        :key="`${currentCut.cutOrder}-${currentCut.imageUrl}`"
        class="cut-slide w-full h-full"
      >
        <ComicImageWithFallback
          :src="currentCut.imageUrl"
          :alt="currentCut.sceneBanner"
          img-class="size-full object-cover object-center"
        />
      </div>
    </Transition>

    <!-- Left/Right Tap Navigation Zones -->
    <button
      type="button"
      class="absolute inset-y-0 left-0 z-10 w-1/3 cursor-pointer bg-transparent focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-[var(--blue)]"
      aria-label="이전 컷 보기"
      @click="emit('previousCut')"
    />
    <button
      type="button"
      class="absolute inset-y-0 right-0 z-10 w-2/3 cursor-pointer bg-transparent focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-[var(--blue)]"
      :aria-label="activeCutIndex === 3 ? '마무리와 출처 보기' : '다음 컷 보기'"
      @click="emit('nextCut')"
    />
  </div>
</template>

<style scoped>
.cut-next-enter-active, .cut-next-leave-active,
.cut-prev-enter-active, .cut-prev-leave-active {
  transition: transform 220ms cubic-bezier(0.22, 1, 0.36, 1), opacity 180ms ease;
  will-change: transform, opacity;
}
.cut-next-leave-active, .cut-prev-leave-active {
  position: absolute; inset: 0; pointer-events: none;
}
.cut-next-enter-from { transform: translateX(18%); opacity: 0; }
.cut-next-leave-to { transform: translateX(-18%); opacity: 0; }
.cut-prev-enter-from { transform: translateX(-18%); opacity: 0; }
.cut-prev-leave-to { transform: translateX(18%); opacity: 0; }
@media (prefers-reduced-motion: reduce) {
  .cut-next-enter-active, .cut-next-leave-active,
  .cut-prev-enter-active, .cut-prev-leave-active {
    transition-duration: 1ms;
  }
  .cut-next-enter-from, .cut-next-leave-to,
  .cut-prev-enter-from, .cut-prev-leave-to {
    transform: none;
  }
}
</style>
