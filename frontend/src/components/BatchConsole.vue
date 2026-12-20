<script setup>
import { computed, onUnmounted, ref, watch } from "vue";
import { ArrowUpRight, ChevronLeft, ChevronRight, Play, RefreshCw } from "lucide-vue-next";
import { active, createBatchConsole, providers, publicPath, retryable, stages, states } from "../admin/batch.js";

const props = defineProps({ executionId: { type: String, default: null } });
const emit = defineEmits(["select", "failedCount", "unauthorized"]);
const { state, refresh, submit, aggregate, locked, dispose } = createBatchConsole(emit);
const date = ref(new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Seoul" }).format(new Date()));
const run = computed(() => state.detail);
const provider = ref("POLICY_BRIEFING");
const mode = ref("MOCK");
const pending = ref(null);
const notSent = ref(false);
const time = value => value?.replace("T", " ").slice(0, 19) ?? "—";
const name = { collect: "수집·판정", storyboard: "대본", images: "이미지", publish: "게시", aggregateViews: "시청 집계" };
const tone = row => row.status === "FAILED" ? "warning" : active(row) ? "live" : "";
const filters = ["STARTING", "STARTED", "COMPLETED", "FAILED", "STOPPING", "STOPPED", "ABANDONED", "UNKNOWN"];

watch(() => props.executionId, id => {
  pending.value = null;
  refresh(id);
}, { immediate: true });
watch(() => state.gms, allowed => {
  if (!allowed) {
    mode.value = "MOCK";
    pending.value = null;
  }
});
onUnmounted(dispose);

function request(retry) {
  const choice = retry ? run.value.generation : { provider: provider.value, mode: mode.value };
  const params = { provider: choice.provider, mode: choice.mode, retryId: retry ? run.value.executionId : null };
  if (params.mode === "MOCK") return submit(params);
  notSent.value = false;
  pending.value = params;
}

function confirm() {
  const choice = pending.value;
  pending.value = null;
  mode.value = "MOCK";
  submit({ ...choice, confirmed: true, notSent: notSent.value });
}
</script>

<template>
  <section class="console space-y-5 text-sm" aria-label="뉴스툰 배치">
    <form class="sheet controls" @submit.prevent="request(false)">
      <div class="grow">
        <h2>뉴스툰 생성</h2>
        <p class="muted mt-1">{{ state.gms ? 'GMS 실행 시 크레딧이 소모될 수 있습니다.' : 'MOCK은 외부 호출과 게시 없이 검증합니다.' }}</p>
      </div>
      <label>기사 출처
        <select v-model="provider" :disabled="locked() || !!pending">
          <option v-for="(label, key) in providers" :key="key" :value="key">{{ label }}</option>
        </select>
      </label>
      <label>실행 모드
        <select v-model="mode" :disabled="locked() || !!pending">
          <option>MOCK</option>
          <option value="GMS" :disabled="!state.gms">{{ state.gms ? "GMS" : "GMS · 비활성" }}</option>
        </select>
      </label>
      <button class="primary" :disabled="locked() || !!pending">
        <Play :size="14" />수동 실행
      </button>
    </form>

    <form class="sheet controls" @submit.prevent="!pending && aggregate(date)">
      <div class="grow">
        <h2>일별 시청 통계</h2>
        <p class="muted mt-1">선택한 날에 시작한 시청을 집계합니다. 다시 실행하면 늦게 도착한 마무리까지 반영합니다.</p>
      </div>
      <label>시청 시작일 (한국 시간)
        <input v-model="date" type="date" required :disabled="locked() || !!pending" />
      </label>
      <button class="primary" :disabled="locked() || !!pending || !date">
        <RefreshCw :size="14" />통계 집계
      </button>
    </form>

    <div v-if="pending" class="sheet space-y-3" role="alert">
      <h2 class="warning">{{ providers[pending.provider] }} · GMS {{ pending.retryId ? '#' + pending.retryId + ' 재실행' : '실행' }}</h2>
      <p>기사 최대 1건, 대본 1회, 본편 이미지 4장까지 생성합니다. 크레딧이 소모될 수 있으며 성공하면 피드에 공개됩니다.</p>
      <label v-if="pending.retryId && run?.generation?.reviewRequired" class="flex gap-2 items-center">
        <input v-model="notSent" type="checkbox" /> 공급자 전송 기록을 대조해 미수신을 확인했습니다.
      </label>
      <div class="flex gap-2">
        <button class="primary" :disabled="locked() || (pending.retryId && run?.generation?.reviewRequired && !notSent)" @click="confirm">GMS 실행 확인</button>
        <button @click="pending = null">취소</button>
      </div>
    </div>

    <p v-if="state.error || state.message" role="alert" class="warning flex items-center gap-3 flex-wrap">
      {{ state.error || state.message }}
      <button :disabled="state.loading" @click="refresh()">다시 조회</button>
      <button v-if="executionId && state.error" @click="emit('select', null)">목록으로</button>
    </p>
    <p v-if="state.submitting" class="muted" role="status">배치 요청을 접수하고 있습니다.</p>
    <button v-if="state.runningId && state.runningId !== executionId" class="live" @click="emit('select', state.runningId)">
      실행 #{{ state.runningId }} 진행 중 · 상세 보기
    </button>
    <article v-if="run" class="sheet space-y-4" aria-label="실행 상세">
      <div class="bar">
        <h2>실행 #{{ run.executionId }} <span class="ml-2" :class="tone(run)" role="status">{{ run.result === 'BLOCKED' && run.failure?.reason?.includes('LIMIT') ? '한도 차단' : states[run.result] }}</span></h2>
        <span class="muted grow">
          <template v-if="run.statistics">일별 시청 통계 · {{ run.statistics.date }} 기준</template>
          <template v-else-if="run.generation">{{ providers[run.generation.provider] }} · {{ run.generation.mode }}</template>
          · {{ time(run.startedAt || run.createdAt) }}
        </span>
        <button :disabled="state.submitting" v-if="run.previousExecutionId" @click="emit('select', run.previousExecutionId)">이전 실행 #{{ run.previousExecutionId }}</button>
        <button :disabled="state.submitting" @click="emit('select', null)">상세 닫기</button>
      </div>
      <div v-if="run.statistics" class="bar" aria-live="polite">
        <template v-if="run.status === 'COMPLETED'">
          <strong>시작 {{ run.statistics.starts }}건</strong>
          <strong>마무리 도달 {{ run.statistics.finishes }}건</strong>
          <span class="muted">기사 {{ run.steps[0]?.writeCount }}개</span>
        </template>
        <span v-else-if="active(run)" class="live">시청 기록 집계 중 · 2초마다 갱신</span>
        <span v-if="run.endedAt" class="muted">종료 {{ time(run.endedAt) }}</span>
      </div>
      <ol v-else-if="run.generation" class="progress" aria-live="polite">
        <li v-for="([label, value], index) in stages(run)" :key="label">
          <span class="muted">0{{ index + 1 }} &nbsp;{{ label }}</span>
          <strong :class="{ warning: name[run.failure?.step]?.includes(label) }">{{ value }}</strong>
        </li>
      </ol>
      <div v-if="run.failure" class="bar">
        <div class="grow">
          <p class="warning font-bold">{{ name[run.failure.step] }} {{ run.failure.cut ? run.failure.cut + '컷' : '' }} {{ run.failure.message }}</p>
          <p class="muted mt-1">{{ run.failure.reason }} <span v-if="run.generation?.reviewRequired">· 미수신이 확실할 때만 재실행하세요.</span></p>
        </div>
        <button v-if="run.statistics" :disabled="locked() || !!pending" @click="aggregate(run.statistics.date)">
          같은 날짜 다시 집계
        </button>
        <button :disabled="state.submitting" v-else-if="run.generation?.retryExecutionId" @click="emit('select', run.generation.retryExecutionId)">
          관련 실행 #{{ run.generation.retryExecutionId }}
        </button>
        <button v-else-if="retryable(run)" :disabled="locked() || !!pending || (run.generation.mode === 'GMS' && !state.gms)" @click="request(true)">
          <RefreshCw :size="13" /> {{ run.generation.mode }} 재실행
        </button>
        <span v-else class="muted">재실행 불가</span>
      </div>
      <div v-if="run.generation" class="bar">
        <span class="muted grow">전송 {{ run.generation.attempts }}회 · 재사용 {{ run.generation.reusedCuts }}장
          <template v-if="active(run)"> · 2초마다 갱신</template>
          <template v-if="run.endedAt"> · 종료 {{ time(run.endedAt) }}</template>
        </span>
        <a v-if="publicPath(run)" class="primary" :href="publicPath(run)">새 공개본 보기 <ArrowUpRight :size="16" /></a>
      </div>
      <details :key="run.executionId">
        <summary class="cursor-pointer font-semibold">단계별 기록 ({{ run.steps.length }})</summary>
        <p v-for="step in run.steps" :key="step.name" class="mt-2 text-xs">
          {{ name[step.name] || step.name }} · {{ states[step.status] }} · {{ time(step.startedAt) }} ~ {{ time(step.endedAt) }}
          · 읽기 {{ step.readCount }} · 쓰기 {{ step.writeCount }} · 제외 {{ step.filterCount }} · 건너뜀 {{ step.skipCount }} · 롤백 {{ step.rollbackCount }}
        </p>
        <p v-for="(count, reason) in run.generation?.skipped" :key="reason" class="muted mt-2">{{ reason }} {{ count }}건</p>
        <p v-for="(call, i) in run.generation?.calls" :key="i" class="muted mt-2">{{ call.purpose }} {{ call.cutNo }} · {{ call.outcome }}</p>
      </details>
    </article>
    <p v-else-if="executionId && state.loading" role="status">실행 #{{ executionId }} 확인 중…</p>

    <div class="bar">
      <h2 class="grow">실행 이력 <span v-if="state.records" class="muted">{{ state.records.totalElements }}건</span></h2>
      <select aria-label="상태 필터" :value="state.status" :disabled="state.submitting" @change="refresh(executionId, 0, $event.target.value)">
        <option value="">전체 상태</option>
        <option v-for="key in filters" :key="key" :value="key">{{ states[key] }}</option>
      </select>
      <button :disabled="state.loading || state.submitting" @click="refresh()"><RefreshCw :size="14" /> 새로고침</button>
    </div>
    <div class="overflow-x-auto">
      <table>
        <thead><tr><th>실행 ID</th><th>시작 시각</th><th>작업</th><th>출처·모드 / 기준일</th><th>처리 결과</th><th>결과</th></tr></thead>
        <tbody>
          <tr v-for="row in state.records?.items" :key="row.executionId" :class="{ selected: row.executionId === executionId }"
              @click="!state.submitting && emit('select', row.executionId)">
            <td><button class="link" :disabled="state.submitting" :aria-label="'실행 상세 #' + row.executionId">#{{ row.executionId }}</button></td>
            <td>{{ time(row.startedAt || row.createdAt) }}</td>
            <template v-if="row.statistics">
              <td>시청 집계</td><td>{{ row.statistics.date }}</td>
              <td>{{ row.status === "COMPLETED" ? "시작 " + row.statistics.starts + " · 도달 " + row.statistics.finishes : "—" }}</td>
            </template>
            <template v-else-if="row.generation">
              <td>뉴스툰 생성</td><td>{{ providers[row.generation.provider] }} · {{ row.generation.mode }}</td>
              <td>이미지 {{ row.generation.completedCuts }}/4</td>
            </template>
            <td v-else colspan="3">{{ row.jobName }}</td>
            <td :class="tone(row)">{{ states[row.result] }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="!state.records?.items.length && !state.error" class="muted text-center py-4">
      {{ state.loading ? "실행 이력을 불러오고 있습니다." : "해당하는 실행 이력이 없습니다." }}
    </p>
    <div v-if="state.page || state.records?.hasNext" class="bar justify-end">
      <button :disabled="!state.page || state.loading || state.submitting" @click="refresh(executionId, state.page - 1)"><ChevronLeft :size="14" /> 이전</button>
      {{ state.page + 1 }}
      <button :disabled="!state.records?.hasNext || state.loading || state.submitting" @click="refresh(executionId, state.page + 1)">다음 <ChevronRight :size="14" /></button>
    </div>
  </section>
</template>

<style scoped>
.console { --rule: color-mix(in srgb, currentColor 17%, transparent); --paper: #fff; --ink: #171717; font-variant-numeric: tabular-nums; }
.dark .console { --paper: #1c1b19; --ink: #ededea; }
h2 { font-size: 16px; font-weight: 750; }
.muted { font-size: 12px; color: color-mix(in srgb, currentColor 71%, transparent); }
.warning { color: #bf371f; }
.live { color: #147362; }
.dark .warning { color: #ff907a; }
.dark .live { color: #83d9bd; }
.sheet { border: 1px solid var(--rule); border-radius: 8px; background: var(--paper); padding: 18px 20px; }
.controls, .bar { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; }
.controls { align-items: flex-end; }
.controls label { font-size: 12px; font-weight: 600; }
.controls select, .controls input { display: block; margin-top: 5px; min-width: 132px; }
button, select, input[type="date"], a { cursor: pointer; display: inline-flex; align-items: center; gap: 6px; border-radius: 6px; border: 1px solid var(--rule); padding: 0 12px; height: 36px; font-size: 13px; font-weight: 600; background: var(--paper); }
button:disabled, select:disabled { cursor: default; opacity: .55; }
button:enabled:hover, a:hover, select:enabled:hover { border-color: currentColor; }
.primary { background: var(--ink); color: var(--paper); padding: 0 18px; }
.progress { display: grid; grid-template-columns: repeat(6, 1fr); border-block: 1px solid var(--rule); }
.progress li { padding: 14px 6px; }
.progress strong { display: block; margin-top: 3px; font-size: 16px; }
table { width: 100%; white-space: nowrap; text-align: left; font-size: 13px; }
th, td { border-bottom: 1px solid var(--rule); padding: 11px 14px; }
th { border-top: 2px solid currentColor; font-size: 12px; }
tbody tr { cursor: pointer; }
tbody tr:hover, .selected { background: color-mix(in srgb, currentColor 5%, transparent); }
.link { text-decoration: underline; text-underline-offset: 3px; background: none; padding: 0; height: auto; border: 0; }
@media (max-width: 810px) { .progress { grid-template-columns: repeat(3, 1fr); } }
</style>
