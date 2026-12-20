<script setup>
import { computed, onMounted, onUnmounted, reactive, ref } from "vue";
import { ChevronLeft, ChevronRight, ChartNoAxesColumn, RefreshCw } from "lucide-vue-next";
import { categories, count, createStatistics, dateRange, periods, rate, sources, timestamp } from "../admin/statistics.js";
import ArticleStatistics from "./ArticleStatistics.vue";
import StatisticsTrend from "./StatisticsTrend.vue";

const emit = defineEmits(["unauthorized", "openBatch"]);
const { state, load, dispose } = createStatistics(() => emit("unauthorized"));
const filters = reactive({ ...state.filters });
const period = ref("week");
const report = computed(() => state.report);
const hasDays = computed(() => !!report.value?.trend.days.length);

function selectPeriod(key) {
  if (key === "custom") {
    if (period.value === "all") Object.assign(filters, dateRange("week"));
  } else {
    Object.assign(filters, dateRange(key));
  }
  period.value = key;
  load(filters);
}

function refresh() {
  if (period.value !== "custom") Object.assign(filters, dateRange(period.value));
  load(filters, state.page);
}

onMounted(refresh);
onUnmounted(dispose);
</script>

<template>
  <section class="statistics" aria-label="시청 통계" :aria-busy="state.loading">
    <div class="toolbar">
      <div role="group" aria-label="조회 기간" class="period">
        <button v-for="(label, key) in periods" :key="key" type="button"
          :aria-pressed="period === key" @click="selectPeriod(key)">{{ label }}</button>
      </div>
      <select v-model="filters.provider" aria-label="출처" @change="load(filters)">
        <option value="ALL">전체 출처</option>
        <option value="POLICY_BRIEFING">국내 · 정책브리핑</option>
        <option value="GLOBAL_VOICES">해외 · Global Voices</option>
      </select>
      <select v-model="filters.category" aria-label="카테고리" @change="load(filters)">
        <option value="ALL">전체 카테고리</option>
        <option v-for="(label, key) in categories" :key="key" :value="key">{{ label }}</option>
      </select>
      <button type="button" :disabled="state.loading" class="refresh" @click="refresh">
        <RefreshCw :size="14" /> 새로고침
      </button>
    </div>
    <div class="context">
      <div v-if="period === 'custom'" class="range">
        <label>시작일 <input type="date" v-model="filters.from" @change="load(filters)" /></label>
        <label>종료일 <input type="date" v-model="filters.to" @change="load(filters)" /></label>
      </div>
      <span v-else>{{ period === "all" ? "전체 기간" : filters.from + " ~ " + filters.to }} · 한국 시간 기준</span>
      <span v-if="report">마지막 집계 {{ hasDays ? timestamp(report.trend.lastAggregatedAt) : "—" }}</span>
    </div>
    <p v-if="state.error" role="alert" class="message">
      {{ state.error }}
      <button type="button" @click="refresh">다시 조회</button>
    </p>
    <p v-else-if="!report" role="status" class="message">시청 통계를 불러오고 있습니다.</p>
    <div v-else-if="!hasDays" role="status" class="message">
      <p>조회 기간에 집계한 날짜가 없습니다.</p>
      <button type="button" @click="emit('openBatch')">배치 현황에서 집계하기</button>
    </div>
    <template v-else>
      <StatisticsTrend :trend="report.trend" />
      <section aria-label="기사 순위" class="ranking">
        <div class="heading">
          <h2>기사 순위 <span>{{ count(report.totalElements) }}개</span></h2>
          <span>시작 수가 많은 순 · 동률이면 도달 수가 많은 순</span>
        </div>
        <div v-if="report.items.length" class="scroll">
          <table aria-label="기사별 시청 순위">
            <thead>
              <tr><th>순위</th><th>기사 제목</th><th>출처</th><th>카테고리</th>
                <th aria-sort="descending">본편 시작 ↓</th><th>마무리 도달</th><th>도달률</th></tr>
            </thead>
            <tbody>
              <tr v-for="(row, index) in report.items" :key="row.article.toonId">
                <td>{{ report.page * report.size + index + 1 }}</td>
                <th scope="row">
                  <button class="article-link" type="button" aria-haspopup="dialog" :disabled="state.loading"
                    @click="state.selectedIndex = index">
                    {{ row.article.title }}
                    <ChartNoAxesColumn aria-hidden="true" :size="15" />
                  </button>
                </th>
                <td>{{ sources[row.article.provider] }}</td>
                <td>{{ categories[row.article.category] }}</td>
                <td>{{ count(row.metrics.starts) }}</td>
                <td>{{ count(row.metrics.finishes) }}</td>
                <td>{{ rate(row.metrics.ratePercent) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else role="status" class="message">선택한 조건에 해당하는 시청 기록이 없습니다.</p>
        <nav v-if="report.page || report.hasNext" aria-label="기사 순위 페이지">
          <button :disabled="state.loading || report.page === 0" @click="load(filters, report.page - 1)">
            <ChevronLeft :size="14" /> 이전
          </button>
          <span aria-live="polite">{{ report.page + 1 }} / {{ Math.ceil(report.totalElements / report.size) }}</span>
          <button :disabled="state.loading || !report.hasNext" @click="load(filters, report.page + 1)">
            다음 <ChevronRight :size="14" />
          </button>
        </nav>
      </section>
      <ArticleStatistics v-if="state.selectedIndex !== null" :items="report.items" :initial-index="state.selectedIndex"
        :filters="state.filters" @close="state.selectedIndex = null" @unauthorized="emit('unauthorized')" />
    </template>
  </section>
</template>

<style scoped>
.statistics {
  --paper: #fff; --ink: #1e2023; --accent: #d9381e;
  --rule: #dedbd3; --wash: #efede6; --muted: #68675f;
  color: var(--ink); font-variant-numeric: tabular-nums; font-size: 13px;
}
.dark .statistics {
  --paper: #1c1b19; --ink: #ededea; --accent: #ff816b;
  --rule: #3e3c37; --wash: #32302c; --muted: #b3afa5; color-scheme: dark;
}
.toolbar, .range, .context, .heading, nav, .period { display: flex; align-items: center; flex-wrap: wrap; gap: 9px; }
.period { gap: 0; background: var(--paper); border: 1px solid var(--rule); border-radius: 6px; }
button, select, input {
  display: inline-flex; align-items: center; gap: 6px; cursor: pointer; background: var(--paper);
  border: 1px solid var(--rule); border-radius: 6px; padding: 0 11px; height: 36px; font-weight: 600;
}
button:disabled { opacity: .55; cursor: default; }
button:enabled:hover, select:hover, input:hover { border-color: var(--ink); }
.period button { height: 34px; border: 0; border-radius: 5px; padding: 0 13px; }
.period button[aria-pressed=false]:hover { background: var(--wash); }
.period button[aria-pressed=true] { background: var(--ink); color: var(--paper); }
.refresh { margin-left: auto; }
.context, .heading { justify-content: space-between; }
.context { margin: 12px 0 15px; }
.context, .heading span, thead { color: var(--muted); font-size: 12px; }
.range input { margin-left: 5px; color: var(--ink); }
.message { padding: 36px 12px; color: var(--muted); text-align: center; border-block: 1px solid var(--rule); }
.message button { margin: 10px auto 0; display: flex; color: var(--ink); }
[role=alert] { color: var(--accent); }
.ranking { margin-top: 25px; }
h2 { font-size: 16px; font-weight: 750; }
h2 span { margin-left: 5px; font-weight: 500; }
.scroll { margin-top: 11px; overflow-x: auto; scrollbar-width: thin; }
table { width: 100%; min-width: 720px; text-align: right; border-top: 2px solid var(--ink); }
th, td { padding: 12px 10px; border-bottom: 1px solid var(--rule); white-space: nowrap; }
th:first-child, td:first-child { text-align: center; }
th:nth-child(2) { text-align: left; width: 100%; min-width: 200px; white-space: normal; overflow-wrap: anywhere; }
tbody th, td:first-child { font-weight: 650; }
tr > :nth-child(3), tr > :nth-child(4) { text-align: left; }
tbody tr:hover { background: var(--paper); }
.article-link {
  padding: 0; border: 0; background: none; height: auto; text-align: left;
  font-weight: inherit; text-decoration: underline; text-decoration-color: var(--rule); text-underline-offset: 4px;
}
.article-link svg { flex-shrink: 0; color: var(--accent); }
.article-link:hover { color: var(--accent); text-decoration-color: currentColor; }
nav { justify-content: center; padding-top: 18px; }
</style>
