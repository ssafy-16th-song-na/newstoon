<script setup>
import { computed, nextTick, ref, watch } from "vue";
import {
  AlertCircle,
  ArrowUpRight,
  CheckCircle2,
  ExternalLink,
  MessageSquare,
  RefreshCw,
  RotateCcw,
  Send,
  SlidersHorizontal,
  Trash2,
  X,
} from "lucide-vue-next";
import { CHARACTER_STYLES } from "../data/mockToons.js";

const props = defineProps({
  toon: { type: Object, required: true },
  activeCuts: { type: Array, required: true },
  activeCutIndex: { type: Number, required: true },
  activeTab: { type: String, required: true },
  chatMessages: { type: Array, required: true },
  isChatLoading: { type: Boolean, required: true },
  chatError: { type: String, default: null },
  lastFailedChatMessage: { type: String, default: null },
  comments: { type: Array, required: true },
  activeStyleKey: { type: String, required: true },
  activeVariant: { type: Object, default: undefined },
  cachedStyleKeys: { type: Array, required: true },
  isRemixing: { type: Boolean, required: true },
  remixError: { type: String, default: null },
  canRetryRemix: { type: Boolean, required: true },
  dailyCustomCount: { type: Number, required: true },
  isMobileSheet: { type: Boolean, default: false },
});

const emit = defineEmits([
  "selectCut",
  "changeTab",
  "sendChat",
  "resetChat",
  "addComment",
  "deleteComment",
  "retryRemix",
  "selectPresetStyle",
  "runCustomRemix",
  "closeMobileSheet",
]);

const chatInput = ref("");
const commentInput = ref("");
const customPrompt = ref("");
const chatEndRef = ref(null);

watch(
  () => [props.chatMessages.length, props.isChatLoading, props.activeTab],
  async () => {
    if (props.activeTab === "chat") {
      await nextTick();
      chatEndRef.value?.scrollIntoView({ behavior: "smooth" });
    }
  }
);

function handleChatSubmit() {
  if (!chatInput.value.trim() || props.isChatLoading) return;
  emit("sendChat", chatInput.value.trim());
  chatInput.value = "";
}

function handleCommentSubmit() {
  if (!commentInput.value.trim()) return;
  emit("addComment", commentInput.value.trim());
  commentInput.value = "";
}

function handleCustomSubmit() {
  if (!customPrompt.value.trim() || props.isRemixing) return;
  emit("runCustomRemix", customPrompt.value.trim());
}

const totalComments = computed(
  () => props.toon.commentsCount + props.comments.filter((c) => c.isMine).length
);

const tabs = computed(() => [
  { id: "chat", label: "AI 기사질문" },
  { id: "detail", label: "원문·대본" },
  { id: "comments", label: "댓글", count: totalComments.value },
  { id: "custom", label: "화풍 변경" },
]);
</script>

<template>
  <div
    :class="[
      'flex flex-col h-full bg-[#FFFFFF] dark:bg-[#1A1917] text-[#171717] dark:text-[#EDEDEA]',
      isMobileSheet
        ? 'rounded-t-lg border-t border-[#DDD9CE] dark:border-[#2E2D29]'
        : 'border-l border-[#E2DFD6] dark:border-[#2A2926]',
    ]"
  >
    <!-- Mobile Sheet Handle -->
    <div
      v-if="isMobileSheet"
      class="pt-2.5 pb-1 px-4 flex items-center justify-between shrink-0"
    >
      <div class="w-8" />
      <div class="w-9 h-1 rounded bg-[#D5D2C8] dark:bg-[#3A3934]" />
      <button
        type="button"
        class="w-8 h-8 rounded-md flex items-center justify-center text-[#575650] hover:bg-[#F2F0E9] dark:hover:bg-[#262522]"
        aria-label="패널 닫기"
        @click="emit('closeMobileSheet')"
      >
        <X :stroke-width="1.75" class="w-4 h-4" />
      </button>
    </div>

    <!-- Editorial Underline Tab Bar -->
    <div class="px-3 border-b border-[#E2DFD6] dark:border-[#2A2926] shrink-0">
      <div class="grid grid-cols-4 gap-0.5" role="tablist">
        <button
          v-for="tab in tabs"
          :key="tab.id"
          type="button"
          role="tab"
          :aria-selected="activeTab === tab.id"
          :class="[
            'relative py-3.5 px-0.5 text-[12px] transition-colors whitespace-nowrap flex items-center justify-center gap-1',
            activeTab === tab.id
              ? 'font-bold text-[#171717] dark:text-[#EDEDEA]'
              : 'font-medium text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
          ]"
          @click="emit('changeTab', tab.id)"
        >
          <span class="truncate">{{ tab.label }}</span>
          <span
            v-if="tab.count !== undefined"
            class="font-mono-num text-[11px] text-[#7A7870] dark:text-[#8E8C84]"
          >
            {{ tab.count }}
          </span>
          <span
            v-if="activeTab === tab.id"
            class="absolute bottom-0 left-1 right-1 h-[2px] bg-[#D9381E]"
            aria-hidden="true"
          />
        </button>
      </div>
    </div>

    <!-- Tab Content Body -->
    <div class="flex-1 min-h-0 overflow-y-auto scrollbar-thin p-4 space-y-5">
      <!-- TAB 1: 기사 요약 & 문맥 질문 -->
      <template v-if="activeTab === 'chat'">
        <!-- Editorial 3-Line Brief -->
        <section class="space-y-2.5 pb-4 border-b border-[#E8E5DC] dark:border-[#2A2926]">
          <div class="flex items-center justify-between gap-2 text-[12px]">
            <span class="font-bold text-[#171717] dark:text-[#EDEDEA]">
              {{ toon.aiSummaryTitle }}
            </span>
            <span
              v-if="toon.factCheckVerified"
              class="inline-flex items-center gap-1 text-[11.5px] font-semibold text-[#1F6E43] dark:text-[#5AB37D]"
            >
              <CheckCircle2 :stroke-width="1.75" class="w-3.5 h-3.5" />
              <span>출처 확인됨</span>
            </span>
          </div>

          <ol class="space-y-2 text-[13px] text-[#2E2D2A] dark:text-[#D7D5CE] leading-relaxed">
            <li
              v-for="(point, idx) in toon.aiSummaryPoints"
              :key="point"
              class="flex items-start gap-2.5"
            >
              <span class="font-mono-num text-[11.5px] font-bold text-[#D9381E] mt-0.5 shrink-0">
                0{{ idx + 1 }}
              </span>
              <span>{{ point }}</span>
            </li>
          </ol>

          <div
            class="pt-1 flex items-center justify-between text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]"
          >
            <span>{{ toon.sourceName }} · {{ toon.licenseType }}</span>
            <a
              :href="toon.sourceUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="inline-flex items-center gap-0.5 font-semibold text-[#171717] dark:text-[#EDEDEA] hover:text-[#D9381E] transition-colors"
            >
              <span>원문</span>
              <ArrowUpRight :stroke-width="1.75" class="w-3.5 h-3.5" />
            </a>
          </div>
        </section>

        <!-- Context Q&A Thread -->
        <section class="space-y-3 flex flex-col">
          <div class="flex items-center justify-between">
            <div class="flex items-center gap-2">
              <MessageSquare :stroke-width="1.75" class="w-4 h-4 text-[#171717] dark:text-[#EDEDEA]" />
              <h2 class="text-[13.5px] font-bold text-[#171717] dark:text-[#EDEDEA]">
                기사 내용 바로 묻기
              </h2>
            </div>
            <button
              type="button"
              class="inline-flex items-center gap-1 px-2 py-1 rounded-md text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] hover:bg-[#F2F0E9] dark:hover:bg-[#262522] hover:text-[#171717] dark:hover:text-[#EDEDEA] transition-colors"
              title="대화 초기화"
              @click="emit('resetChat')"
            >
              <RotateCcw :stroke-width="1.75" class="w-3.5 h-3.5" />
              <span>초기화</span>
            </button>
          </div>

          <div
            class="rounded-lg border border-[#E2DFD6] dark:border-[#2E2D29] bg-[#FAF9F6] dark:bg-[#161513] overflow-hidden flex flex-col"
          >
            <div class="p-3.5 space-y-3 max-h-[300px] overflow-y-auto scrollbar-thin">
              <div v-for="msg in chatMessages" :key="msg.id" class="flex items-start gap-2.5">
                <span
                  :class="[
                    'w-5 h-5 rounded text-[11px] font-mono-num font-bold flex items-center justify-center shrink-0 mt-0.5',
                    msg.role === 'user'
                      ? 'bg-[#171717] text-[#F6F5F0] dark:bg-[#EDEDEA] dark:text-[#141413]'
                      : 'bg-[#D9381E] text-white',
                  ]"
                >
                  {{ msg.role === "user" ? "Q" : "A" }}
                </span>
                <div
                  :class="[
                    'flex-1 rounded-md px-3 py-2 text-[13px] leading-relaxed whitespace-pre-line',
                    msg.role === 'user'
                      ? 'bg-[#FFFFFF] dark:bg-[#22211E] border border-[#E5E2D9] dark:border-[#302F2B] text-[#171717] dark:text-[#EDEDEA]'
                      : 'bg-[#F2F0E9] dark:bg-[#262522] text-[#222220] dark:text-[#E2E0D8]',
                  ]"
                >
                  {{ msg.text }}
                </div>
              </div>

              <!-- Skeleton Loading State -->
              <div v-if="isChatLoading" class="flex items-start gap-2.5 animate-pulse">
                <span class="w-5 h-5 rounded bg-[#D9381E]/40 shrink-0 mt-0.5" />
                <div class="flex-1 rounded-md bg-[#EFECE4] dark:bg-[#262522] p-3 space-y-2">
                  <div class="h-3 w-4/5 rounded bg-[#DDD9CE] dark:bg-[#35342F]" />
                  <div class="h-3 w-3/5 rounded bg-[#DDD9CE] dark:bg-[#35342F]" />
                </div>
              </div>

              <!-- Actionable Error Recovery State -->
              <div
                v-if="chatError"
                class="rounded-md border border-[#D9381E]/40 bg-[#D9381E]/5 p-3 space-y-2"
              >
                <div class="flex items-start gap-2 text-[12px] text-[#B82D16] dark:text-[#F07A65]">
                  <AlertCircle :stroke-width="1.75" class="w-4 h-4 shrink-0 mt-0.5" />
                  <span>{{ chatError }}</span>
                </div>
                <button
                  v-if="lastFailedChatMessage"
                  type="button"
                  class="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-[11.5px] font-semibold"
                  @click="emit('sendChat', lastFailedChatMessage)"
                >
                  <RefreshCw :stroke-width="1.75" class="w-3 h-3" />
                  <span>같은 질문 다시 시도</span>
                </button>
              </div>
              <div ref="chatEndRef" />
            </div>

            <!-- Suggested Follow-up Questions -->
            <div class="px-3.5 pb-2.5 flex flex-wrap gap-1.5">
              <button
                v-for="q in toon.quickQuestions"
                :key="q"
                type="button"
                :disabled="isChatLoading"
                class="px-2.5 py-1 rounded-md text-[11.5px] font-medium bg-[#FFFFFF] dark:bg-[#201F1C] text-[#464540] dark:text-[#C5C3BB] border border-[#DDD9CE] dark:border-[#32312C] hover:border-[#171717] dark:hover:border-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA] transition-colors disabled:opacity-50"
                @click="emit('sendChat', q)"
              >
                {{ q }}
              </button>
            </div>

            <!-- Question Composer -->
            <form
              class="p-2.5 border-t border-[#E5E2D9] dark:border-[#2A2926] bg-[#FFFFFF] dark:bg-[#1A1917] flex items-center gap-2"
              @submit.prevent="handleChatSubmit"
            >
              <input
                v-model="chatInput"
                type="text"
                placeholder="기사 속 조건이나 용어를 물어보세요..."
                class="flex-1 bg-[#F6F5F0] dark:bg-[#242320] text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] text-[13px] px-3 py-2 rounded-md border border-transparent focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none"
              />
              <button
                type="submit"
                :disabled="!chatInput.trim() || isChatLoading"
                class="w-9 h-9 rounded-md bg-[#171717] dark:bg-[#EDEDEA] hover:bg-[#D9381E] dark:hover:bg-[#D9381E] dark:hover:text-white disabled:bg-[#DDD9CE] dark:disabled:bg-[#2E2D29] text-[#F6F5F0] dark:text-[#141413] flex items-center justify-center transition-colors shrink-0"
                aria-label="질문 보내기"
              >
                <Send :stroke-width="1.75" class="w-4 h-4" />
              </button>
            </form>
          </div>
        </section>
      </template>

      <!-- TAB 2: 기사 원문 · 4컷 대본 -->
      <div v-else-if="activeTab === 'detail'" class="space-y-5">
        <div class="space-y-2">
          <div class="flex items-center gap-2 text-[12px] text-[#6E6C64] dark:text-[#8E8C84]">
            <span class="font-bold text-[#D9381E]">{{ toon.categoryLabel }}</span>
            <span aria-hidden="true">·</span>
            <span class="font-mono-num">{{ toon.publishedAt }}</span>
            <span aria-hidden="true">·</span>
            <span class="font-mono-num">조회 {{ toon.viewsCount.toLocaleString() }}</span>
          </div>
          <h2 class="font-editorial text-[17px] font-bold leading-snug text-[#171717] dark:text-[#EDEDEA]">
            {{ toon.title }}
          </h2>
          <p class="text-[13.5px] text-[#3F3E39] dark:text-[#C5C3BB] leading-[1.7]">
            {{ toon.fullArticleContext }}
          </p>
        </div>

        <div
          class="rounded-lg border border-[#E2DFD6] dark:border-[#2E2D29] bg-[#FAF9F6] dark:bg-[#201F1C] p-3.5 flex items-center justify-between gap-3"
        >
          <div class="space-y-0.5 min-w-0">
            <p class="text-[13px] font-bold text-[#171717] dark:text-[#EDEDEA] truncate">
              {{ toon.sourceName }}
            </p>
            <p class="text-[11.5px] text-[#1F6E43] dark:text-[#5AB37D] font-medium">
              {{ toon.licenseType }} · 원문 출처 확인
            </p>
          </div>
          <a
            :href="toon.sourceUrl"
            target="_blank"
            rel="noopener noreferrer"
            class="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-[12px] font-semibold hover:bg-[#D9381E] dark:hover:bg-[#D9381E] dark:hover:text-white transition-colors whitespace-nowrap shrink-0"
          >
            <span>원문 보기</span>
            <ExternalLink :stroke-width="1.75" class="w-3.5 h-3.5" />
          </a>
        </div>

        <!-- 4-Cut Transcript -->
        <div class="space-y-2.5">
          <h3 class="text-[13px] font-bold text-[#171717] dark:text-[#EDEDEA]">
            4컷 만화 대본
          </h3>
          <div class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926] border-y border-[#E8E5DC] dark:border-[#2A2926]">
            <button
              v-for="(cut, idx) in activeCuts"
              :key="cut.cutOrder"
              type="button"
              :class="[
                'w-full text-left py-3 px-2 transition-colors',
                idx === activeCutIndex
                  ? 'bg-[#F6F5F0] dark:bg-[#242320]'
                  : 'hover:bg-[#FAF9F6] dark:hover:bg-[#201F1C]',
              ]"
              @click="emit('selectCut', idx)"
            >
              <div class="flex items-center justify-between text-[11.5px] mb-1">
                <span class="font-mono-num font-bold text-[#D9381E]">
                  0{{ cut.cutOrder }} · {{ cut.sceneBanner }}
                </span>
                <span
                  v-if="idx === activeCutIndex"
                  class="text-[11px] font-bold text-[#171717] dark:text-[#EDEDEA]"
                >
                  보는 중
                </span>
              </div>
              <p class="text-[13px] text-[#171717] dark:text-[#EDEDEA] leading-snug">
                <strong class="font-semibold">{{ cut.speakerName }}:</strong>
                {{ " " + cut.primaryDialogue }}
              </p>
              <p
                v-if="cut.secondaryDialogue"
                class="text-[12.5px] text-[#575650] dark:text-[#A4A29A] mt-0.5 leading-snug"
              >
                <strong class="font-medium">{{ cut.secondarySpeaker }}:</strong>
                {{ " " + cut.secondaryDialogue }}
              </p>
            </button>
          </div>
        </div>
      </div>

      <!-- TAB 3: 독자 댓글 -->
      <div v-else-if="activeTab === 'comments'" class="flex flex-col space-y-4">
        <form class="space-y-2" @submit.prevent="handleCommentSubmit">
          <textarea
            v-model="commentInput"
            rows="2"
            maxlength="300"
            placeholder="기사를 읽고 든 생각을 한 줄로 남겨보세요 (최대 300자)"
            class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#201F1C] px-3 py-2.5 text-[13px] text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none resize-none"
          />
          <div class="flex items-center justify-between">
            <span class="font-mono-num text-[11px] text-[#7A7870] dark:text-[#8E8C84]">
              {{ commentInput.length }} / 300자
            </span>
            <button
              type="submit"
              :disabled="!commentInput.trim()"
              class="px-3.5 py-1.5 rounded-md bg-[#171717] dark:bg-[#EDEDEA] hover:bg-[#D9381E] dark:hover:bg-[#D9381E] dark:hover:text-white disabled:bg-[#DDD9CE] dark:disabled:bg-[#2E2D29] text-[#F6F5F0] dark:text-[#141413] text-[12px] font-bold transition-colors"
            >
              댓글 남기기
            </button>
          </div>
        </form>

        <div
          v-if="comments.length === 0"
          class="rounded-lg border border-dashed border-[#D5D2C8] dark:border-[#363530] p-8 text-center space-y-1"
        >
          <p class="text-[13.5px] font-bold text-[#171717] dark:text-[#EDEDEA]">
            아직 남겨진 댓글이 없습니다
          </p>
          <p class="text-[12px] text-[#6E6C64] dark:text-[#8E8C84]">
            이 기사에 대한 첫 번째 의견을 적어보세요.
          </p>
        </div>
        <div v-else class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926]">
          <div v-for="c in comments" :key="c.id" class="py-3 space-y-1.5">
            <div class="flex items-center justify-between text-[12px]">
              <div class="flex items-center gap-2">
                <span class="font-bold text-[#171717] dark:text-[#EDEDEA]">
                  {{ c.author }}
                </span>
                <span class="text-[#9A9890]" aria-hidden="true">·</span>
                <span class="text-[11.5px] text-[#7A7870] dark:text-[#8E8C84]">
                  {{ c.createdAt }}
                </span>
              </div>
              <button
                v-if="c.isMine"
                type="button"
                class="text-[#8E8C84] hover:text-[#D9381E] transition-colors p-1"
                aria-label="내 댓글 삭제"
                @click="emit('deleteComment', c.id)"
              >
                <Trash2 :stroke-width="1.75" class="w-3.5 h-3.5" />
              </button>
            </div>
            <p class="text-[13px] text-[#2E2D2A] dark:text-[#D7D5CE] leading-relaxed">
              {{ c.content }}
            </p>
          </div>
        </div>
      </div>

      <!-- TAB 4: 화풍 · 말투 변경 -->
      <div v-else-if="activeTab === 'custom'" class="space-y-5">
        <section class="space-y-3">
          <div class="flex items-center justify-between">
            <h2
              class="text-[14px] font-bold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-1.5"
            >
              <SlidersHorizontal :stroke-width="1.75" class="w-4 h-4 text-[#D9381E]" />
              <span>화풍과 말투 바꾸기</span>
            </h2>
            <span class="font-mono-num text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
              직접 입력 {{ dailyCustomCount }}/3회
            </span>
          </div>
          <p class="text-[12.5px] text-[#575650] dark:text-[#A4A29A] leading-relaxed">
            같은 기사도 원하는 캐릭터 말투로 각색해 읽을 수 있습니다. 프리셋은 한 번 생성되면 바로
            전환됩니다.
          </p>

          <div class="grid grid-cols-2 gap-2">
            <button
              v-for="preset in CHARACTER_STYLES"
              :key="preset.key"
              type="button"
              :disabled="isRemixing"
              :class="[
                'text-left rounded-md p-3 border transition-colors disabled:opacity-60',
                activeStyleKey === preset.key
                  ? 'border-[#D9381E] bg-[#D9381E]/5'
                  : 'border-[#E2DFD6] dark:border-[#2E2D29] bg-[#FAF9F6] dark:bg-[#201F1C] hover:border-[#171717] dark:hover:border-[#8E8C84]',
              ]"
              @click="emit('selectPresetStyle', preset.key)"
            >
              <div class="flex items-center justify-between mb-1">
                <span class="text-[12.5px] font-bold text-[#171717] dark:text-[#EDEDEA] truncate">
                  {{ preset.displayName }}
                </span>
              </div>
              <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] line-clamp-1">
                {{ preset.subtitle }}
              </p>
              <p class="mt-2 text-[10.5px] font-semibold text-[#7A7870] dark:text-[#8E8C84]">
                {{
                  activeStyleKey === preset.key
                    ? "현재 적용 중"
                    : preset.key === "EDITORIAL" || cachedStyleKeys.includes(preset.key)
                    ? "바로 전환"
                    : "새로 각색"
                }}
              </p>
            </button>
          </div>

          <!-- Direct Custom Character Input -->
          <form
            class="rounded-lg border border-[#E2DFD6] dark:border-[#2E2D29] bg-[#FAF9F6] dark:bg-[#201F1C] p-3.5 space-y-2.5"
            @submit.prevent="handleCustomSubmit"
          >
            <label class="block text-[12.5px] font-bold text-[#171717] dark:text-[#EDEDEA]">
              원하는 화자 직접 입력하기
            </label>
            <div class="flex gap-2">
              <input
                v-model="customPrompt"
                type="text"
                placeholder="예: 안경 쓴 고양이 기자, 사극 말투 선비"
                maxlength="60"
                class="flex-1 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1A1917] px-3 py-2 text-[12.5px] text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none"
              />
              <button
                type="submit"
                :disabled="!customPrompt.trim() || isRemixing || dailyCustomCount >= 3"
                class="px-3.5 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] hover:bg-[#D9381E] dark:hover:bg-[#D9381E] dark:hover:text-white disabled:bg-[#DDD9CE] dark:disabled:bg-[#2E2D29] text-[#F6F5F0] dark:text-[#141413] text-[12px] font-bold transition-colors whitespace-nowrap shrink-0"
              >
                {{ isRemixing ? "각색 중..." : "적용" }}
              </button>
            </div>

            <p
              v-if="activeVariant"
              class="text-[11.5px] text-[#1F6E43] dark:text-[#5AB37D] leading-snug"
            >
              적용된 스타일 가이드: {{ activeVariant.styleDnaNote }}
            </p>

            <div
              v-if="remixError"
              class="rounded-md border border-[#D9381E]/40 bg-[#D9381E]/5 p-2.5 space-y-2"
            >
              <div class="flex items-start gap-1.5 text-[12px] text-[#B82D16] dark:text-[#F07A65]">
                <AlertCircle :stroke-width="1.75" class="w-4 h-4 shrink-0 mt-0.5" />
                <span>{{ remixError }}</span>
              </div>
              <button
                v-if="canRetryRemix"
                type="button"
                class="inline-flex items-center gap-1 px-2.5 py-1 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-[11px] font-semibold"
                @click="emit('retryRemix')"
              >
                <RefreshCw :stroke-width="1.75" class="w-3 h-3" />
                <span>다시 시도</span>
              </button>
            </div>
          </form>
        </section>
      </div>
    </div>
  </div>
</template>
