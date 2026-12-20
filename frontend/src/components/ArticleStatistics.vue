<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from "vue";
import { ChevronLeft, ChevronRight, X } from "lucide-vue-next";
import { categories, createArticleStatistics, sources, timestamp } from "../admin/statistics.js";
import AgeDistribution from "./AgeDistribution.vue";
import StatisticsTrend from "./StatisticsTrend.vue";

const props = defineProps({
  items: { type: Array, required: true },
  initialIndex: { type: Number, required: true },
  filters: { type: Object, required: true },
});
const emit = defineEmits(["close", "unauthorized"]);
const dialog = ref(null);
const index = ref(props.initialIndex);
const article = computed(() => props.items[index.value].article);
const range = reactive({ ...props.filters });
const { state, load, dispose } = createArticleStatistics(() => emit("unauthorized"));
const refresh = () => load(article.value.toonId, range);

function dismiss() {
  dialog.value.close();
  emit("close");
}

onMounted(() => {
  dialog.value.showModal();
  refresh();
});
watch([article, () => range.from, () => range.to], refresh);
onBeforeUnmount(dispose);
</script>

<template>
  <dialog ref="dialog" aria-labelledby="article-heading" @cancel.prevent="dismiss">
    <header>
      <strong>기사별 시청 분석</strong>
      <div class="controls" aria-label="현재 페이지 기사 이동" role="group">
        <button type="button" :disabled="index === 0" @click="index--">
          <ChevronLeft :size="16" />이전 기사
        </button>
        <button type="button" :disabled="index + 1 === items.length" @click="index++">
          다음 기사<ChevronRight :size="16" />
        </button>
        <button type="button" class="close" aria-label="기사 분석 닫기" autofocus @click="dismiss">
          <X :size="19" />
        </button>
      </div>
    </header>
    <div class="body">
      <div class="byline">{{ sources[article.provider] }} · {{ categories[article.category] }}</div>
      <h2 id="article-heading" aria-live="polite">{{ article.title }}</h2>
      <div class="filters">
        <label>시작일 <input type="date" v-model="range.from" /></label>
        <label>종료일 <input type="date" v-model="range.to" /></label>
        <button type="button" @click="Object.assign(range, filters)">목록 기간으로</button>
        <span v-if="state.detail?.trend.days.length">마지막 집계 {{ timestamp(state.detail.trend.lastAggregatedAt) }}</span>
      </div>
      <div :aria-busy="state.loading">
        <p v-if="state.loading" role="status" class="message">기사 통계를 불러오고 있습니다.</p>
        <div v-else-if="state.error" role="alert" class="message">
          {{ state.error }} <button type="button" @click="refresh">다시 조회</button>
        </div>
        <template v-else-if="state.detail">
          <div v-if="state.detail.trend.days.length" class="panels">
            <StatisticsTrend :trend="state.detail.trend" />
            <AgeDistribution :detail="state.detail" />
          </div>
          <p v-else role="status" class="message">조회 기간에 집계한 날짜가 없습니다. 다른 기간을 선택해 주세요.</p>
        </template>
      </div>
    </div>
  </dialog>
</template>

<style scoped>
dialog {
  margin: auto; width: min(1120px, 96vw); max-height: 94vh; padding: 0; color: var(--ink);
  background: var(--paper); border: 1px solid var(--rule); border-radius: 12px; overscroll-behavior: contain;
}
dialog::backdrop { background: rgb(15 14 12 / 48%); }
header, .controls, .filters, label, button { display: flex; align-items: center; gap: 6px; }
header {
  justify-content: space-between; padding: 12px 24px; border-bottom: 1px solid var(--rule);
  position: sticky; top: 0; background: var(--paper); z-index: 1;
}
strong { font-size: 16px; }
button, input {
  background: var(--paper); color: var(--ink); cursor: pointer; border: 1px solid var(--rule);
  border-radius: 5px; height: 32px; padding: 0 9px; font-weight: 600; font-size: 12px;
}
button:disabled { cursor: default; opacity: .45; }
button:enabled:hover { background: var(--wash); }
.close { border: 0; margin-left: 8px; padding: 6px; }
.body { padding: 20px 24px 24px; }
.byline { font-weight: 650; font-size: 12px; color: var(--accent); }
h2 { margin: 5px 0 14px; font-size: 21px; line-height: 1.4; letter-spacing: -.02em; font-weight: 750; overflow-wrap: anywhere; }
.filters { flex-wrap: wrap; gap: 12px; margin-bottom: 16px; font-size: 12px; color: var(--muted); }
.filters span { margin-left: auto; }
.panels { display: grid; grid-template-columns: minmax(0, 1.6fr) minmax(320px, 1fr); gap: 16px; }
.message { display: grid; justify-items: center; align-content: center; min-height: 370px; gap: 12px; }
@media (max-width: 920px) {
  .panels { grid-template-columns: minmax(0, 1fr); }
  header, .body { padding: 12px; }
  .filters span { margin-left: 0; }
}
</style>
