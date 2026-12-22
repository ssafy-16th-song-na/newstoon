<script setup>
import { computed } from "vue";
import { ageLabels } from "../../profileAge.js";
import { count, rate } from "../statistics.js";

const ageGroupsInOrder = Object.keys(ageLabels);
const props = defineProps({ detail: { type: Object, required: true } });
const notices = {
  EMPTY: "이 기간에는 본편을 시작한 기록이 없습니다.",
  NO_RESPONSES: "시청 기록은 있지만 연령대 응답이 없습니다.",
  SUPPRESSED: "표본 부족으로 분포를 공개할 수 없습니다. 모든 연령대의 응답이 각각 5명 미만입니다.",
};
const distribution = computed(() => {
  const { display, ageGroups, reaggregationDates } = props.detail;
  if (reaggregationDates?.length) return { dates: reaggregationDates };
  const status = display?.status;
  if (Object.hasOwn(notices, status)) return { message: notices[status] };
  const full = status === "VISIBLE";
  // 일부만 공개할 때는 서버가 허용한 인원만 사용한다. 합계나 비율을 추정하지 않는다.
  if ((!full && status !== "PARTIAL") || ageGroups?.length !== ageGroupsInOrder.length ||
      !ageGroupsInOrder.every((group, i) => group === ageGroups[i])) return null;
  const rows = ageGroupsInOrder.map((key, i) => {
    const label = ageLabels[key];
    const n = display.counts?.[i];
    return { label, members: Number.isSafeInteger(n) && n >= 5 ? n : null, share: full ? display.shares?.[i] : null };
  });
  if (full && (!Number.isSafeInteger(display.respondents) ||
      rows.some(row => row.members === null || !Number.isFinite(row.share) || row.share < 0 || row.share > 100) ||
      rows.reduce((sum, row) => sum + row.members, 0) !== display.respondents)) return null;
  return { rows, total: full ? display.respondents : null };
});
</script>

<template>
  <section class="ages" aria-label="응답 회원 연령대">
    <header>
      <h2>응답 회원 연령대</h2>
      <b v-if="distribution?.total">{{ count(distribution.total) }}명</b>
    </header>
    <p class="description">기사별로 여러 번 시청한 회원도 한 번만 셉니다.</p>
    <p v-if="!distribution" class="notice" role="status">연령대 분포를 확인할 수 없습니다.</p>
    <div v-else-if="distribution.dates" class="notice" role="status">
      <strong>다시 집계할 날짜가 있습니다.</strong>
      <p>배치 현황에서 다음 날짜를 재집계하면 연령대 분포를 볼 수 있습니다.</p>
      <p>{{ distribution.dates.join(", ") }}</p>
    </div>
    <p v-else-if="distribution.message" role="status" class="notice">{{ distribution.message }}</p>
    <template v-else>
      <dl>
        <div v-for="row in distribution.rows" :key="row.label">
          <dt>{{ row.label }}</dt>
          <dd v-if="row.members !== null">
            <span v-if="row.share !== null" class="track" aria-hidden="true">
              <i :style="{ width: row.share + '%' }" />
            </span>
            <b>{{ count(row.members) }}명</b>
            <span v-if="row.share !== null" class="share">{{ rate(row.share) }}</span>
          </dd>
          <dd v-else class="hidden-count">표본 부족</dd>
        </div>
      </dl>
      <p v-if="distribution.total" class="note">비율은 연령대를 선택한 회원 기준입니다. 현재 프로필의 연령대를 반영합니다.</p>
      <p v-else class="note">5명 미만인 구간의 인원과 전체 응답자 수, 모든 비율은 공개하지 않습니다.</p>
    </template>
  </section>
</template>

<style scoped>
.ages {
  padding: 22px; background: var(--paper); border: 1px solid var(--rule); border-radius: 8px;
  display: flex; flex-direction: column; min-width: 0;
}
header, dl div, dd { display: flex; align-items: center; gap: 12px; }
header { justify-content: space-between; font-size: 16px; font-weight: 750; }
header b { color: var(--accent); }
.description, .note, .hidden-count { color: var(--muted); font-size: 12px; line-height: 1.6; }
.description { margin: 6px 0 15px; }
dl { flex: 1; display: grid; grid-template-rows: repeat(5, minmax(38px, 1fr)); }
dl div { border-top: 1px solid var(--rule); }
dt { width: 46px; font-weight: 650; }
dd { flex: 1; justify-content: flex-end; }
.track { flex: 1; height: 8px; border-radius: 2px; background: var(--wash); }
.track i { display: block; background: var(--accent); border-radius: inherit; height: 100%; }
.share { width: 58px; text-align: right; }
.note { border-top: 1px solid var(--rule); padding-top: 14px; }
.notice { margin: auto 0; padding: 18px; background: var(--wash); line-height: 1.7; border-radius: 6px; }
.notice p { margin-top: 6px; }
</style>
