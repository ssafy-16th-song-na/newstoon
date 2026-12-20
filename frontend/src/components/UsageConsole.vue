<script setup>
import { computed, onMounted, onUnmounted, reactive } from "vue";
import { ChevronLeft, ChevronRight } from "lucide-vue-next";
import { count, sources } from "../admin/statistics.js";
import { amounts, createUsage, defaultFilters, groupLabel, groups, outcomes, purposes, reasonLabel } from "../admin/usage.js";

const emit = defineEmits(["unauthorized"]);
const { state, load, dispose } = createUsage(() => emit("unauthorized"));
const draft = reactive({ ...state.filters });
const report = computed(() => state.report);
const total = computed(() => report.value?.summary);
const runs = computed(() => report.value?.execution ? [report.value.execution]
  : report.value?.items.map(row => row.execution).filter(Boolean) ?? []);
const peak = computed(() => Math.max(1, ...report.value.items.map(row => row.totals.attempts)));
const number = value => value == null ? "—" : count(value);
const title = { EXECUTION: "실행 ID", ARTICLE: "기사 ID", DAY: "날짜", MODEL: "요청 모델", PURPOSE: "용도" };

function show(group = state.group, page = 0) {
  Object.assign(draft, state.filters);
  load(state.filters, group, page);
}
function reset() {
  Object.assign(draft, defaultFilters());
  load(draft, "EXECUTION");
}
function inspect(id) {
  Object.assign(draft, state.filters, { executionId: id });
  load(draft, "EXECUTION");
}
onMounted(() => load());
onUnmounted(dispose);
</script>

<template>
  <section class="usage" aria-label="GMS 사용량" :aria-busy="state.loading">
    <header>
      <h2>GMS 사용량</h2>
      <span>한국시간 기준 · 최대 31일 · 사전 제작, 모의 실행, 로컬 처리 제외</span>
    </header>
    <form @submit.prevent="load(draft)">
      <label>시작일<input v-model="draft.from" type="date" required /></label>
      <label>종료일<input v-model="draft.to" type="date" required /></label>
      <label>실행 ID<input v-model.trim="draft.executionId" inputmode="numeric" maxlength="19" placeholder="전체" /></label>
      <label>기사 ID<input v-model.trim="draft.articleId" inputmode="numeric" maxlength="19" placeholder="전체" /></label>
      <label>공급자
        <select v-model="draft.provider">
          <option value="">GMS 전체</option>
          <option v-for="(name, key) in sources" :key="key" :value="key">{{ name }}</option>
        </select>
      </label>
      <label>용도
        <select v-model="draft.purpose">
          <option value="">전체</option>
          <option v-for="(name, key) in purposes" :key="key" :value="key">{{ name }}</option>
        </select>
      </label>
      <label>요청 모델<input v-model.trim="draft.model" maxlength="128" placeholder="모델명" /></label>
      <button type="submit" class="primary">조회</button>
      <button type="button" @click="reset">초기화</button>
    </form>

    <div class="tabs" role="group" aria-label="집계 기준">
      <button v-for="(name, key) in groups" :key="key" :aria-pressed="state.group === key"
              @click="load(draft, key)">{{ name }}</button>
    </div>
    <p v-if="state.loading" class="message" role="status">사용량을 불러오고 있습니다.</p>
    <div v-else-if="state.error" role="alert" class="message">
      {{ state.error }}
      <button v-if="state.forbidden" @click="emit('unauthorized')">관리자 로그인</button>
      <button v-else-if="!state.invalid" @click="show(state.group, state.page)">다시 시도</button>
    </div>
    <template v-else-if="report">
      <dl v-if="report.totalElements" class="summary">
        <div><dt>전송 시도</dt><dd>{{ count(total.attempts) }}회</dd></div>
        <div><dt>전송 후 실패 / 대기</dt><dd>{{ count(total.failed) }} / {{ count(total.pending) }}</dd></div>
        <div><dt>재시도</dt><dd>{{ count(total.retries) }}회</dd></div>
        <div><dt>차단 / 전송 전 실패</dt><dd>{{ count(total.blocked) }} / {{ count(total.beforeDispatchFailures) }}</dd></div>
        <div><dt>토큰 / 이미지</dt><dd>{{ number(total.totalTokens) }} / {{ number(total.images) }}</dd></div>
        <div><dt>추정 비용</dt><dd v-for="amount in amounts(total)" :key="amount">{{ amount }}</dd></div>
      </dl>
      <p v-if="!report.items.length" class="message" role="status">조회 조건에 해당하는 GMS 기록이 없습니다.</p>
      <template v-else>
        <div class="scroll">
          <table>
            <caption>{{ groups[state.group] }} 사용량 · {{ count(report.totalElements) }}개</caption>
            <thead><tr>
              <th scope="col">{{ title[state.group] }}</th><th scope="col">시도</th><th scope="col">실패 / 대기</th>
              <th scope="col">재시도</th><th scope="col">차단 / 전송 전 실패</th>
              <th scope="col">입력 / 출력 / 합계 토큰</th><th scope="col">장수</th><th scope="col">추정 비용</th>
            </tr></thead>
            <tbody>
              <tr v-for="{ key, totals } in report.items" :key="key">
                <th scope="row">
                  <button v-if="state.group === 'EXECUTION' && key !== 'UNASSIGNED'" class="link"
                          @click="inspect(key)">#{{ key }}</button>
                  <template v-else>{{ groupLabel(state.group, key) }}</template>
                </th>
                <td>
                  <span v-if="state.group === 'DAY'" class="bar" aria-hidden="true">
                    <i :style="{ width: (totals.attempts / peak) * 100 + '%' }"></i>
                  </span>
                  {{ count(totals.attempts) }}
                </td>
                <td>{{ count(totals.failed) }} / {{ count(totals.pending) }}</td>
                <td>{{ count(totals.retries) }}</td>
                <td>{{ count(totals.blocked) }} / {{ count(totals.beforeDispatchFailures) }}</td>
                <td>{{ number(totals.inputTokens) }} / {{ number(totals.outputTokens) }} / {{ number(totals.totalTokens) }}</td>
                <td>{{ number(totals.images) }}</td>
                <td><div v-for="amount in amounts(totals)" :key="amount">{{ amount }}</div></td>
              </tr>
            </tbody>
          </table>
        </div>
        <p class="note">추정 비용은 단위별로 확인된 금액만 더했습니다. 미확인은 비용을 계산할 수 없는 요청이며, — 는 보고된 값이 없다는 뜻입니다.</p>
        <nav v-if="report.hasNext || state.page" aria-label="사용량 페이지">
          <button :disabled="!state.page" @click="show(state.group, state.page - 1)"><ChevronLeft :size="14" />이전</button>
          {{ state.page + 1 }} / {{ Math.ceil(report.totalElements / report.size) }}
          <button :disabled="!report.hasNext" @click="show(state.group, state.page + 1)">다음<ChevronRight :size="14" /></button>
        </nav>
      </template>
      <section v-if="runs.length" class="limits" aria-label="실행별 호출 한도">
        <h3>실행별 호출 한도</h3>
        <p class="note">남은 횟수는 이전 실행에서 이어받은 컷까지 반영합니다. 필터와 무관하며 차단 중에는 사용할 수 없습니다. 팀 크레딧 잔액은 제공되지 않습니다.</p>
        <div v-for="run in runs" :key="run.executionId" class="run">
          <strong>#{{ run.executionId }}</strong>
          <span v-for="(name, key) in { storyboard: '대본', images: '이미지' }" :key="key">
            {{ name }} {{ run[key].used }} / {{ run[key].allowed }}회 · 남음 {{ run[key].remaining }}회
          </span>
          <div>
            <strong v-if="run.blockedReason" class="warn">진행 중지 · {{ reasonLabel(run.blockedReason) }}</strong>
            <span v-for="(call, index) in run.calls" :key="index" class="call">
              {{ call.cutNo ? call.cutNo + '컷' : '대본' }} {{ outcomes[call.outcome] }}
              {{ call.confirmedNotSent ? '(미수신 확인)' : '' }}
            </span>
            <span v-if="!run.calls.length">전송 기록 없음</span>
          </div>
        </div>
      </section>
    </template>
  </section>
</template>

<style scoped>
.usage {
  --paper: #fff; --ink: #1e2023; --accent: #bc301c; --rule: #dedbd3; --wash: #efede6; --muted: #66645d;
  color: var(--ink); font-size: 13px; font-variant-numeric: tabular-nums;
}
.dark .usage {
  --paper: #1c1b19; --ink: #ededea; --accent: #ff816b; --rule: #3e3c37; --wash: #32302c;
  --muted: #b3afa5; color-scheme: dark;
}
h2, h3 { font-weight: 750; font-size: 17px; }
header, nav, .tabs { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
header span, label, dt, .note, thead, caption { color: var(--muted); font-size: 12px; }
form { display: grid; grid-template-columns: repeat(2, 142px) 1fr 1fr 136px 86px 1.2fr auto auto; gap: 8px; align-items: end; margin: 16px 0; }
input, select, button {
  background: var(--paper); color: var(--ink); border: 1px solid var(--rule); padding: 0 9px;
  border-radius: 5px; height: 34px; font-size: 13px; min-width: 0;
}
label { min-width: 0; }
input, select { width: 100%; display: block; margin-top: 4px; }
button { display: inline-flex; align-items: center; gap: 4px; cursor: pointer; white-space: nowrap; }
button:disabled { opacity: .45; cursor: default; }
button:enabled:hover { border-color: var(--ink); }
.primary { background: var(--ink); color: var(--paper); }
.tabs { gap: 19px; border-bottom: 1px solid var(--rule); }
.tabs button, .link { background: transparent; border: 0; border-radius: 0; padding: 0; font-weight: 600; }
.tabs button { height: 40px; color: var(--muted); border-bottom: 2px solid transparent; }
.tabs [aria-pressed=true] { color: var(--ink); border-color: currentColor; }
.summary { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 16px; padding: 20px 0; }
dd { font-size: 19px; font-weight: 700; overflow-wrap: anywhere; }
dd + dd { font-size: 13px; }
.scroll { overflow: auto; }
table { width: 100%; font-size: 13px; white-space: nowrap; border-collapse: collapse; text-align: right; }
caption { text-align: left; padding-bottom: 8px; }
th, td { border-bottom: 1px solid var(--rule); padding: 10px; }
thead { background: var(--wash); border-top: 1px solid var(--ink); }
th:first-child { text-align: left; }
.link, .warn { color: var(--accent); }
.link { text-decoration: underline; height: auto; text-underline-offset: 3px; }
.bar { width: 90px; background: var(--wash); height: 6px; display: inline-block; vertical-align: middle; margin-right: 8px; }
.bar i { display: block; height: 100%; background: var(--accent); }
.note { margin: 8px 0 14px; line-height: 1.6; }
nav { justify-content: center; }
.limits { margin-top: 26px; }
.run { display: grid; grid-template-columns: minmax(80px, auto) 165px 165px 1fr; border-top: 1px solid var(--rule); padding: 12px 0; gap: 8px; }
.warn { display: block; }
.call { display: inline-block; margin-right: 10px; }
.message { text-align: center; padding: 36px 0; }
.message button { margin-left: 10px; }
@media (max-width: 1000px) {
  form { grid-template-columns: repeat(auto-fit, minmax(145px, 1fr)); }
  .run { grid-template-columns: 1fr 1fr; }
}
</style>
