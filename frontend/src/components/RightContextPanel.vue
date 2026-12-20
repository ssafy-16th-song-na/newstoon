<script setup>
import { computed } from "vue";
import ArticleChat from "./ArticleChat.vue";
import ArticleComments from "./ArticleComments.vue";
import {
  ArrowUpRight,
  CheckCircle2,
  ExternalLink,
  X,
} from "lucide-vue-next";
import VariantPicker from "./VariantPicker.vue";

const props = defineProps({
  toon: { type: Object, required: true },
  activeCuts: { type: Array, required: true },
  activeCutIndex: { type: Number, required: true },
  activeTab: { type: String, required: true },
  chat: { type: Object, required: true },
  feedStatus: { type: String, required: true },
  comments: { type: Object, required: true },
  variants: { type: Object, required: true },
  preferredStyle: { type: String, default: "" },
  isMobileSheet: { type: Boolean, default: false },
});

const emit = defineEmits([
  "selectCut",
  "changeTab",
  "refreshFeed",
  "closeMobileSheet",
]);

const tabs = computed(() => [
  { id: "chat", label: "AI 기사질문" },
  { id: "detail", label: "원문·대본" },
  { id: "comments", label: "댓글", count: props.toon.commentsCount },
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
    <div
      :key="['comments', 'custom', 'detail'].includes(activeTab) ? activeTab + toon.id : 'context'"
      class="flex-1 min-h-0 overflow-y-auto scrollbar-thin p-4 space-y-5"
    >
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
            <span>[1] {{ toon.sourceName }} · {{ toon.licenseType }}</span>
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

        <ArticleChat v-if="feedStatus === 'ready'" :chat="chat" :source-url="toon.sourceUrl" />
        <section v-else class="space-y-2 text-[13px] leading-relaxed">
          <p role="status" v-if="feedStatus === 'loading'">공개 기사를 불러오고 있습니다.</p>
          <template v-else>
            <p role="status">{{ feedStatus === "error" ? "공개 기사를 불러오지 못했습니다." : "공개된 기사가 없습니다." }}
              지금 보는 예시에서는 질문을 보낼 수 없습니다.</p>
            <button type="button" class="font-bold underline underline-offset-4" @click="emit('refreshFeed')">
              공개 기사 다시 불러오기
            </button>
          </template>
        </section>
      </template>

      <!-- TAB 2: 기사 원문 · 4컷 대본 -->
      <div v-else-if="activeTab === 'detail'" class="space-y-5 [overflow-wrap:anywhere]">
        <div class="space-y-2">
          <div class="flex items-center gap-2 text-[12px] text-[#6E6C64] dark:text-[#8E8C84]">
            <span class="font-bold text-[#D9381E]">{{ toon.categoryLabel }}</span>
            <span aria-hidden="true">·</span>
            <span class="font-mono-num">{{ toon.publishedAt }}</span>
            <template v-if="toon.viewsCount != null">
              <span aria-hidden="true">·</span>
              <span class="font-mono-num">조회 {{ toon.viewsCount.toLocaleString() }}</span>
            </template>
          </div>
          <h2 class="font-editorial text-[17px] font-bold leading-snug text-[#171717] dark:text-[#EDEDEA]">
            {{ toon.title }}
          </h2>
          <p class="text-[13.5px] text-[#3F3E39] dark:text-[#C5C3BB] leading-[1.7]">
            <a class="underline underline-offset-2" :href="toon.sourceUrl" target="_blank" rel="noopener noreferrer">[1] {{ toon.fullArticleContext || toon.title }}</a>
          </p>
        </div>

        <div
          class="rounded-lg border border-[#E2DFD6] dark:border-[#2E2D29] bg-[#FAF9F6] dark:bg-[#201F1C] p-3.5 flex items-center justify-between gap-3"
        >
          <div class="space-y-0.5 min-w-0">
            <p class="text-[13px] font-bold text-[#171717] dark:text-[#EDEDEA]">
              {{ toon.sourceAuthor ? toon.sourceAuthor + ' · ' : '' }}{{ toon.sourceName }}
            </p>
            <p class="text-[11.5px] text-[#1F6E43] dark:text-[#5AB37D] font-medium">
              <a v-if="toon.licenseUrl" :href="toon.licenseUrl" target="_blank" rel="noopener noreferrer"
                class="underline underline-offset-2">{{ toon.licenseType }}</a>
              <span v-else>{{ toon.licenseType }}</span>
              · {{ toon.adaptation || '원문 출처 확인' }}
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
              :aria-current="idx === activeCutIndex ? 'step' : undefined"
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
                <strong v-if="cut.speakerName" class="font-semibold">{{ cut.speakerName }}</strong>
                {{ cut.primaryDialogue }}
              </p>
              <p v-if="cut.note" class="mt-1 text-xs text-[#65635c] dark:text-stone-400">{{ cut.note }}</p>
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
      <ArticleComments v-else-if="activeTab === 'comments'" :toon-id="toon.id" :comments="comments" />

      <VariantPicker v-else-if="activeTab === 'custom'" :variants="variants" :preferred-style="preferredStyle" />
    </div>
  </div>
</template>
