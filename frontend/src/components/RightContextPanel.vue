<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { Check, ChevronRight, Copy, Sparkles, X } from "lucide-vue-next";
import ArticleChat from "./ArticleChat.vue";
import ArticleComments from "./ArticleComments.vue";
import ArticleSource from "./ArticleSource.vue";
import VariantPicker from "./VariantPicker.vue";

const props = defineProps({
  toon: { type: Object, required: true },
  toons: { type: Array, required: true },
  activeCuts: { type: Array, required: true },
  activeCutIndex: { type: Number, required: true },
  activeTab: { type: String, required: true },
  chat: { type: Object, required: true },
  feedStatus: { type: String, required: true },
  comments: { type: Object, required: true },
  variants: { type: Object, required: true },
  modal: Boolean,
  preferredStyle: String,
  shareUrl: String,
});
const emit = defineEmits(["selectCut", "selectArticle", "changeTab", "share", "close"]);
const questionCut = defineModel("questionCut", { type: Number, default: -1 });
const selected = computed(() => props.activeCuts[questionCut.value]);
const labels = {
  chat: "AI에게 질문하기", detail: "기사 핵심 요약", custom: "화풍 변경",
  comments: "댓글", share: "기사 공유", list: "기사 목록",
};
const closeButton = ref(null);
let trigger;
onMounted(() => {
  trigger = document.activeElement;
  closeButton.value?.focus({ preventScroll: true });
});
onBeforeUnmount(() => trigger?.focus?.({ preventScroll: true }));
</script>

<template>
  <div class="panel-wrap" @click.self="emit('close')">
    <aside class="context" :role="modal ? 'dialog' : undefined" :aria-modal="modal || undefined" :aria-label="labels[activeTab]">
      <header>
        <Sparkles v-if="activeTab === 'chat'" :size="21" />
        <h2>{{ labels[activeTab] }}</h2>
        <button ref="closeButton" class="round-action" aria-label="패널 닫기" @click="emit('close')"><X /></button>
      </header>
      <div :key="activeTab + toon.id" class="panel-body scrollbar-thin">
        <template v-if="activeTab === 'detail'">
          <small>{{ toon.categoryLabel }} · {{ toon.sourceName }} · {{ toon.publishedAt }}</small>
          <h3>{{ toon.title }}</h3>
          <p v-for="point in toon.aiSummaryPoints" :key="point" class="point">{{ point }}</p>
          <ArticleSource :toon="toon" />
          <button class="ask" @click="emit('changeTab', 'chat', -1)"><Sparkles :size="17" /> 이 기사에 질문하기</button>
          <h3>4컷 대본</h3>
          <button v-for="(cut, i) in activeCuts" :key="cut.cutOrder" class="transcript"
            :aria-current="i === activeCutIndex ? 'step' : undefined" @click="emit('selectCut', i)">
            <strong>{{ cut.cutOrder }}컷 {{ cut.speakerName }}</strong>
            {{ cut.primaryDialogue }}
            <span v-if="cut.secondaryDialogue">{{ cut.secondarySpeaker }} {{ cut.secondaryDialogue }}</span>
            <small v-if="cut.note">{{ cut.note }}</small>
          </button>
        </template>
        <template v-else-if="activeTab === 'chat'">
          <div class="choices" role="group" aria-label="질문할 장면">
            <button :aria-pressed="questionCut === -1" @click="questionCut = -1">기사 전체</button>
            <button v-for="(cut, i) in activeCuts" :key="cut.cutOrder" :aria-pressed="questionCut === i" @click="questionCut = i">
              {{ cut.cutOrder }}컷
            </button>
          </div>
          <blockquote>{{ selected?.primaryDialogue || toon.title }}</blockquote>
          <ArticleChat v-if="feedStatus === 'ready'" :chat="chat" :cut="selected" />
          <p v-else role="status">예시 화면에서는 질문을 보낼 수 없어요. 공개 기사에서 이용해 주세요.</p>
        </template>
        <ArticleComments v-else-if="activeTab === 'comments'" :toon-id="toon.id" :comments="comments" />
        <VariantPicker v-else-if="activeTab === 'custom'" :variants="variants" :thumbnail="toon.thumbnailUrl || toon.cuts[0]?.imageUrl" :preferred-style="preferredStyle" />
        <template v-else-if="activeTab === 'share'">
          <small>{{ toon.sourceName }} · {{ toon.publishedAt }}</small>
          <h3>{{ toon.title }}</h3>
          <input aria-label="기사 주소" readonly :value="shareUrl" @focus="$event.target.select()" />
          <button class="action-blue" @click="emit('share')"><Copy :size="16" /> 링크 복사</button>
        </template>
        <template v-else-if="activeTab === 'list'">
          <button v-for="item in toons" :key="item.id" class="article-link" :aria-current="item.id === toon.id ? 'true' : undefined"
            @click="emit('selectArticle', item.id)">
            <img :src="item.thumbnailUrl || item.cuts[0].imageUrl" alt="" loading="lazy" />
            <span><small>{{ item.categoryLabel }} · {{ item.sourceName }}</small>{{ item.title }}</span>
            <Check v-if="item.id === toon.id" :size="18" /><ChevronRight v-else :size="18" />
          </button>
        </template>
      </div>
    </aside>
  </div>
</template>

<style scoped>
.panel-wrap { width: min(38vw, 480px); display: flex; align-items: center; }
.context { width: 100%; height: min(100% - 76px, 846px); margin-top: 52px; border-radius: 23px; display: flex; flex-direction: column; background: var(--paper); box-shadow: var(--shadow); overflow: hidden; }
header { padding: 14px 14px 14px 24px; border-bottom: 1px solid var(--line); display: flex; align-items: center; gap: 8px; color: var(--blue); }
h2 { font-size: 24px; font-weight: 760; color: var(--ink); flex: 1; }
.panel-body { flex: 1; overflow-y: auto; overscroll-behavior: contain; padding: 22px 24px; font-size: 18.5px; line-height: 1.65; overflow-wrap: anywhere; }
.panel-body :deep(p), .panel-body :deep(li), .panel-body :deep(textarea), .panel-body :deep(input) { font-size: 17.5px; }
small { color: var(--muted); font-size: 15px; display: block; }
h3 { font-size: 22px; font-weight: 740; margin: 7px 0 12px; line-height: 1.4; word-break: keep-all; }
.point { color: var(--secondary); margin-bottom: 15px; }
.ask { display: flex; align-items: center; justify-content: center; gap: 6px; background: var(--tint); color: var(--blue); font-weight: 700; font-size: 17px; border-radius: 14px; width: 100%; padding: 12px; margin: 14px 0 24px; }
.transcript, .article-link { width: 100%; text-align: left; padding: 13px 8px; border-top: 1px solid var(--line); font-size: 17px; }
.transcript strong { display: block; margin-bottom: 4px; }
.transcript span { display: block; }
.transcript:hover, .article-link:hover { background: var(--soft); }
[aria-current] { color: var(--blue); }
.article-link { display: flex; align-items: center; gap: 12px; font-weight: 650; }
.article-link img { width: 64px; height: 76px; border-radius: 10px; object-fit: cover; }
.article-link span { flex: 1; }
.article-link small { font-weight: 500; margin-bottom: 4px; }
.choices { display: flex; gap: 4px; }
.choices button { flex: auto; background: var(--soft); font-weight: 650; font-size: 15.5px; border-radius: 12px; padding: 8px 4px; }
.choices [aria-pressed=true] { background: #2272eb; color: white; }
blockquote { font-size: 18px; color: var(--secondary); border-left: 3px solid var(--blue); margin: 18px 0; padding-left: 12px; }
input { width: 100%; padding: 11px; background: var(--soft); border-radius: 12px; margin-bottom: 12px; }
@media (max-width: 1023px) {
  .panel-wrap { position: fixed; inset: 0; width: 100%; background: #09132566; z-index: 40; justify-content: center; align-items: flex-end; }
  .context { border-radius: 24px 24px 0 0; height: min(82dvh, 740px); max-width: 560px; padding-bottom: env(safe-area-inset-bottom); margin: 0; }
  .panel-body { padding: 16px; }
}
</style>
