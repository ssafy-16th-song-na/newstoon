<script setup>
import { computed, ref, watch } from "vue";
import { voteTotals } from "../readerPoll.js";
import {
  ArrowLeft, Bookmark, ChevronDown, ChevronLeft, ChevronRight, ChevronUp, Grid2x2, Heart,
  List, MessageCircle, MessagesSquare, Newspaper, Palette, Pause, Play, RotateCcw, Share2, Sparkles, SquarePlay,
} from "lucide-vue-next";
import { createPlaybackClock, createWheelStep, motionReduced, playbackDelay, playbackSpeeds } from "../reelNavigation.js";
import ArticleSource from "./ArticleSource.vue";
import ComicPanelStage from "./ComicPanelStage.vue";
import { useViewExposure } from "../viewExposure.js";

const props = defineProps({
  toon: { type: Object, required: true },
  events: { type: Object, default: null },
  cover: Boolean,
  ending: Boolean,
  blocked: Boolean,
  continueAfterEnd: Boolean,
  questionCut: { type: Number, default: -1 },
  activeTab: { type: String, default: "" },
  bubbles: { type: Boolean, default: true },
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
  styleLabel: { type: String, required: true },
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
  "back", "askCut", "advance", "cancelNext", "changeSettings",
]);

const stage = ref(null);
const foreground = useViewExposure(stage, () => ({
  events: props.events, id: props.toon.id, ending: props.ending,
  cuts: props.cover ? [] : props.viewMode === "grid" ? props.cuts : [props.cuts[props.activeCutIndex]],
}));

const grid = computed(() => props.viewMode === "grid");
const highlightedCut = computed(() => grid.value && props.activeTab === "chat" && props.questionCut >= 0
  ? props.questionCut : props.activeCutIndex);
const currentCut = computed(() => props.cuts[props.activeCutIndex]);
const totals = computed(() => voteTotals(props.poll, props.userVote));
const delay = computed(() => playbackDelay(props, foreground.value));
const sceneKey = computed(() => [props.toon.id, props.cover, props.ending, props.activeCutIndex].join("-"));

const toonTransition = ref("reel-next");
let explicitToonDir = null;
function goPrevToon() {
  explicitToonDir = "reel-prev";
  toonTransition.value = "reel-prev";
  emit("prevToon");
}
function goNextToon() {
  explicitToonDir = "reel-next";
  toonTransition.value = "reel-next";
  emit("nextToon");
}
watch(() => props.toonIndex, (next, prev) => {
  if (explicitToonDir) {
    toonTransition.value = explicitToonDir;
    explicitToonDir = null;
    return;
  }
  if (prev == null || next === prev) return;
  if (prev === props.totalToons - 1 && next === 0) toonTransition.value = "reel-next";
  else if (prev === 0 && next === props.totalToons - 1) toonTransition.value = "reel-prev";
  else toonTransition.value = next > prev ? "reel-next" : "reel-prev";
});

const track = ref(null);
const clock = createPlaybackClock();
watch([sceneKey, delay, grid], ([key, ms, overview], _, onCleanup) => {
  const fraction = clock.sync(overview ? "grid" : key, ms, performance.now());
  const reduced = motionReduced();
  function paint(value) {
    const amount = reduced ? Math.floor(value * 10) / 10 : value;
    track.value?.style.setProperty("--cut-progress", String(amount));
  }
  paint(fraction);
  if (!ms) return;
  if (props.cover || props.ending) {
    const timer = setTimeout(() => emit("advance"), (1 - fraction) * ms);
    onCleanup(() => clearTimeout(timer));
    return;
  }
  // Only update the bar, without re-rendering the entire reader every frame.
  let frame;
  function tick() {
    const value = clock.progress(performance.now());
    paint(value);
    if (value >= 1) emit("advance");
    else frame = requestAnimationFrame(tick);
  }
  frame = requestAnimationFrame(tick);
  onCleanup(() => cancelAnimationFrame(frame));
}, { flush: "post" });

const actions = computed(() => [
  { id: "detail", label: "기사 핵심 요약", icon: Newspaper },
  { id: "chat", label: "AI에게 질문하기", icon: Sparkles },
  { id: "like", label: "좋아요", icon: Heart, pressed: props.isLiked, count: props.toon.likesCount },
  { id: "comments", label: "댓글", icon: MessageCircle, count: props.commentsCount },
  { id: "save", label: "저장", icon: Bookmark, pressed: props.isBookmarked },
  { id: "share", label: "공유", icon: Share2 },
  { id: "list", label: "기사 목록", icon: List },
]);

function activate(id) {
  if (id === "like") return emit("toggleLike");
  if (id === "save") return emit("toggleBookmark");
  emit("openPanelTab", props.activeTab === id ? "" : id);
}

function speed() {
  const next = (playbackSpeeds.indexOf(props.autoPlaySeconds) + 1) % playbackSpeeds.length;
  emit("changeSettings", { autoPlaySeconds: playbackSpeeds[next] });
}

const wheelStep = createWheelStep();
function onWheel(event) {
  const panel = stage.value;
  if (!panel || props.blocked || props.isRemixing || event.ctrlKey || event.metaKey) return;
  const scroll = event.target.closest("[data-caption], .finish");
  if (scroll && scroll.scrollHeight > scroll.clientHeight) {
    if (props.continueAfterEnd) emit("cancelNext");
    if (props.isPlaying) emit("togglePlay");
    return;
  }
  const direction = wheelStep(event);
  if (!direction) return;
  if (panel.contains(event.target) && !grid.value && !event.shiftKey) {
    emit(direction > 0 ? "nextCut" : "previousCut");
  } else if (props.totalToons > 1) {
    if (direction > 0) goNextToon();
    else goPrevToon();
  }
}

let start;
function startSwipe(event) {
  start = !event.target.closest("[data-caption], .finish") && event.touches.length === 1 ? event.touches[0] : null;
}
function cancelSwipe() { start = null; }
function swipe(event) {
  if (!start || event.touches.length || props.blocked || props.isRemixing) return;
  const x = start.clientX - event.changedTouches[0].clientX;
  const y = start.clientY - event.changedTouches[0].clientY;
  start = null;
  if (Math.max(Math.abs(x), Math.abs(y)) < 60) return;
  if (Math.abs(y) > Math.abs(x)) {
    if (props.totalToons > 1) {
      if (y > 0) goNextToon();
      else goPrevToon();
    }
  } else if (!grid.value) emit(x > 0 ? "nextCut" : "previousCut");
}
</script>

<template>
  <div class="reader-space" @wheel="onWheel">
    <article :class="['reader-frame', { gridview: grid }]">
      <header>
        <button class="round-action" aria-label="홈으로 돌아가기" @click="emit('back')"><ArrowLeft /></button>
        <h1 class="truncate" :title="toon.title">{{ toon.title }}</h1>
        <button class="round-action" :title="grid ? '한 컷씩 보기' : '4컷 모아보기'"
          :aria-label="grid ? '한 컷씩 보기' : '4컷 모아보기'" @click="emit('changeViewMode', grid ? 'reels' : 'grid')">
          <SquarePlay v-if="grid" /><Grid2x2 v-else />
        </button>
        <button class="round-action" :title="'화풍 변경 · ' + styleLabel"
          aria-label="화풍 변경" :aria-expanded="activeTab === 'custom'" @click="activate('custom')"><Palette /></button>
        <button class="round-action" aria-label="그림 안에 말풍선 표시" :title="bubbles ? '대사 따로 보기' : '그림 안에 말풍선 표시'"
          :aria-pressed="bubbles" @click="emit('changeSettings', { bubbles: !bubbles })"><MessagesSquare /></button>
      </header>

      <div class="reader-card-viewport">
        <Transition :name="toonTransition">
          <div :key="toon.id" class="reader-card">
        <div ref="stage" class="stage" @touchstart.passive="startSwipe" @touchend="swipe" @touchcancel="cancelSwipe">
          <button v-if="cover" class="cover" aria-label="표지에서 첫 컷 보기" @click="emit('nextCut')">
            <img :src="toon.thumbnailUrl || cuts[0]?.imageUrl" :alt="toon.title" />
            <span class="cover-text">
              <span>{{ toon.categoryLabel }} · [1] {{ toon.sourceName }}</span>
              <strong>{{ toon.title }}</strong>
              <span class="first">첫 컷 보기 <ChevronRight :size="16" /></span>
            </span>
          </button>
          <section v-else-if="ending" aria-label="마무리와 출처" class="finish scrollbar-thin"
            @pointerdown="emit('cancelNext')" @focusin="emit('cancelNext')" @scroll="emit('cancelNext')">
            <h2>한눈에 보는 핵심</h2>
            <p>{{ toon.subtitle }}</p>
            <div data-view-end><ArticleSource :toon="toon" /></div>
            <button v-if="voteFailed" class="retry" @click="emit('vote')">투표 다시 불러오기</button>
            <section v-else-if="poll" class="poll">
              <h3>{{ poll.question }}</h3>
              <p>{{ totals.total.toLocaleString() }}명 참여</p>
              <button v-for="choice of ['A', 'B']" :key="choice" :aria-pressed="userVote === choice" :disabled="voteBusy"
                @click="emit('vote', choice)">
                {{ choice === 'A' ? poll.optionALabel : poll.optionBLabel }}
                <strong>{{ choice === 'A' ? totals.pctA : totals.pctB }}%</strong>
              </button>
            </section>
          </section>
          <template v-else>
            <ComicPanelStage :key="toon.id" :cuts="cuts" :active-cut-index="highlightedCut"
              :view-mode="viewMode"
              questions @ask="emit('askCut', $event)" @select-cut="emit('selectCut', $event)"
              @previous-cut="emit('previousCut')" @next-cut="emit('nextCut')" />
            <section v-if="!grid" :key="sceneKey" class="dialogue scrollbar-thin" :class="{ bubble: bubbles }"
              data-caption tabindex="0" aria-label="컷 대사">
              <strong v-if="currentCut.speakerName">{{ currentCut.speakerName }}</strong>
              <p>{{ currentCut.primaryDialogue }}</p>
              <p v-if="currentCut.secondaryDialogue"><strong>{{ currentCut.secondarySpeaker }}</strong> {{ currentCut.secondaryDialogue }}</p>
            </section>
          </template>
          <span v-if="isRemixing" class="loading" role="status">화풍을 바꾸고 있어요</span>
        </div>

        <div v-if="!grid" ref="track" class="progress" role="group" aria-label="4컷 진행 상태">
          <button v-for="(cut, i) in cuts" :key="cut.cutOrder" :aria-label="cut.cutOrder + '컷으로 이동'"
            :aria-current="!cover && !ending && i === activeCutIndex ? 'step' : undefined" @click="emit('selectCut', i)">
            <span :class="{ filled: ending || (!cover && i < activeCutIndex) }">
              <i v-if="!cover && !ending && i === activeCutIndex" />
            </span>
          </button>
        </div>
        <footer v-if="grid">
          <span>4컷 모아보기</span>
          <button class="action-blue" @click="emit('showEnding')">마무리와 출처 <ChevronRight :size="17" /></button>
        </footer>
        <footer v-else>
          <span>{{ cover ? '표지' : ending ? '마무리' : (activeCutIndex + 1) + ' / 4컷' }}</span>
          <div class="playback">
            <button class="round-action" aria-label="이전 장면" :disabled="cover && totalToons < 2" @click="emit('previousCut')"><ChevronLeft /></button>
            <button v-if="ending" class="round-action resume" :aria-label="continueAfterEnd ? '다음 기사 자동 전환 취소' : '처음부터 다시 보기'"
              @click="continueAfterEnd ? emit('cancelNext') : emit('togglePlay')">
              <Pause v-if="continueAfterEnd" /><RotateCcw v-else />
            </button>
            <button v-else class="round-action resume" :aria-label="isPlaying ? '자동 전환 멈춤' : '자동 전환 재생'" @click="emit('togglePlay')">
              <Pause v-if="isPlaying" fill="currentColor" /><Play v-else fill="currentColor" />
            </button>
            <button class="round-action" :aria-label="ending ? '다음 기사 보기' : '다음 장면'" :disabled="ending && totalToons < 2"
              @click="emit('nextCut')"><ChevronRight /></button>
          </div>
          <button v-if="continueAfterEnd" class="speed" @click="emit('cancelNext')">자동 넘김 취소</button>
          <button v-else class="speed" title="컷 자동 넘김 속도 변경" @click="speed">{{ autoPlaySeconds }}초</button>
        </footer>
          </div>
        </Transition>
      </div>

      <aside class="rail" aria-label="릴스 도구">
        <div class="article-nav">
          <button class="round-action" aria-label="이전 뉴스툰" title="이전 뉴스툰 (↑)" :disabled="totalToons < 2" @click="goPrevToon"><ChevronUp /></button>
          <span>{{ toonIndex + 1 }} / {{ totalToons }}</span>
          <button class="round-action" aria-label="다음 뉴스툰" title="다음 뉴스툰 (↓)" :disabled="totalToons < 2" @click="goNextToon"><ChevronDown /></button>
        </div>
        <div class="reader-actions">
          <button v-for="item in actions" :key="item.id" :class="['round-action', item.id]"
            :disabled="item.pressed != null && toon.busy" :aria-pressed="item.pressed"
            :aria-expanded="item.pressed == null ? activeTab === item.id : undefined"
            :aria-label="item.label" :title="item.label + (Number.isInteger(item.count) ? ' · ' + item.count : '')"
            @click="activate(item.id)">
            <component :is="item.icon" :fill="item.pressed ? 'currentColor' : 'none'" />
          </button>
        </div>
      </aside>
    </article>
  </div>
</template>

<style scoped>
.reader-space {
  width: 100%; height: 100%; display: grid; align-items: start; justify-items: center;
  padding-top: 6px; container-type: size; background: transparent;
}
.reader-frame {
  --width: min(clamp(440px, (100cqh - 110px) * .68, 650px), 100cqw - 84px);
  display: grid; grid-template-columns: minmax(0,var(--width)) 46px; grid-template-rows: 50px minmax(0,1fr);
  grid-template-areas: "title ." "card rail"; gap: 8px 18px; height: min(100% - 10px, 1080px); max-width: 100%;
}
.reader-frame.gridview { --width: min(100cqw - 64px, 80cqh, 680px); }
header, footer, .playback, .first, .poll button { display: flex; align-items: center; }
header { grid-area: title; gap: 4px; }
h1 { flex: 1; font-size: 22px; font-weight: 780; letter-spacing: -0.015em; margin: 0 6px; }
.reader-card-viewport {
  grid-area: card; position: relative; min-height: 0; overflow: hidden; border-radius: 24px;
  box-shadow: 0 12px 36px #12243a16, 0 2px 6px #12243a0c;
}
.reader-card {
  width: 100%; height: 100%; display: flex; flex-direction: column; min-height: 0; overflow: hidden;
  border-radius: inherit; background: var(--paper);
}
.reel-next-enter-active, .reel-next-leave-active,
.reel-prev-enter-active, .reel-prev-leave-active {
  transition: transform 340ms cubic-bezier(0.22, 1, 0.36, 1), opacity 260ms ease;
  will-change: transform, opacity;
}
.reel-next-leave-active, .reel-prev-leave-active {
  position: absolute; inset: 0; pointer-events: none; z-index: 0;
}
.reel-next-enter-active, .reel-prev-enter-active {
  position: relative; z-index: 1;
}
.reel-next-enter-from { transform: translateY(100%); opacity: 0.72; }
.reel-next-leave-to { transform: translateY(-28%) scale(0.95); opacity: 0; }
.reel-prev-enter-from { transform: translateY(-100%); opacity: 0.72; }
.reel-prev-leave-to { transform: translateY(28%) scale(0.95); opacity: 0; }
.stage { flex: 1; min-height: 0; position: relative; display: flex; flex-direction: column; touch-action: pinch-zoom; }
.stage > :first-child { min-height: 0; flex: 1; }
.cover { position: relative; background: #243850; overflow: hidden; }
.cover img { width: 100%; height: 100%; object-fit: cover; }
.cover-text {
  position: absolute; left: 0; right: 0; bottom: 0; display: grid; gap: 9px; padding: 24% 7% 7%; text-align: left;
  background: linear-gradient(transparent, #0e1c31c9 40%, #0e1c31ee); color: white; font-size: 14px; font-weight: 600;
}
.cover-text strong { font-size: clamp(22px, 3.5cqh, 32px); line-height: 1.3; font-weight: 780; word-break: keep-all; overflow-wrap: anywhere; }
.first { margin-top: 5px; gap: 2px; }
.dialogue {
  flex: none; padding: 15px 21px; font-size: clamp(16px, 2.35cqh, 21px); font-weight: 660; line-height: 1.45;
  word-break: keep-all; overflow-wrap: anywhere; max-height: 38%; overflow-y: auto; overscroll-behavior: contain; touch-action: pan-y;
}
.dialogue strong { color: var(--blue); font-size: 14px; display: block; margin-bottom: 3px; }
.dialogue.bubble {
  position: absolute; bottom: 5%; left: 6%; right: 6%; background: var(--paper); border-radius: 21px;
  box-shadow: 0 6px 24px #0b1d3933; cursor: text;
}
.stage:has(.bubble)::before { content: ""; position: absolute; z-index: 1; bottom: calc(5% - 9px); left: 18%; width: 25px; height: 14px; background: var(--paper); clip-path: polygon(0 0,100% 0,0 100%); }
.loading { position: absolute; left: 50%; top: 12%; transform: translateX(-50%); padding: 9px 16px; white-space: nowrap; border-radius: 25px; background: var(--paper); color: var(--blue); }
.progress { display: flex; padding-inline: 15px; gap: 5px; }
.progress button { flex: 1; padding-block: 8px; }
.progress span { display: block; background: var(--line); border-radius: 4px; height: 4px; overflow: hidden; }
.progress .filled { background: var(--blue); }
.progress i {
  display: block; height: 100%; background: var(--blue); border-radius: inherit;
  transform-origin: left; transform: scaleX(var(--cut-progress, 0));
}
.progress button[aria-current] span { background: color-mix(in srgb, var(--blue) 15%, var(--paper)); }
footer { justify-content: space-between; gap: 4px; min-height: 54px; padding: 0 17px 10px; font-size: 14px; color: var(--secondary); font-weight: 650; }
footer > span { min-width: 60px; }
.gridview footer { padding-top: 10px; }
.resume, .resume:hover { color: white; background: #2776eb; }
.speed { min-width: 60px; max-width: 78px; font-size: 13px; padding: 7px; background: var(--soft); border-radius: 12px; }
.finish { touch-action: pan-y; overflow-y: auto; overscroll-behavior: contain; padding: clamp(14px, 3cqh, 26px); }
.finish h2 { color: var(--blue); font-weight: 750; font-size: 17px; }
.finish > p { line-height: 1.58; font-weight: 630; font-size: clamp(16px, 2.3cqh, 21px); margin-block: 10px 20px; word-break: keep-all; overflow-wrap: anywhere; }
.poll, .retry { margin-top: 20px; font-size: 15px; }
.poll h3 { font-weight: 700; }
.poll p { color: var(--muted); font-size: 13px; margin: 4px 0 8px; }
.poll button { justify-content: space-between; text-align: left; padding: 10px 14px; width: 100%; border-radius: 12px; background: var(--soft); margin-top: 6px; }
.poll button[aria-pressed=true] { color: var(--blue); background: var(--tint); outline: 1px solid; }
.rail { grid-area: rail; display: flex; flex-direction: column; justify-content: space-between; padding-block: 5px; }
.article-nav, .reader-actions { display: flex; flex-direction: column; align-items: center; gap: clamp(5px, 1.35cqh, 13px); }
.article-nav span { font-size: 12px; font-weight: 600; color: var(--muted); white-space: nowrap; }
.rail .round-action { background: var(--paper); color: var(--ink); box-shadow: var(--shadow); width: clamp(35px, 6.9cqh, 46px); height: clamp(35px, 6.9cqh, 46px); }
.rail .chat, .rail .round-action:hover { color: var(--blue); }
.rail .round-action[aria-expanded=true], .rail .save[aria-pressed=true] { background: #2476ec; color: #fff; }
.rail .like[aria-pressed=true] { color: #f04462; }
@media (max-width: 1023px) {
  .reader-space { padding-top: 0; }
  .reader-frame { height: 100%; width: min(100%, 480px); grid-template-areas: "title" "card" "rail"; grid-template-columns: minmax(0,1fr); grid-template-rows: 50px minmax(0,1fr) auto; gap: 0; padding-inline: 7px; }
  h1 { font-size: 16px; }
  .reader-card-viewport { border-radius: 18px; }
  .rail { padding: 7px 0 max(7px,env(safe-area-inset-bottom)); }
  .reader-actions { flex-direction: row; justify-content: space-evenly; gap: 2px; }
  .rail .round-action { width: clamp(37px, 10.7vw, 44px); height: clamp(37px, 10.7vw, 44px); }
  .article-nav { display: none; }
  footer { min-height: 47px; padding: 0 14px 6px; }
}
@container (height < 510px) {
  .reader-frame { height: 100%; }
  .article-nav { display: none; }
  .rail { overflow: auto; }
  .cover-text { padding: 10px; gap: 2px; }
  .dialogue { padding: 8px 12px; max-height: 55%; }
}
@media (prefers-reduced-motion: reduce) {
  .reel-next-enter-active, .reel-next-leave-active,
  .reel-prev-enter-active, .reel-prev-leave-active {
    transition-duration: 1ms;
  }
  .reel-next-enter-from, .reel-next-leave-to,
  .reel-prev-enter-from, .reel-prev-leave-to {
    transform: none;
  }
}
</style>
