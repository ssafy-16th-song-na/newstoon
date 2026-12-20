<script setup>
import { computed, ref, watch } from "vue";
import { voteTotals } from "../readerPoll.js";
import {
  ArrowUpRight,
  Bookmark,
  ChevronDown,
  ChevronUp,
  Grid2x2,
  Heart,
  MessageSquare,
  Pause,
  Play,
  Share2,
  ShieldCheck,
  SlidersHorizontal,
  SquarePlay,
} from "lucide-vue-next";
import ComicPanelStage from "./ComicPanelStage.vue";
import { useViewExposure } from "../viewExposure.js";

const props = defineProps({
  toon: { type: Object, required: true },
  events: { type: Object, default: null },
  cover: Boolean,
  ending: Boolean,
  blocked: Boolean,
  cuts: { type: Array, required: true },
  toonIndex: { type: Number, required: true },
  totalToons: { type: Number, required: true },
  activeCutIndex: { type: Number, required: true },
  viewMode: { type: String, required: true },
  isPlaying: { type: Boolean, required: true },
  isRemixing: { type: Boolean, default: false },
  autoPlaySeconds: { type: Number, required: true },
  isLiked: { type: Boolean, required: true },
  isBookmarked: { type: Boolean, required: true },
  commentsCount: { type: [Number, String], required: true },
  poll: { type: Object, default: null },
  voteBusy: Boolean,
  voteFailed: Boolean,
  userVote: { type: String, default: null },
  stylePreset: { type: Object, required: true },
  customStyleLabel: { type: String, default: "" },
});

const emit = defineEmits([
  "selectCut",
  "nextCut",
  "previousCut",
  "showEnding",
  "prevToon",
  "nextToon",
  "changeViewMode",
  "togglePlay",
  "toggleLike",
  "toggleBookmark",
  "vote",
  "openPanelTab",
  "share",
]);

function formatCompactCount(n) {
  if (n >= 1000) {
    return `${(n / 1000).toFixed(1)}K`;
  }
  return String(n);
}

const stage = ref(null);
const foreground = useViewExposure(stage, () => ({
  events: props.events, id: props.toon.id, ending: props.ending,
  cuts: props.cover ? [] : props.viewMode === "grid" ? props.cuts : [props.cuts[props.activeCutIndex]],
}));
const progress = ref(0);

watch(
  () => [
    foreground.value,
    props.blocked,
    props.ending,
    props.cover,
    props.isPlaying,
    props.viewMode,
    props.isRemixing,
    props.activeCutIndex,
    props.autoPlaySeconds,
    props.cuts.length,
    props.toon.id,
  ],
  (_newVal, _oldVal, onCleanup) => {
    progress.value = 0;
    if (!foreground.value || props.ending || props.blocked || !props.isPlaying || props.viewMode !== "reels" || props.isRemixing) return;

    const tickMs = 60;
    const totalMs = props.autoPlaySeconds * 1000;
    const step = (tickMs / totalMs) * 100;

    const timer = window.setInterval(() => {
      if (progress.value + step >= 100) {
        progress.value = 0;
        emit("nextCut");
      } else {
        progress.value += step;
      }
    }, tickMs);

    onCleanup(() => {
      window.clearInterval(timer);
    });
  },
  { immediate: true }
);

const totals = computed(() => voteTotals(props.poll, props.userVote));

function cutFill(idx) {
  if (props.cover) return 0;
  if (props.ending || idx < props.activeCutIndex) return 100;
  if (idx === props.activeCutIndex) {
    return props.viewMode === "reels" ? progress.value : 100;
  }
  return 0;
}
</script>

<template>
  <div class="relative flex items-center justify-center w-full h-full px-3 sm:px-5 py-3">
    <!-- Editorial Comic Reader Frame -->
    <article
      class="w-full max-w-[492px] h-full max-h-[820px] flex flex-col rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
    >
      <!-- Top Progress Strip & Editorial Kicker -->
      <header class="px-4 pt-3 pb-2.5 border-b border-[#E8E5DC] dark:border-[#2A2926] shrink-0 space-y-2.5">
        <!-- 4-cut progress indicator -->
        <div class="grid grid-cols-4 gap-1.5" role="group" aria-label="4컷 진행 상태">
          <button
            v-for="(c, idx) in cuts"
            :key="c.cutOrder"
            type="button"
            :aria-label="`${c.cutOrder}컷으로 이동`"
            :aria-current="!cover && !ending && idx === activeCutIndex ? 'step' : undefined"
            class="h-1 rounded bg-[#E6E3DA] dark:bg-[#2F2E2A] overflow-hidden cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#D9381E]"
            @click="emit('selectCut', idx)"
          >
            <div
              class="h-full bg-[#171717] dark:bg-[#EDEDEA] transition-[width] motion-reduce:transition-none duration-75 ease-linear"
              :style="{ width: `${cutFill(idx)}%` }"
            />
          </button>
        </div>

        <div class="flex items-center justify-between gap-2 text-[12px]">
          <div class="flex items-center gap-2 min-w-0 text-[#575650] dark:text-[#A4A29A]">
            <span class="font-bold text-[#D9381E] whitespace-nowrap">
              {{ toon.categoryLabel }}
            </span>
            <span aria-hidden="true">·</span>
            <span class="font-mono-num font-semibold text-[#171717] dark:text-[#EDEDEA] whitespace-nowrap">
              {{ cover ? "표지" : ending ? "마무리" : `${activeCutIndex + 1}/${cuts.length}컷` }}
            </span>
            <span class="hidden sm:inline" aria-hidden="true">·</span>
            <span
              class="hidden sm:inline-flex items-center gap-1 text-[#1F6E43] dark:text-[#5AB37D] truncate font-medium"
            >
              <ShieldCheck :stroke-width="1.75" class="w-3.5 h-3.5 shrink-0" />
              <span class="truncate">{{ toon.licenseType }}</span>
            </span>
          </div>

          <!-- Clean Segmented View Switch -->
          <div
            class="flex items-center bg-[#F2F0E9] dark:bg-[#262522] p-0.5 rounded-md border border-[#E2DFD6] dark:border-[#32312C] shrink-0"
          >
            <button
              type="button"
              :class="[
                'flex items-center gap-1 px-2.5 py-1 rounded text-[11.5px] font-semibold transition-colors whitespace-nowrap',
                viewMode === 'reels'
                  ? 'bg-[#FFFFFF] dark:bg-[#171614] text-[#171717] dark:text-[#EDEDEA] shadow-xs'
                  : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
              ]"
              :aria-pressed="viewMode === 'reels'"
              @click="emit('changeViewMode', 'reels')"
            >
              <SquarePlay :stroke-width="1.75" class="w-3.5 h-3.5" />
              <span>한 컷씩</span>
            </button>
            <button
              type="button"
              :class="[
                'flex items-center gap-1 px-2.5 py-1 rounded text-[11.5px] font-semibold transition-colors whitespace-nowrap',
                viewMode === 'grid'
                  ? 'bg-[#FFFFFF] dark:bg-[#171614] text-[#171717] dark:text-[#EDEDEA] shadow-xs'
                  : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
              ]"
              :aria-pressed="viewMode === 'grid'"
              @click="emit('changeViewMode', 'grid')"
            >
              <Grid2x2 :stroke-width="1.75" class="w-3.5 h-3.5" />
              <span>4컷 판</span>
            </button>
          </div>
        </div>
      </header>

      <!-- Unobstructed Comic Panel Stage -->
      <div ref="stage" class="relative flex-1 min-h-[180px]">
        <button v-if="cover" type="button" @click="emit('nextCut')" aria-label="표지에서 첫 컷 보기"
          class="absolute inset-0 flex w-full flex-col items-center justify-center gap-3 p-5 bg-[#FAF9F6] dark:bg-[#22211E]">
          <img v-if="toon.thumbnailUrl" :src="toon.thumbnailUrl" alt="" class="min-h-0 max-h-[70%] object-contain rounded-lg" />
          <span class="font-bold text-balance">{{ toon.title }}</span>
          <span class="text-sm">[1] {{ toon.sourceName }} · 첫 컷 보기 →</span>
        </button>
        <section v-else-if="ending" aria-label="마무리와 출처"
          class="flex h-full flex-col gap-4 overflow-y-auto bg-[#FAF9F6] px-6 py-5 dark:bg-[#22211E]">
          <div class="my-auto space-y-4">
            <h2 class="text-sm font-bold text-[#B8321B] dark:text-[#FF9B89]">마무리와 출처</h2>
            <p class="text-base font-semibold leading-relaxed text-balance">{{ toon.subtitle }}</p>
            <div data-view-end class="[overflow-wrap:anywhere] space-y-1 border-t border-stone-300 pt-3 text-xs leading-5 dark:border-stone-600">
              <h3 class="font-bold">참고문헌</h3>
              <p>[1] {{ toon.sourceAuthor ? toon.sourceAuthor + ' · ' : '' }}{{ toon.sourceName }} ({{ toon.publishedAt }})</p>
              <a class="block font-semibold underline underline-offset-2" :href="toon.sourceUrl"
                target="_blank" rel="noopener noreferrer">{{ toon.fullArticleContext || toon.title }}</a>
              <p>
                <a v-if="toon.licenseUrl" :href="toon.licenseUrl" target="_blank" rel="noopener noreferrer"
                  class="underline">{{ toon.licenseType }}</a>
                <span v-else>{{ toon.licenseType }}</span>
                {{ toon.adaptation }}
              </p>
            </div>
          </div>
          <div class="flex justify-between text-sm font-semibold">
            <button type="button" class="py-2" @click="emit('selectCut', 3)">← 4컷으로</button>
            <button type="button" class="py-2" @click="emit('togglePlay')">처음부터 다시 보기 ↻</button>
          </div>
        </section>
        <ComicPanelStage
          v-else
          :key="toon.id"
          :cuts="cuts"
          :active-cut-index="activeCutIndex"
          :view-mode="viewMode"
          :style-preset="stylePreset"
          :custom-style-label="customStyleLabel"
          @select-cut="(idx) => emit('selectCut', idx)"
          @previous-cut="emit('previousCut')"
          @next-cut="emit('nextCut')"
        />
      </div>

      <!-- Clean Action Bar Below Artwork -->
      <div
        class="px-3.5 py-2 border-y border-[#E8E5DC] dark:border-[#2A2926] bg-[#FAF9F6] dark:bg-[#181715] flex items-center justify-between gap-1 shrink-0"
      >
        <div class="flex items-center gap-1">
          <button
            type="button"
            :class="[
              'h-9 px-2.5 rounded-md flex items-center gap-1.5 text-[12px] font-semibold transition-colors',
              isLiked
                ? 'bg-[#D9381E]/10 text-[#D9381E]'
                : 'text-[#464540] dark:text-[#B5B3AB] hover:bg-[#EFECE4] dark:hover:bg-[#252420]',
            ]"
            aria-label="좋아요"
            :aria-pressed="isLiked"
            :disabled="toon.busy"
            @click="emit('toggleLike')"
          >
            <Heart :stroke-width="1.75" :class="['w-4 h-4', isLiked ? 'fill-current' : '']" />
            <span class="font-mono-num">{{ toon.unavailable ? '다시 확인' : toon.likesCount == null ? '좋아요' : formatCompactCount(toon.likesCount) }}</span>
          </button>

          <button
            type="button"
            class="h-9 px-2.5 rounded-md flex items-center gap-1.5 text-[12px] font-semibold text-[#464540] dark:text-[#B5B3AB] hover:bg-[#EFECE4] dark:hover:bg-[#252420] transition-colors"
            aria-label="댓글 보기"
            @click="emit('openPanelTab', 'comments')"
          >
            <MessageSquare :stroke-width="1.75" class="w-4 h-4" />
            <span class="font-mono-num">{{ commentsCount }}</span>
          </button>

          <button
            type="button"
            :class="[
              'h-9 px-2.5 rounded-md flex items-center gap-1.5 text-[12px] font-semibold transition-colors',
              isBookmarked
                ? 'bg-[#171717] text-[#F6F5F0] dark:bg-[#EDEDEA] dark:text-[#141413]'
                : 'text-[#464540] dark:text-[#B5B3AB] hover:bg-[#EFECE4] dark:hover:bg-[#252420]',
            ]"
            aria-label="저장함에 보관"
            :aria-pressed="isBookmarked"
            :disabled="toon.busy"
            @click="emit('toggleBookmark')"
          >
            <Bookmark
              :stroke-width="1.75"
              :class="['w-4 h-4', isBookmarked ? 'fill-current' : '']"
            />
            <span class="hidden sm:inline">{{ toon.unavailable ? '다시 확인' : isBookmarked ? "저장됨" : "저장" }}</span>
          </button>
        </div>

        <div class="flex items-center gap-1">
          <!-- Style Switch Trigger -->
          <button
            type="button"
            aria-label="화풍 변경 패널 열기"
            :class="[
              'h-9 px-2.5 rounded-md flex items-center gap-1.5 text-[12px] font-semibold border transition-colors whitespace-nowrap',
              customStyleLabel
                ? 'border-[#D9381E] text-[#D9381E] bg-[#D9381E]/5'
                : 'border-[#E2DFD6] dark:border-[#32312C] text-[#464540] dark:text-[#B5B3AB] hover:border-[#171717] dark:hover:border-[#8E8C84]',
            ]"
            @click="emit('openPanelTab', 'custom')"
          >
            <SlidersHorizontal :stroke-width="1.75" class="w-3.5 h-3.5" />
            <span>{{ isRemixing ? "전환 중…" : customStyleLabel || stylePreset.shortLabel }}</span>
          </button>

          <!-- Mobile Quick AI Question Trigger -->
          <button
            type="button"
            class="lg:hidden h-9 px-2.5 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-[12px] font-bold whitespace-nowrap"
            @click="emit('openPanelTab', 'chat')"
          >
            질문
          </button>

          <button
            type="button"
            class="w-9 h-9 rounded-md flex items-center justify-center text-[#575650] dark:text-[#A4A29A] hover:bg-[#EFECE4] dark:hover:bg-[#252420] transition-colors"
            aria-label="기사 링크 복사"
            title="링크 복사"
            @click="emit('share')"
          >
            <Share2 :stroke-width="1.75" class="w-4 h-4" />
          </button>

          <button v-if="viewMode === 'reels'"
            type="button"
            class="w-9 h-9 rounded-md flex items-center justify-center text-[#575650] dark:text-[#A4A29A] hover:bg-[#EFECE4] dark:hover:bg-[#252420] transition-colors"
            :aria-label="isPlaying ? '자동 전환 멈춤' : '자동 전환 재생'"
            :title="isPlaying ? '자동 전환 멈춤' : '자동 전환 재생'"
            @click="emit('togglePlay')"
          >
            <Pause v-if="isPlaying" :stroke-width="1.75" class="w-4 h-4" />
            <Play v-else :stroke-width="1.75" class="w-4 h-4" />
          </button>
        </div>
      </div>

      <!-- Bottom Editorial Headline, Poll & Verified Citation -->
      <div class="px-4 py-3.5 space-y-3 shrink-0">
        <div class="space-y-1">
          <h1
            class="font-editorial text-[16.5px] sm:text-[17.5px] font-bold leading-snug text-[#171717] dark:text-[#EDEDEA] tracking-tight line-clamp-2 text-balance"
          >
            {{ toon.title }}
          </h1>
          <p class="text-[12.5px] text-[#575650] dark:text-[#A4A29A] leading-snug line-clamp-1">
            {{ toon.subtitle }}
          </p>
        </div>

        <!-- Crisp Editorial Opinion Poll -->
        <button v-if="voteFailed" type="button" class="text-xs underline" @click="emit('vote')">
          투표 다시 불러오기 {{ userVote ? '(마지막 선택 ' + userVote + ')' : '' }}
        </button>
        <div v-else-if="poll"
          class="rounded-md bg-[#F6F5F0] dark:bg-[#23221F] border border-[#E5E2D9] dark:border-[#302F2B] p-2.5 space-y-2"
        >
          <div class="flex items-center justify-between gap-2 text-[12px]">
            <span class="font-bold text-[#171717] dark:text-[#EDEDEA] truncate">
              {{ poll.question }}
            </span>
            <span class="font-mono-num text-[11px] text-[#7A7870] dark:text-[#8E8C84] shrink-0">
              {{ totals.total.toLocaleString() }}명 참여
            </span>
          </div>
          <div class="grid grid-cols-2 gap-2">
            <button
              type="button"
              :class="[
                'flex items-center justify-between px-3 py-1.5 rounded-md text-[12px] font-semibold border transition-colors',
                userVote === 'A'
                  ? 'border-[#D9381E] bg-[#D9381E] text-white'
                  : 'border-[#DDD9CE] dark:border-[#363530] bg-[#FFFFFF] dark:bg-[#1A1917] text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717] dark:hover:border-[#8E8C84]',
              ]"
              :aria-pressed="userVote === 'A'" :disabled="voteBusy"
              @click="emit('vote', 'A')"
            >
              <span class="truncate">{{ poll.optionALabel }}</span>
              <span class="font-mono-num ml-1 shrink-0">{{ totals.pctA }}%</span>
            </button>
            <button
              type="button"
              :class="[
                'flex items-center justify-between px-3 py-1.5 rounded-md text-[12px] font-semibold border transition-colors',
                userVote === 'B'
                  ? 'border-[#171717] bg-[#171717] text-[#F6F5F0] dark:border-[#EDEDEA] dark:bg-[#EDEDEA] dark:text-[#141413]'
                  : 'border-[#DDD9CE] dark:border-[#363530] bg-[#FFFFFF] dark:bg-[#1A1917] text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717] dark:hover:border-[#8E8C84]',
              ]"
              :aria-pressed="userVote === 'B'" :disabled="voteBusy"
              @click="emit('vote', 'B')"
            >
              <span class="truncate">{{ poll.optionBLabel }}</span>
              <span class="font-mono-num ml-1 shrink-0">{{ totals.pctB }}%</span>
            </button>
          </div>
        </div>

        <!-- Unboxed Source Attribution -->
        <div
          class="flex items-center justify-between gap-2 text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]"
        >
          <button v-if="!ending && (viewMode === 'grid' || activeCutIndex === 3)" type="button"
            class="font-semibold text-[#171717] hover:underline dark:text-[#EDEDEA]" @click="emit('showEnding')">
            마무리와 출처 →
          </button>
          <div v-else class="flex items-center gap-2 truncate">
            <span v-for="tag in toon.hashtags" :key="tag" class="whitespace-nowrap">
              {{ tag }}
            </span>
          </div>
          <div class="flex items-center gap-3 shrink-0">
            <a
              :href="toon.sourceUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="inline-flex items-center gap-0.5 text-[#171717] dark:text-[#EDEDEA] hover:text-[#D9381E] font-semibold whitespace-nowrap transition-colors"
            >
              <span>[1] {{ toon.sourceName }} 원문</span>
              <ArrowUpRight :stroke-width="1.75" class="w-3.5 h-3.5" />
            </a>
          </div>
        </div>
      </div>
    </article>

    <!-- Desktop Issue Stepper -->
    <div class="hidden xl:flex flex-col items-center gap-2 ml-4 shrink-0">
      <button
        type="button"
        class="w-10 h-10 rounded-md border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717] dark:hover:border-[#8E8C84] flex items-center justify-center transition-colors"
        aria-label="이전 뉴스툰"
        title="이전 뉴스 (↑)"
        @click="emit('prevToon')"
      >
        <ChevronUp :stroke-width="1.75" class="w-5 h-5" />
      </button>
      <span class="font-mono-num text-[11.5px] font-semibold text-[#6E6C64] dark:text-[#8E8C84]">
        {{ toonIndex + 1 }}/{{ totalToons }}
      </span>
      <button
        type="button"
        class="w-10 h-10 rounded-md border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717] dark:hover:border-[#8E8C84] flex items-center justify-center transition-colors"
        aria-label="다음 뉴스툰"
        title="다음 뉴스 (↓)"
        @click="emit('nextToon')"
      >
        <ChevronDown :stroke-width="1.75" class="w-5 h-5" />
      </button>
    </div>
  </div>
</template>
