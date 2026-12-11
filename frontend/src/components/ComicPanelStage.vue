<script setup>
import { computed } from "vue";
import ComicImageWithFallback from "./ComicImageWithFallback.vue";

const props = defineProps({
  cuts: { type: Array, required: true },
  activeCutIndex: { type: Number, required: true },
  viewMode: { type: String, required: true },
  isPlaying: { type: Boolean, required: true },
  isRemixing: { type: Boolean, default: false },
  stylePreset: { type: Object, required: true },
  customStyleLabel: { type: String, default: "" },
});

const emit = defineEmits(["selectCut"]);

const currentCut = computed(() => props.cuts[props.activeCutIndex] || props.cuts[0]);
</script>

<template>
  <!-- Remixing Loading Skeleton -->
  <div
    v-if="isRemixing"
    class="w-full h-full bg-[#EFECE4] dark:bg-[#201F1C] p-5 flex flex-col justify-between animate-pulse"
  >
    <div class="flex items-center justify-between">
      <div class="h-5 w-28 rounded bg-[#DDD9CE] dark:bg-[#2E2D29]" />
      <div class="h-6 w-36 rounded bg-[#DDD9CE] dark:bg-[#2E2D29]" />
    </div>
    <div class="space-y-3 my-auto">
      <div
        class="w-3/4 h-16 rounded-lg bg-[#FFFFFF]/80 dark:bg-[#2A2926] border border-[#DDD9CE] dark:border-[#363530]"
      />
      <div
        class="w-2/3 ml-auto h-14 rounded-lg bg-[#FFFFFF]/80 dark:bg-[#2A2926] border border-[#DDD9CE] dark:border-[#363530]"
      />
    </div>
    <p class="text-center text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
      선택한 캐릭터 말투로 4컷 대본을 새로 쓰는 중입니다...
    </p>
  </div>

  <!-- 4-Cut Grid View -->
  <div
    v-else-if="viewMode === 'grid'"
    class="w-full h-full bg-[#F6F5F0] dark:bg-[#191816] p-3 flex flex-col"
  >
    <div
      class="flex items-center justify-between px-0.5 pb-2 text-[11.5px] text-[#575650] dark:text-[#A4A29A]"
    >
      <span class="font-bold text-[#171717] dark:text-[#EDEDEA]">
        4컷 만화판 (기 · 승 · 전 · 결)
      </span>
      <span>{{ customStyleLabel || stylePreset.displayName }}</span>
    </div>
    <div class="grid grid-cols-2 gap-2 flex-1 min-h-0">
      <button
        v-for="(cut, idx) in cuts"
        :key="cut.cutOrder"
        type="button"
        :class="[
          'relative rounded-md overflow-hidden border-2 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#D9381E]',
          idx === activeCutIndex
            ? 'border-[#D9381E]'
            : 'border-[#171717]/80 dark:border-[#3A3934] hover:border-[#171717]',
        ]"
        @click="emit('selectCut', idx)"
      >
        <ComicImageWithFallback
          :src="cut.imageUrl"
          :alt="cut.sceneBanner"
          :filter-style="stylePreset.imageFilter"
          :img-class="`w-full h-full object-cover ${cut.imagePosition || 'object-center'}`"
        />
        <div class="absolute top-1.5 left-1.5 right-1.5 flex items-center justify-between gap-1">
          <span
            class="px-1.5 py-0.5 text-[10px] font-mono-num font-bold bg-[#171717] text-[#F6F5F0] rounded"
          >
            0{{ cut.cutOrder }}
          </span>
          <span
            class="px-1.5 py-0.5 text-[9.5px] font-bold bg-[#FFFFFF] text-[#171717] border border-[#171717] rounded truncate max-w-[78%]"
          >
            {{ cut.sceneBanner }}
          </span>
        </div>
        <div
          class="absolute inset-x-1.5 bottom-1.5 bg-[#FFFFFF] text-[#171717] border border-[#171717] rounded px-2 py-1.5"
        >
          <p class="text-[10.5px] font-bold leading-snug line-clamp-2">
            <span class="text-[#D9381E] mr-1">{{ cut.speakerName }}</span>
            {{ cut.primaryDialogue }}
          </p>
        </div>
      </button>
    </div>
  </div>

  <!-- Single Cut Reels Stage -->
  <div
    v-else
    class="relative w-full h-full overflow-hidden bg-[#EFECE4] dark:bg-[#1E1D1A] select-none"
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
        <p class="text-[10px] font-bold text-[#6E6C64] mb-0.5 leading-none">
          {{ currentCut.speakerName }}
        </p>
        <p class="text-[13px] font-bold leading-[1.38] tracking-tight break-keep">
          {{ currentCut.primaryDialogue }}
        </p>
        <svg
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
      aria-label="다음 컷 보기"
      @click="emit('selectCut', (activeCutIndex + 1) % cuts.length)"
    />
  </div>
</template>
