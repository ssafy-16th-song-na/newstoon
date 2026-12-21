<script setup>
import { computed, ref, watch } from "vue";
import { ArrowUpRight, MessageSquare, RefreshCw, RotateCcw, Send } from "lucide-vue-next";
import { questionWithCut, useChatSuggestions, validQuestion } from "../readerChat.js";

const props = defineProps({
  cut: Object,
  chat: { type: Object, required: true },
});
const { state, send, reset } = props.chat;
const log = ref(null);
const question = computed(() => questionWithCut(state.input, props.cut));
const length = computed(() => [...question.value].length);
function submit(value) {
  const full = questionWithCut(value, props.cut);
  if (state.loading || !validQuestion(value) || !validQuestion(full)) return;
  if (value === state.input) state.input = "";
  send(full);
}
const { state: suggestions, retry } = useChatSuggestions(props.chat.currentId);

watch(() => [state.messages, state.loading], () => {
  const box = log.value;
  if (!box) return;
  // Start at the latest answer even when its sources extend below the fold.
  const last = box.lastElementChild;
  box.scrollTop = last ? Math.max(0, last.offsetTop - 12) : 0;
}, { flush: "post" });
</script>

<template>
  <section class="space-y-3 text-[14px] text-[var(--ink)]">
    <div class="flex items-center justify-between">
      <h2 class="flex items-center gap-2 font-bold">
        <MessageSquare class="size-4" /> 기사에서 근거 찾기
      </h2>
      <button type="button" class="inline-flex items-center gap-1 text-xs opacity-75 hover:underline"
        aria-label="대화 초기화" @click="reset">
        <RotateCcw class="size-3.5" /> 초기화
      </button>
    </div>

    <div class="rounded-2xl border border-[var(--line)] bg-[var(--soft)]">
      <div ref="log" role="log" aria-label="기사 질문과 답변"
        class="relative p-3.5 space-y-3 max-h-[42vh] overflow-y-auto scrollbar-thin">
        <p v-if="!state.messages.length" class="text-xs leading-relaxed text-[#66645C] dark:text-[#B6B4AA]">
          질문을 보내면 이 기사와 관련 자료에서 답을 찾아 출처와 함께 보여드려요.
        </p>
        <div v-for="(msg, i) in state.messages" :key="i" class="flex items-start gap-2.5">
          <span class="size-5 rounded text-[11px] font-bold grid place-items-center shrink-0 text-white mt-1"
            :class="msg.role === 'user' ? 'bg-[#262522]' : 'bg-[#2272eb]'">
            {{ msg.role === 'user' ? 'Q' : 'A' }}
          </span>
          <div class="flex-1 min-w-0 rounded-md px-3 py-2 leading-relaxed [overflow-wrap:anywhere]"
            :class="msg.role === 'user' ? 'bg-white dark:bg-[#22211E]' : 'bg-[var(--tint)]'">
            <p v-if="msg.label" class="mb-1 font-bold text-[11.5px] text-[var(--blue)]">
              {{ msg.label }}
            </p>
            <p class="whitespace-pre-line">{{ msg.text }}</p>
            <ol v-if="msg.citations?.length" aria-label="답변 출처"
              class="border-t border-current/15 mt-2 pt-2 space-y-2 text-xs">
              <li v-for="source in msg.citations" :key="source.number">
                <a :href="source.url" target="_blank" rel="noopener noreferrer"
                  class="block hover:underline underline-offset-2">
                  <span class="block font-bold">[{{ source.number }}] {{ source.kind === 'ARTICLE' ? '원문' : '추가 자료' }}
                    · {{ source.publisher }} <ArrowUpRight class="inline size-3.5" /></span>
                  <span class="opacity-80">{{ source.title }}</span>
                  <span class="block mt-0.5">{{ source.locator }}</span>
                </a>
              </li>
            </ol>
          </div>
        </div>
        <div v-if="state.loading" role="status" class="space-y-2 text-xs">
          기사에서 근거를 찾고 있습니다.
          <div class="h-2 rounded bg-current/10 w-4/5 animate-pulse" />
        </div>
        <div v-if="state.error" role="alert" class="space-y-2 text-xs text-[#AE321F] dark:text-[#FF9986]">
          <p>{{ state.error }}</p>
          <button v-if="state.failed" type="button" @click="send(state.failed)"
            class="inline-flex items-center gap-1 font-bold underline underline-offset-2">
            <RefreshCw class="size-3" /> 같은 질문 다시 시도
          </button>
        </div>
      </div>

      <div class="px-3.5 pb-3 text-xs leading-relaxed">
        <div v-if="suggestions.status === 'ready'" role="group" aria-label="추천 질문" class="grid gap-1.5">
          <button v-for="q in suggestions.questions" :key="q" type="button" :disabled="state.loading || !validQuestion(questionWithCut(q, cut))"
            class="flex gap-2 items-start border border-current/20 rounded-md px-2.5 py-1.5 text-left break-keep [overflow-wrap:anywhere] hover:border-current disabled:opacity-50"
            @click="submit(q)">
            <span class="flex-1">{{ q }}</span>
            <ArrowUpRight class="mt-0.5 size-3.5 shrink-0 opacity-60" aria-hidden="true" />
          </button>
        </div>
        <p v-else-if="suggestions.status === 'loading'" role="status">추천 질문을 불러오고 있어요.</p>
        <div v-else-if="suggestions.status === 'error'" role="alert">
          추천 질문을 불러오지 못했어요.
          <button type="button" class="ml-1 font-bold underline underline-offset-2" @click="retry">다시 시도</button>
        </div>
        <p v-else role="status">이 기사에는 아직 근거가 확인된 추천 질문이 없어요.</p>
      </div>
      <form class="border-t border-current/10 p-2.5 rounded-b-2xl bg-[var(--paper)]"
        @submit.prevent="submit(state.input)">
        <div class="flex items-center gap-2">
          <input v-model="state.input" type="text" aria-label="기사 질문" :aria-invalid="length > 300"
            placeholder="기사 속 조건이나 용어를 물어보세요"
            class="min-w-0 flex-1 bg-[var(--soft)] rounded-xl px-3 py-2" />
          <button type="submit" :disabled="!validQuestion(state.input) || length > 300 || state.loading"
            class="grid place-items-center size-10 rounded-xl bg-[#2272eb] text-white disabled:opacity-30"
            aria-label="질문 보내기"><Send class="size-4" /></button>
        </div>
        <p v-if="length > 250" class="text-right text-xs mt-1" :class="{ 'text-red-600': length > 300 }"
          role="status">{{ cut ? "컷 대사 포함 " : "" }}{{ length }} / 300자</p>
      </form>
    </div>
  </section>
</template>
