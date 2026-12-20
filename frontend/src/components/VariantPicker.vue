<script setup>
import { computed } from "vue";
import { Check, RefreshCw, RotateCcw } from "lucide-vue-next";
import { checkPrompt, labels } from "../variants.js";

const props = defineProps({
  variants: { type: Object, required: true },
  preferredStyle: { type: String, default: "" },
});
const { state } = props.variants;
const prompt = computed(() => checkPrompt(state.draft, state.catalog?.customMaxLength));
const busy = computed(() => Boolean(state.pending || state.loading));
const availableStyles = computed(() => props.variants.availableStyles());
const status = { ready: "준비됨", request: "생성 요청" };
function names(ids) {
  return ids.map(id => state.catalog.characters.find(c => c.characterId === id)?.displayName).join(" · ");
}
function cast(key) {
  return state.characterIds.length ? state.characterIds : state.catalog.defaultCharacterIds[key];
}
function current(key) {
  return key === state.active?.styleKey && cast(key).join() === state.active.characterIds.join();
}
</script>

<template>
  <section class="space-y-4 text-[13px] text-[#171717] dark:text-[#EDEDEA]" aria-label="캐릭터와 화풍">
    <p v-if="!state.id" class="text-sm">공개 기사를 불러오면 화풍을 바꿀 수 있어요.</p>
    <template v-else>
      <div class="flex items-center justify-between gap-2 border-b border-[#E2DFD6] dark:border-[#363530] pb-3">
        <div aria-live="polite">
          <p class="text-[11px] text-[#65635C] dark:text-stone-400 mb-1">지금 보는 버전</p>
          <strong class="text-[15px]">{{ state.active?.styleLabel || "원본" }}</strong>
          <span v-if="state.active && state.catalog" class="ml-2 text-xs">{{ names(state.active.characterIds) }}</span>
        </div>
        <button v-if="state.active || state.pending" class="flex items-center gap-1 text-xs font-semibold hover:underline"
          type="button" @click="variants.original()">
          <RotateCcw class="size-3.5" /> 원본 보기
        </button>
      </div>
      <div v-if="state.pending" role="status" class="text-xs font-semibold">
        {{ labels[state.pending] }} 네 컷을 준비하고 있어요. 지금 컷에서 이어집니다.
      </div>
      <div v-if="state.error" role="alert" class="flex items-center justify-between gap-2 text-xs leading-5 text-[#B62F17] dark:text-orange-300">
        {{ state.error }}
        <button v-if="state.retry || !state.catalog" type="button" class="shrink-0 font-bold underline"
          @click="state.retry ? variants.apply(state.retry) : variants.open(true)">다시 시도</button>
      </div>
      <p v-if="state.loading && !state.catalog" role="status">화풍을 확인하고 있어요.</p>
      <template v-if="state.catalog">
        <fieldset :disabled="!!state.pending">
          <legend class="font-bold mb-2">등장인물</legend>
          <div class="flex flex-wrap gap-1.5">
            <button type="button" class="cast" :aria-pressed="!state.characterIds.length"
              @click="variants.select()">기본 조합</button>
            <button v-for="c in state.catalog.characters" :key="c.characterId" type="button" class="cast"
              :aria-pressed="state.characterIds.includes(c.characterId)" :title="c.appearance"
              @click="variants.select(c.characterId)">
              <span v-if="state.characterIds.includes(c.characterId)">{{ state.characterIds.indexOf(c.characterId) + 1 }}</span>
              {{ c.displayName }}
            </button>
          </div>
        </fieldset>

        <div>
          <div class="flex items-center justify-between mb-2">
            <h3 class="font-bold">기사 화풍</h3>
            <button type="button" class="flex items-center gap-1 text-xs hover:underline" :disabled="busy" @click="variants.open(true)">
              <RefreshCw class="size-3" :class="{ 'animate-spin': state.loading }" />
              {{ state.loading ? "확인 중" : "다시 확인" }}
            </button>
          </div>
          <div v-if="availableStyles.length" class="grid grid-cols-2 gap-2">
            <button v-for="{ styleKey: key, visualDirection } in availableStyles" :key="key"
              type="button" class="preset" :aria-pressed="current(key)" :title="visualDirection"
              :disabled="busy"
              @click="variants.apply(key)">
              <span class="flex flex-wrap items-center justify-between gap-1">
                <strong>{{ labels[key] }}</strong>
                <span class="flex items-center gap-0.5 text-[11px] font-semibold"
                  :class="{ 'text-[#AA321E] dark:text-orange-300': state.availability[key] === 'ready' }">
                  <Check v-if="current(key)" class="size-3" />
                  {{ state.pending === key ? "준비 중" : current(key) ? "보는 중" : status[state.availability[key]] }}
                </span>
              </span>
              <span class="mt-1 block text-[11px] leading-4">
                {{ names(cast(key)) }}{{ preferredStyle === key && key !== "EDITORIAL" ? " · 선호" : "" }}
              </span>
            </button>
          </div>
          <p v-if="!state.loading && !Object.values(state.availability).some(s => ['error', 'retry'].includes(s))"
            class="mt-2 text-xs text-[#65635C] dark:text-stone-400">
            <template v-if="!availableStyles.length">
              준비된 화풍이 없어요. {{ state.characterIds.length ? "기본 조합으로 돌아가 보세요." : "다른 기사를 확인해 보세요." }}
            </template>
            <template v-else-if="state.catalog.localConfigured">
              {{ state.signedIn ? "새 화풍을 요청해도 지원하지 않는 조합은 만들 수 없어요." : "준비된 화풍은 바로 볼 수 있어요. 새로 만들려면 로그인해 주세요." }}
            </template>
            <template v-else>
              지금은 준비된 화풍만 볼 수 있어요.
            </template>
          </p>
        </div>

        <form class="space-y-2 border-t border-[#E2DFD6] dark:border-[#363530] pt-3" @submit.prevent="variants.apply('CUSTOM')">
          <label class="block">
            <span class="flex justify-between mb-2">
              <strong>직접 입력</strong>
              <span aria-hidden="true" class="text-xs tabular-nums">{{ prompt.length }} / {{ state.catalog.customMaxLength }}</span>
            </span>
            <input v-model="state.draft" type="text" autocomplete="off" :disabled="!!state.pending"
              aria-label="캐릭터와 화풍 직접 입력" aria-describedby="style-help" :aria-invalid="!!state.draft && !!prompt.error"
              placeholder="예) 안경 쓴 고양이 기자, 연필 스케치" @input="variants.clearError()"
              class="w-full rounded-md border border-[#D8D5CC] dark:border-stone-600 bg-transparent px-3 py-2 focus:outline-[#D9381E]" />
          </label>
          <div id="style-help" class="text-xs leading-5 text-[#65635C] dark:text-stone-400">
            <p v-if="state.draft && prompt.error" class="text-[#B62F17] dark:text-orange-300">{{ prompt.error }}</p>
            <p v-else-if="state.catalog.localConfigured">하루에 {{ state.catalog.dailyCustomLimit }}회까지 새로 만들 수 있어요. 저장본은 언제든 볼 수 있어요.</p>
            <p v-else>현재는 같은 문구와 인물로 저장한 버전만 볼 수 있어요.</p>
          </div>
          <button type="submit" :disabled="busy || !!prompt.error"
            class="w-full rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-white dark:text-black py-2.5 font-bold disabled:opacity-50">
            {{ state.pending === "CUSTOM" ? "준비 중…" : (state.signedIn ? "" : "로그인 후 ") + (state.catalog.localConfigured ? "직접 입력 적용" : "저장본 찾기") }}
          </button>
        </form>
      </template>
    </template>
  </section>
</template>

<style scoped>
button:not(:disabled) { cursor: pointer; }
.cast, .preset {
  border: 1px solid #88857860;
  transition: border-color .15s, background-color .15s;
}
.cast { border-radius: 2rem; padding: 5px 10px; font-size: 12px; font-weight: 600; }
.cast[aria-pressed="true"] { color: white; background: #35342f; }
.cast span { font-size: 10px; margin-right: 2px; }
.preset { border-radius: 6px; text-align: left; padding: 10px; }
.preset:disabled:not([aria-pressed="true"]) { color: #706e65; background: #8885780a; }
.preset[aria-pressed="true"] { border-color: #d9381e; background: #d9381e0a; }
.cast:hover:not(:disabled), .preset:hover:not(:disabled) { border-color: currentColor; }
:global(.dark .preset:disabled:not([aria-pressed="true"])) { color: #aaa79e; }
</style>
