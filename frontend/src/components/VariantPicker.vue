<script setup>
import { computed } from "vue";
import { Check, Palette, RefreshCw } from "lucide-vue-next";
import { checkPrompt, labels, originalStyle, styleChoices } from "../variants.js";

const props = defineProps({
  variants: { type: Object, required: true },
  thumbnail: String,
  preferredStyle: { type: String, default: "" },
});
const { state } = props.variants;
const prompt = computed(() => checkPrompt(state.draft, state.catalog?.customMaxLength));
const busy = computed(() => Boolean(state.pending || state.loading));
const selected = computed(() => state.active?.styleKey ?? originalStyle);
const choices = computed(() => {
  const offered = props.variants.availableStyles().map(s => s.styleKey);
  return styleChoices.filter(s => s.key === originalStyle || offered.includes(s.key));
});
function choose(key) {
  if (key === originalStyle) props.variants.original();
  else if (key !== selected.value) props.variants.apply(key);
}
</script>

<template>
  <section class="styles" aria-label="화풍 선택">
    <p v-if="!state.id">공개 기사를 불러오면 화풍을 바꿀 수 있어요.</p>
    <template v-else>
      <div class="row">
        <h3>화풍 선택</h3>
        <button type="button" class="refresh" :disabled="busy" @click="variants.open(true)">
          <RefreshCw :size="14" :class="{ 'animate-spin': state.loading }" />
          {{ state.loading ? "확인 중" : "다시 확인" }}
        </button>
      </div>
      <p v-if="state.loading" role="status">선택할 수 있는 화풍을 확인하고 있어요.</p>
      <div v-else class="options">
        <button v-for="{ key, displayName } in choices" :key="key" class="option" type="button"
          :aria-pressed="key === selected" :disabled="!!state.pending && key !== originalStyle"
          :aria-label="key === originalStyle ? '원본 보기 · ' + displayName : displayName"
          @click="choose(key)">
          <span class="sample" aria-hidden="true">
            <Palette :size="24" />
            <img v-if="key === originalStyle ? thumbnail : state.previews[key]" alt=""
              :key="key === originalStyle ? thumbnail : state.previews[key]"
              :src="key === originalStyle ? thumbnail : state.previews[key]" @error="$event.target.hidden = true" />
            <span v-if="key === selected" class="selected"><Check :size="14" :stroke-width="3" /></span>
          </span>
          <span class="name">{{ displayName }}</span>
          <span v-if="state.availability[key] === 'request'" class="request">생성 요청</span>
          <span v-else-if="preferredStyle === key && key !== originalStyle" class="request">선호</span>
        </button>
      </div>
      <p v-if="state.pending" role="status">{{ labels[state.pending] }} 네 컷을 준비하고 있어요.</p>
      <p v-else-if="state.active?.styleKey === 'CUSTOM'" role="status">직접 입력한 화풍을 보고 있어요.</p>
      <div v-if="state.error" class="error" role="alert">
        {{ state.error }}
        <button v-if="state.retry || !state.catalog" type="button" :disabled="busy"
          @click="state.retry ? variants.apply(state.retry) : variants.open(true)">다시 시도</button>
      </div>
      <p v-else-if="state.catalog && !state.loading && choices.length === 1">이 기사는 아직 원본만 볼 수 있어요.</p>
      <form v-if="state.catalog" @submit.prevent="variants.apply('CUSTOM')">
        <label for="custom-style" class="row">
          <strong>직접 입력</strong>
          <span class="counter">{{ prompt.length }} / {{ state.catalog.customMaxLength }}</span>
        </label>
        <input id="custom-style" v-model="state.draft" type="text" autocomplete="off" :disabled="!!state.pending"
          aria-describedby="style-help" :aria-invalid="!!state.draft && !!prompt.error"
          placeholder="예) 안경 쓴 고양이 기자, 연필 스케치" @input="variants.clearError()" />
        <div id="style-help" aria-live="polite">
          <p v-if="state.draft && prompt.error" class="error">{{ prompt.error }}</p>
          <p v-else-if="state.catalog.localConfigured">하루에 {{ state.catalog.dailyCustomLimit }}회까지 만들 수 있어요. 저장본은 언제든 볼 수 있어요.</p>
          <p v-else>지금은 같은 문구로 저장한 화풍만 찾을 수 있어요.</p>
        </div>
        <button type="submit" class="action-blue" :disabled="busy || !!prompt.error">
          {{ state.pending === "CUSTOM" ? "준비 중…" : (state.signedIn ? "" : "로그인 후 ") + (state.catalog.localConfigured ? "직접 입력 적용" : "저장본 찾기") }}
        </button>
      </form>
    </template>
  </section>
</template>

<style scoped>
.styles { font-size: 15px; }
.row { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
h3, strong { font-size: 16px; font-weight: 740; }
.refresh, .counter, p { font-size: 13px; color: var(--secondary); }
.refresh { display: flex; align-items: center; gap: 5px; min-height: 32px; font-weight: 600; }
.refresh:hover { color: var(--blue); }
.options { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
.option { position: relative; text-align: left; border: 1px solid var(--line); overflow: hidden; border-radius: 16px; display: flex; flex-direction: column; }
.option:hover:not(:disabled), .option[aria-pressed=true] { border-color: var(--blue); }
.option[aria-pressed=true] { background: var(--tint); color: var(--blue); box-shadow: 0 0 0 1px var(--blue); }
.sample { position: relative; width: 100%; aspect-ratio: 1.52; background: var(--soft); color: var(--muted); display: grid; place-items: center; }
.sample img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; object-position: center 43%; }
.selected { position: absolute; top: 8px; right: 8px; display: grid; place-items: center; width: 23px; height: 23px; border-radius: 50%; background: #1769df; color: white; box-shadow: 0 0 0 2px white; }
.name { font-weight: 700; padding: 9px 12px; font-size: 14px; }
.request { font-size: 11px; background: var(--paper); position: absolute; left: 8px; top: 8px; color: var(--blue); padding: 2px 7px; border-radius: 10px; font-weight: 650; }
p, .error { margin-top: 10px; line-height: 1.55; word-break: keep-all; }
.error { color: #c43e31; font-size: 14px; }
:global(.dark .styles .error) { color: #ffa49f; }
.error button { font-weight: 700; margin-left: 6px; text-decoration: underline; }
form { margin-top: 24px; padding-top: 21px; border-top: 1px solid var(--line); }
input { background: var(--soft); border: 1px solid transparent; width: 100%; border-radius: 13px; padding: 12px; font-size: 15px; }
input:focus { border-color: var(--blue); outline: 2px solid var(--tint); }
.action-blue { margin-top: 16px; width: 100%; }
@media (max-width: 640px) {
  .sample { aspect-ratio: 1.9; }
  input { font-size: 16px; }
}
</style>
