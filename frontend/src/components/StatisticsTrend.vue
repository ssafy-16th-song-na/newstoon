<script setup>
import { computed, ref } from "vue";
import { ChartColumn, Table2 } from "lucide-vue-next";
import { count, dailySeries, rate } from "../admin/statistics.js";

const props = defineProps({ trend: { type: Object, required: true } });
const series = computed(() => dailySeries(props.trend));
const rows = computed(() => series.value.rows);
const table = ref(false);
const selected = ref(null);
const active = computed(() => rows.value.find(row => row.date === selected.value) ?? props.trend.days.at(-1));
const short = date => date.slice(5).replace("-", ".");
const maximum = computed(() => {
  const max = props.trend.days.reduce((n, day) => Math.max(n, day.metrics.starts), 1);
  const unit = 10 ** Math.floor(Math.log10(max));
  return Math.ceil(max / unit) * unit;
});
const ticks = computed(() => {
  const top = maximum.value;
  const steps = top < 4 ? top : 4;
  return Array.from({ length: steps + 1 }, (_, i) => Math.round(top * i / steps));
});
const percent = value => value / maximum.value * 100 + "%";
const compact = computed(() => rows.value.length > 14);
function describe(row) {
  const m = row.metrics;
  return row.date + (m ? " 시작 " + count(m.starts) + "건, 마무리 도달 " + count(m.finishes) +
    "건, 도달률 " + rate(m.ratePercent) : " 미집계");
}
</script>

<template>
  <section class="trend" aria-label="시청 추세">
    <dl class="totals">
      <div><dt>본편 시작</dt><dd>{{ count(trend.totals.starts) }}<small>건</small></dd></div>
      <div><dt>마무리 도달</dt><dd>{{ count(trend.totals.finishes) }}<small>건</small></dd></div>
      <div><dt>도달률</dt><dd>{{ rate(trend.totals.ratePercent) }}</dd></div>
    </dl>

    <div class="heading">
      <h2>일별 추세</h2>
      <span class="hint">{{ series.sparse ? "집계된 날짜만 표시" : "집계 " + trend.days.length + "일 / " + rows.length + "일" }}</span>
      <div class="modes" role="group" aria-label="추세 표시 방식">
        <button type="button" :aria-pressed="!table" @click="table = false"><ChartColumn :size="14" />그래프</button>
        <button type="button" :aria-pressed="table" @click="table = true"><Table2 :size="14" />표</button>
      </div>
    </div>
    <div v-if="table" class="scroll table-area">
      <table aria-label="날짜별 시청 통계">
        <thead><tr><th>시작일</th><th>본편 시작</th><th>마무리 도달</th><th>도달률</th></tr></thead>
        <tbody>
          <tr v-for="row in rows" :key="row.date">
            <th scope="row">{{ row.date }}</th>
            <template v-if="row.metrics">
              <td>{{ count(row.metrics.starts) }}</td>
              <td>{{ count(row.metrics.finishes) }}</td>
              <td>{{ rate(row.metrics.ratePercent) }}</td>
            </template>
            <td v-else colspan="3" class="hint">미집계</td>
          </tr>
        </tbody>
      </table>
    </div>
    <template v-else>
      <div class="legend">
        <span><i class="starts" />본편 시작</span>
        <span><i class="finishes" />마무리 도달</span>
        <span v-if="rows.length > trend.days.length"><i class="missing" />미집계</span>
        <output v-if="active">
          <b>{{ series.sparse ? active.date.replaceAll("-", ".") : short(active.date) }}</b>
          <template v-if="active.metrics">
            시작 {{ count(active.metrics.starts) }}건 · 도달 {{ count(active.metrics.finishes) }}건 · {{ rate(active.metrics.ratePercent) }}
          </template>
          <template v-else>미집계</template>
        </output>
      </div>
      <div class="chart" :style="{ '--axis': count(maximum).length + 2 + 'ch' }">
        <div class="axis" aria-hidden="true">
          <span v-for="tick in ticks" :key="tick" :style="{ bottom: percent(tick) }">{{ count(tick) }}</span>
        </div>
        <div class="scroll">
          <div class="plot" :class="{ compact }" :style="{ minWidth: rows.length * (compact ? 26 : 48) + 'px' }">
            <div v-for="tick in ticks" :key="tick" class="rule" :style="{ bottom: percent(tick) }" />
            <button v-for="(row, i) in rows" :key="row.date" type="button" class="day"
              :class="{ current: active?.date === row.date }" :aria-label="describe(row)"
              @focus="selected = row.date" @mouseenter="selected = row.date" @click="selected = row.date">
              <template v-if="row.metrics">
                <i v-if="row.metrics.starts" class="starts" :style="{ height: percent(row.metrics.starts) }" />
                <i v-if="row.metrics.finishes" class="finishes" :style="{ height: percent(row.metrics.finishes) }" />
                <span v-if="!row.metrics.starts" class="zero">0</span>
              </template>
              <i v-else class="missing" />
              <span v-if="!compact || i % 3 === 0" class="date">{{ short(row.date) }}</span>
            </button>
          </div>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.trend { background: var(--paper); border: 1px solid var(--rule); border-radius: 8px; padding: 0 22px 14px; }
.totals { display: grid; grid-template-columns: repeat(3, 1fr); padding: 22px 0; border-bottom: 1px solid var(--rule); }
.totals div { padding-left: 6%; border-left: 1px solid var(--rule); }
.totals div:first-child { padding-left: 0; border: 0; }
dt, .hint { color: var(--muted); font-size: 12px; }
dd { margin-top: 4px; font-size: clamp(19px, 2.2vw, 30px); line-height: 1.25; letter-spacing: -.035em; font-weight: 750; }
small { margin-left: 5px; font-size: 13px; font-weight: 500; color: var(--muted); }
.heading, .legend, .modes, button, .legend span { display: flex; align-items: center; }
.heading, .legend { gap: 12px; flex-wrap: wrap; }
.heading { padding: 16px 0 12px; }
h2 { font-size: 16px; font-weight: 750; }
.modes { margin-left: auto; gap: 3px; }
button { cursor: pointer; }
.modes button { font-size: 12px; border-radius: 5px; gap: 5px; padding: 5px 8px; color: var(--muted); }
.modes button[aria-pressed=true] { font-weight: 700; color: var(--ink); background: var(--wash); }
.legend { font-size: 12px; row-gap: 6px; }
.legend span { gap: 5px; }
output { margin-left: auto; color: var(--muted); }
output b { margin-right: 6px; color: var(--ink); }
.starts { background: var(--ink); }
.finishes { background: var(--accent); }
.missing { background: repeating-linear-gradient(135deg, var(--muted) 0 1px, transparent 1px 3px); }
.legend i { height: 9px; width: 9px; border-radius: 2px; }
.chart { display: grid; grid-template-columns: var(--axis) minmax(0,1fr); font-size: 11px; }
.axis, .plot { height: 144px; position: relative; margin: 20px 0 30px; }
.axis span { position: absolute; right: 10px; transform: translateY(50%); color: var(--muted); }
.scroll { overflow: auto; scrollbar-width: thin; }
.plot { display: flex; }
.rule { position: absolute; width: 100%; border-top: 1px solid var(--rule); }
.day { position: relative; flex: 1; justify-content: center; align-items: flex-end; gap: 3%; min-width: 0; }
.day.current { background: color-mix(in srgb, var(--ink) 4%, transparent); }
.day:focus-visible { outline: 2px solid var(--accent); outline-offset: -2px; }
.day i { width: min(26%, 20px); min-height: 2px; border-radius: 2px 2px 0 0; }
.day .missing { height: 9px; opacity: .65; }
.zero, .date { color: var(--muted); }
.date { position: absolute; top: calc(100% + 7px); white-space: nowrap; }
.compact .day:first-of-type .date { left: 0; }
.compact .day:last-of-type .date { right: 0; }
.current .date { font-weight: 700; color: var(--ink); }
.table-area { max-height: 300px; }
table { width: 100%; min-width: 400px; text-align: right; font-size: 13px; }
th, td { padding: 9px 6px; border-bottom: 1px solid var(--rule); }
th:first-child { text-align: left; }
tbody th { font-weight: 500; }
thead th { position: sticky; top: 0; background: var(--paper); }
@media (max-width: 600px) {
  .trend { padding: 0 12px 10px; }
  .heading { gap: 6px; }
  .totals { padding: 16px 0; }
  .legend output { width: 100%; }
}
</style>
