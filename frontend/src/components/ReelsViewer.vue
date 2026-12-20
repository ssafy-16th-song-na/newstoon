<script setup>
import { computed, ref, watch } from "vue";
import { voteTotals } from "../readerPoll.js";
import {
  ArrowUpRight,
  ChevronLeft,
  ChevronRight,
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

const currentCut = computed(() => props.cuts[props.activeCutIndex] ?? props.cuts[0]);
const totals = computed(() => voteTotals(props.poll, props.userVote));

function cutFill(idx) {
  if (props.cover) return 0;
  if (props.ending || idx < props.activeCutIndex) return 100;
  if (idx === props.activeCutIndex) {
    return props.viewMode === "reels" && props.isPlaying ? progress.value : 100;
  }
  return 0;
}
</script>

<template>
  <div class="reader-space flex size-full items-center justify-center p-3">
    <article class="reader-frame grid h-full overflow-hidden rounded-lg border border-[#DDD9CE] bg-white dark:border-[#2E2D29] dark:bg-[#1C1B19]">
      <div ref="stage" class="relative min-h-0 min-w-0 bg-[#F6F5F0] dark:bg-[#191816]">
        <button v-if="cover" type="button" @click="emit('nextCut')" aria-label="표지에서 첫 컷 보기"
          class="block size-full cursor-pointer focus-visible:outline-2 focus-visible:-outline-offset-2">
          <img v-if="toon.thumbnailUrl" :src="toon.thumbnailUrl" :alt="toon.title" class="size-full object-contain" />
          <span v-else class="font-bold">{{ toon.title }}</span>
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
          <div class="flex flex-wrap justify-between text-sm font-semibold">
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
          @select-cut="(idx) => emit('selectCut', idx)"
          @previous-cut="emit('previousCut')"
          @next-cut="emit('nextCut')"
        />
      </div>
      <div class="flex min-h-0 min-w-0 flex-col">
        <header class="shrink-0 px-4 pt-3">
          <div class="flex items-center justify-between gap-2 text-xs font-bold">
            <span class="text-[#C6351C] dark:text-orange-300">{{ toon.categoryLabel }}</span>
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
          <div class="grid grid-cols-4 gap-1.5" role="group" aria-label="4컷 진행 상태">
            <button
              v-for="(c, idx) in cuts"
              :key="c.cutOrder"
              type="button"
              :aria-label="`${c.cutOrder}컷으로 이동`"
              :aria-current="!cover && !ending && idx === activeCutIndex ? 'step' : undefined"
              class="group h-6 py-2.5 cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#D9381E]"
              @click="emit('selectCut', idx)"
            >
              <span class="block h-full overflow-hidden rounded bg-[#E6E3DA] dark:bg-[#2F2E2A]">
                <span class="block h-full bg-[#171717] group-aria-[current=step]:bg-[#D9381E] transition-[width] duration-75 ease-linear motion-reduce:transition-none dark:bg-[#EDEDEA] dark:group-aria-[current=step]:bg-orange-300"
                  :style="{ width: `${cutFill(idx)}%` }" />
              </span>
            </button>
          </div>
        </header>

        <div :key="[toon.id, viewMode, cover, ending, activeCutIndex].join(':')"
          class="scrollbar-thin flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto px-4 pb-2 break-keep [overflow-wrap:anywhere]">
          <div>
            <h1 class="reader-title text-balance font-bold leading-snug tracking-tight">{{ toon.title }}</h1>
            <div class="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-[11.5px]">
              <a :href="toon.sourceUrl" target="_blank" rel="noopener noreferrer"
                class="inline-flex items-center gap-0.5 font-semibold hover:underline">
                <span>[1] {{ toon.sourceName }} 원문</span>
                <ArrowUpRight class="size-3.5 shrink-0" />
              </a>
              <span class="inline-flex items-center gap-1 text-[#1F6E43] dark:text-[#5AB37D]">
                <ShieldCheck class="size-3.5 shrink-0" />{{ toon.licenseType }}
              </span>
            </div>
          </div>

          <div v-if="cover" class="my-auto space-y-4">
            <p class="text-sm leading-relaxed text-stone-600 dark:text-stone-300">{{ toon.subtitle }}</p>
            <button type="button" class="flex items-center gap-2 rounded-md bg-stone-900 px-4 py-2.5 text-sm font-bold text-white dark:bg-stone-100 dark:text-stone-900"
              @click="emit('nextCut')">첫 컷 보기 <ChevronRight class="size-4" /></button>
          </div>
          <div v-else-if="viewMode === 'grid'" class="my-auto">
            <p class="mb-1 text-xs text-stone-600 dark:text-stone-300">← → 이동 · Enter로 한 컷 보기</p>
            <button v-for="(cut, i) in cuts" :key="cut.cutOrder" type="button"
              :class="['flex w-full items-baseline gap-2 rounded px-1.5 py-1 text-left text-[13px] leading-5 hover:underline',
                i === activeCutIndex && 'bg-[#F6F5F0] dark:bg-stone-800']"
              @click="emit('selectCut', i)">
              <strong class="shrink-0 font-mono-num text-[#C6351C] dark:text-orange-300">0{{ cut.cutOrder }}</strong>
              <span>{{ cut.primaryDialogue }}</span>
            </button>
          </div>
          <div v-else-if="!ending" :key="currentCut.cutOrder" class="my-auto space-y-3" tabindex="0" data-caption aria-label="컷 대사">
            <p class="text-[13px] leading-relaxed text-stone-600 dark:text-stone-300">{{ currentCut.sceneBanner }}</p>
            <p class="reader-dialogue w-fit rounded-2xl rounded-bl-sm border-2 border-stone-900 bg-white px-3 py-2 text-stone-950">
              <strong v-if="currentCut.speakerName" class="block text-xs">{{ currentCut.speakerName }}</strong>
              {{ currentCut.primaryDialogue }}
            </p>
            <p v-if="currentCut.secondaryDialogue" class="reader-dialogue ml-auto w-fit rounded-2xl rounded-br-sm border-2 border-stone-900 bg-amber-50 px-3 py-2 text-stone-950">
              <strong v-if="currentCut.secondarySpeaker" class="block text-xs">{{ currentCut.secondarySpeaker }}</strong>
              {{ currentCut.secondaryDialogue }}
            </p>
          </div>

          <div class="mt-auto space-y-2">
            <button v-if="!ending && (viewMode === 'grid' || activeCutIndex === 3)" type="button"
              class="text-xs font-semibold hover:underline" @click="emit('showEnding')">마무리와 출처 →</button>
            <button v-if="voteFailed" type="button" class="text-xs underline" @click="emit('vote')">
              투표 다시 불러오기 {{ userVote ? '(마지막 선택 ' + userVote + ')' : '' }}
            </button>
            <div v-else-if="poll"
              class="rounded-md bg-[#F6F5F0] dark:bg-[#23221F] border border-[#E5E2D9] dark:border-[#302F2B] p-2.5 space-y-2"
            >
              <div class="flex items-center justify-between gap-2 text-[12px]">
                <span class="font-bold text-[#171717] dark:text-[#EDEDEA]">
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
                    'flex flex-col items-center justify-center px-1 py-1 rounded-md text-[12px] font-semibold border transition-colors',
                    userVote === 'A'
                      ? 'border-[#D9381E] bg-[#D9381E] text-white'
                      : 'border-[#DDD9CE] dark:border-[#363530] bg-[#FFFFFF] dark:bg-[#1A1917] text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717] dark:hover:border-[#8E8C84]',
                  ]"
                  :aria-pressed="userVote === 'A'" :disabled="voteBusy"
                  @click="emit('vote', 'A')"
                >
                  <span>{{ poll.optionALabel }}</span>
                  <span class="font-mono-num text-[11px]">{{ totals.pctA }}%</span>
                </button>
                <button
                  type="button"
                  :class="[
                    'flex flex-col items-center justify-center px-1 py-1 rounded-md text-[12px] font-semibold border transition-colors',
                    userVote === 'B'
                      ? 'border-[#171717] bg-[#171717] text-[#F6F5F0] dark:border-[#EDEDEA] dark:bg-[#EDEDEA] dark:text-[#141413]'
                      : 'border-[#DDD9CE] dark:border-[#363530] bg-[#FFFFFF] dark:bg-[#1A1917] text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717] dark:hover:border-[#8E8C84]',
                  ]"
                  :aria-pressed="userVote === 'B'" :disabled="voteBusy"
                  @click="emit('vote', 'B')"
                >
                  <span>{{ poll.optionBLabel }}</span>
                  <span class="font-mono-num text-[11px]">{{ totals.pctB }}%</span>
                </button>
              </div>
            </div>
          </div>
        </div>
        <div
          class="px-2 py-1 border-y border-[#E8E5DC] dark:border-[#2A2926] bg-[#FAF9F6] dark:bg-[#181715] flex flex-wrap items-center justify-between gap-1 shrink-0"
        >
          <div class="flex items-center gap-1">
            <button
              type="button"
              :class="[
                'h-9 px-1.5 rounded-md flex items-center gap-1.5 text-[12px] font-semibold transition-colors',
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
              class="h-9 px-1.5 rounded-md flex items-center gap-1.5 text-[12px] font-semibold text-[#464540] dark:text-[#B5B3AB] hover:bg-[#EFECE4] dark:hover:bg-[#252420] transition-colors"
              aria-label="댓글 보기"
              @click="emit('openPanelTab', 'comments')"
            >
              <MessageSquare :stroke-width="1.75" class="w-4 h-4" />
              <span class="font-mono-num">{{ commentsCount }}</span>
            </button>

            <button
              type="button"
              :class="[
                'h-9 px-1.5 rounded-md flex items-center gap-1.5 text-[12px] font-semibold transition-colors',
                isBookmarked
                  ? 'bg-[#171717] text-[#F6F5F0] dark:bg-[#EDEDEA] dark:text-[#141413]'
                  : 'text-[#464540] dark:text-[#B5B3AB] hover:bg-[#EFECE4] dark:hover:bg-[#252420]',
              ]"
              :title="toon.unavailable ? '다시 확인' : isBookmarked ? '저장됨' : '저장'" aria-label="저장함에 보관"
              :aria-pressed="isBookmarked"
              :disabled="toon.busy"
              @click="emit('toggleBookmark')"
            >
              <Bookmark
                :stroke-width="1.75"
                :class="['w-4 h-4', isBookmarked ? 'fill-current' : '']"
              />
            </button>
          </div>

          <div class="flex items-center gap-1">
            <!-- Style Switch Trigger -->
            <button
              type="button"
              aria-label="화풍 변경 패널 열기" :title="customStyleLabel || stylePreset.displayName"
              :class="[
                'h-9 px-1.5 rounded-md flex items-center gap-1.5 text-[12px] font-semibold border transition-colors whitespace-nowrap',
                customStyleLabel
                  ? 'border-[#D9381E] text-[#D9381E] bg-[#D9381E]/5'
                  : 'border-[#E2DFD6] dark:border-[#32312C] text-[#464540] dark:text-[#B5B3AB] hover:border-[#171717] dark:hover:border-[#8E8C84]',
              ]"
              @click="emit('openPanelTab', 'custom')"
            >
              <SlidersHorizontal :stroke-width="1.75" class="size-4" />
              <span class="style-name max-w-14 truncate">{{ isRemixing ? "전환 중…" : customStyleLabel || stylePreset.shortLabel }}</span>
            </button>

            <!-- 좁은 화면에서는 별도 질문 패널을 연다. -->
            <button
              type="button"
              class="lg:hidden h-9 px-1.5 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-[12px] font-bold whitespace-nowrap"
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
          </div>
        </div>
        <div class="flex shrink-0 items-center justify-between gap-1 px-2 py-1 text-xs">
          <div class="flex items-center gap-1">
            <button v-if="viewMode === 'reels' && !cover" type="button" aria-label="이전 장면" class="p-1.5"
              @click="emit('previousCut')"><ChevronLeft class="size-4" /></button>
            <span class="font-semibold">
              {{ cover ? "표지" : ending ? "마무리" : viewMode === "grid" ? "모아보기" : `${activeCutIndex + 1} / ${cuts.length}컷` }}
            </span>
            <button v-if="viewMode === 'reels' && !ending" type="button" aria-label="다음 장면" class="p-1.5"
              @click="emit('nextCut')"><ChevronRight class="size-4" /></button>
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
          <div class="flex items-center gap-1">
            <button
              type="button"
              class="rounded p-1.5 hover:bg-stone-100 dark:hover:bg-stone-700"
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
              class="rounded p-1.5 hover:bg-stone-100 dark:hover:bg-stone-700"
              aria-label="다음 뉴스툰"
              title="다음 뉴스 (↓)"
              @click="emit('nextToon')"
            >
              <ChevronDown :stroke-width="1.75" class="w-5 h-5" />
            </button>
          </div>
        </div>
      </div>
    </article>
  </div>
</template>

<style scoped>
.reader-space {
  container-type: size;
}

/* 양쪽 패널을 제외한 실제 가용 높이에서 9:16 원화 너비를 구한다. */
.reader-frame {
  width: min(100%, 56.25cqh + clamp(18rem, 36cqw, 24rem));
  grid-template-columns: min(56.25cqh, 100% - 17rem) minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr);
}

.reader-title {
  font-size: clamp(18px, 2.5cqw, 24px);
}

.reader-dialogue {
  font-size: clamp(15px, 1.6cqw, 19px);
  line-height: 1.6;
}

@container (width < 54rem) {
  .style-name {
    display: none;
  }
}

@container (width < 32rem) {
  .reader-frame {
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: clamp(30cqh, 100% - 19rem, 50cqh) minmax(0, 1fr);
  }
}
</style>
