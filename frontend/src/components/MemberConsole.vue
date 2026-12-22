<script setup>
import { onMounted, onUnmounted, reactive } from "vue";
import { ChevronLeft, ChevronRight, RefreshCw, Search } from "lucide-vue-next";
import { labels } from "../variants.js";
import { createMembers, initialFilters, statusText } from "../admin/members.js";

const emit = defineEmits(["unauthorized"]);
const { state, load, openDetail, closeDetail, changeStatus, dispose } =
  createMembers(() => emit("unauthorized"));
const filters = reactive({ ...initialFilters });
const summaries = [
  ["total", "전체 회원"], ["active", "정상 이용"], ["admins", "관리자"], ["suspended", "이용 정지"],
];

function search() {
  load(filters, 0);
}

function reset() {
  Object.assign(filters, initialFilters);
  search();
}

function reload() {
  Object.assign(filters, state.filters);
  load(state.filters, state.page, true);
}

const label = member => member.status === "ACTIVE" ? "이용 정지" : "정지 해제";
const joined = member => member.createdAt.replace("T", " ").slice(0, 19);
onMounted(() => load());
onUnmounted(dispose);
</script>

<template>
  <section class="members space-y-5" aria-label="회원 관리">
    <dl class="summary">
      <div v-for="[key, title] in summaries" :key="key">
        <dt>{{ title }}</dt>
        <dd :class="key">{{ state.counts ? state.counts[key].toLocaleString() + '명' : '—' }}</dd>
      </div>
    </dl>

    <div class="directory">
      <form class="search" role="search" @submit.prevent="search">
        <label class="relative grow">
          <Search class="absolute left-3 top-3.5 muted" :size="16" aria-hidden="true" />
          <input v-model="filters.q" type="search" class="w-full" aria-label="회원 검색"
            placeholder="닉네임 또는 이메일 검색" :disabled="state.saving" />
        </label>
        <select v-model="filters.role" aria-label="회원 권한 필터" :disabled="state.saving" @change="search">
          <option value="ALL">전체 권한</option>
          <option value="USER">일반 회원</option>
          <option value="ADMIN">관리자</option>
        </select>
        <select v-model="filters.status" aria-label="회원 상태 필터" :disabled="state.saving" @change="search">
          <option value="ALL">전체 상태</option>
          <option value="ACTIVE">정상</option>
          <option value="SUSPENDED">이용 정지</option>
        </select>
        <button class="primary" type="submit" :disabled="state.saving">검색</button>
        <button type="button" :disabled="state.saving" @click="reset">초기화</button>
      </form>

      <p v-if="state.notice" class="notice" role="status">{{ state.notice }}</p>
      <div class="list-head">
        <h2 class="text-base font-bold">회원 목록
          <span v-if="state.records" class="muted text-xs font-normal ml-1">{{ state.records.totalElements.toLocaleString() }}명</span>
        </h2>
        <button :disabled="state.loading || state.saving" @click="reload"><RefreshCw :size="13" /> 새로고침</button>
      </div>
      <div v-if="state.error" role="alert" class="flex flex-wrap items-center gap-3 danger">
        <p>회원 목록을 불러오지 못했습니다. {{ state.error }}</p>
        <button @click="reload">다시 조회</button>
      </div>
      <p v-else-if="state.loading" class="empty" role="status">회원 목록을 불러오고 있습니다.</p>
      <p v-else-if="!state.records?.items.length" class="empty" role="status">검색 조건에 일치하는 회원이 없습니다.</p>
      <div v-else class="overflow-x-auto">
        <table class="w-full text-left">
          <caption class="sr-only">회원 검색 결과</caption>
          <thead>
            <tr><th>회원 정보</th><th>권한</th><th>가입일</th><th>이용 상태</th><th class="text-right">관리</th></tr>
          </thead>
          <tbody v-for="member in state.records.items" :key="member.userId">
            <tr :class="{ selected: state.selectedId === member.userId }">
              <th scope="row" class="identity">
                <strong>{{ member.nickname }}</strong>
                <span class="muted block text-xs mt-1 font-normal">{{ member.email }}</span>
              </th>
              <td class="role"><span :class="{ admin: member.role === 'ADMIN' }">{{ member.role === "ADMIN" ? "관리자" : "일반 회원" }}</span></td>
              <td class="joined">{{ joined(member).slice(0, 10) }}</td>
              <td :class="member.status === 'ACTIVE' ? 'active' : 'suspended'" class="status">
                {{ statusText[member.status] }}
              </td>
              <td>
                <div class="flex gap-2 justify-end">
                  <button :disabled="state.saving" :aria-expanded="state.selectedId === member.userId"
                    @click="state.selectedId === member.userId ? closeDetail() : openDetail(member)">
                    {{ state.selectedId === member.userId ? "접기" : "상세" }}
                  </button>
                  <button v-if="member.role === 'USER'" :class="{ danger: member.status === 'ACTIVE' }"
                    :disabled="state.saving || (state.selectedId === member.userId && state.confirming)"
                    @click="openDetail(member, true)">{{ label(member) }}</button>
                </div>
              </td>
            </tr>
            <tr v-if="state.selectedId === member.userId" class="selected">
              <td colspan="5" class="details">
                <div v-if="state.detailError" role="alert" class="flex gap-3 items-center">
                  <span class="danger">{{ state.detailError }}</span>
                  <button @click="reload">목록 다시 조회</button>
                </div>
                <p v-else-if="!state.detail" role="status">회원 정보를 확인하고 있습니다.</p>
                <template v-else>
                  <dl class="flex flex-wrap gap-x-7 gap-y-3">
                    <div><dt>회원 ID</dt><dd>{{ state.detail.userId }}</dd></div>
                    <div><dt>가입 시각</dt><dd>{{ joined(state.detail) }}</dd></div>
                    <div><dt>선호 화풍</dt><dd>{{ labels[state.detail.preferredStyleKey] || "미설정" }}</dd></div>
                  </dl>
                  <div v-if="state.confirming" class="mt-4 flex flex-wrap items-center gap-2">
                    <div class="grow">
                      <strong>{{ state.detail.nickname }}님의 {{ member.status === "ACTIVE" ? "이용을 정지할까요?" : "이용 정지를 해제할까요?" }}</strong>
                      <p class="muted text-xs mt-1">{{ member.status === "ACTIVE"
                        ? "기존 로그인은 다음 인증 요청부터 무효가 되며, 새 로그인도 차단됩니다."
                        : "정지를 해제하면 회원이 새로 로그인할 수 있습니다." }}</p>
                    </div>
                    <button @click="state.confirming = false">취소</button>
                    <button :class="member.status === 'ACTIVE' ? 'stop' : 'primary'" @click="changeStatus">
                      {{ label(member) }} 확인
                    </button>
                  </div>
                  <p v-else-if="state.saving" class="mt-3" role="status">이용 상태를 변경하고 있습니다.</p>
                </template>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <nav v-if="state.records && (state.page > 0 || state.records.hasNext)" class="flex justify-end gap-3 items-center" aria-label="회원 목록 페이지">
        <button :disabled="!state.page || state.saving" @click="load(state.filters, state.page - 1)"><ChevronLeft :size="14" /> 이전</button>
        {{ state.page + 1 }} / {{ Math.ceil(state.records.totalElements / state.records.size) }}
        <button :disabled="!state.records.hasNext || state.saving" @click="load(state.filters, state.page + 1)">다음 <ChevronRight :size="14" /></button>
      </nav>
    </div>
  </section>
</template>

<style scoped>
.members { --bad: #c73447; --good: #087857; font-size: 14px; font-variant-numeric: tabular-nums; }
.dark .members { --good: #75d09c; --bad: #ff9a9a; }
.summary { display: grid; gap: 14px; grid-template-columns: repeat(4, minmax(0, 1fr)); }
.summary > div, .directory { background: var(--paper); box-shadow: var(--shadow); border-radius: 20px; padding: 20px 24px; }
.directory { display: grid; grid-template-columns: minmax(0,1fr); gap: 18px; }
dt, .muted, .empty, thead { color: var(--secondary); }
dt { font-size: 13px; font-weight: 560; }
dd { font-weight: 650; margin-top: 4px; }
.summary dd { font-size: 25px; font-weight: 750; }
.admin, .admins { color: var(--blue); }
.active { color: var(--good); }
.danger, .suspended { color: var(--bad); }
.status { font-weight: 650; }
.status::before { content: ""; display: inline-block; margin-right: 6px; width: 7px; height: 7px; background: currentColor; border-radius: 50%; vertical-align: 2px; }
.role span { display: inline-block; padding: 4px 10px; border-radius: 9px; font-size: 13px; font-weight: 640; background: var(--soft); }
.role .admin { background: var(--tint); }
.search, .list-head { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; justify-content: space-between; }
.list-head h2 { font-size: 19px; }
.search label { min-width: 170px; }
input, select, button { border-radius: 12px; padding: 0 14px; height: 44px; background: var(--soft); }
input { padding-left: 38px; min-width: 0; }
input:focus { outline: 2px solid var(--blue); }
button, select { font-weight: 620; }
button { display: inline-flex; align-items: center; justify-content: center; gap: 6px; }
button:enabled:hover, select:enabled:hover { box-shadow: inset 0 0 0 1px currentColor; }
.primary { background: #216fe4; color: white; }
.stop { background: #bc3042; color: white; }
.empty { text-align: center; padding: 48px 0; border-top: 1px solid var(--line); }
.notice { padding: 12px 16px; background: var(--tint); color: var(--blue); border-radius: 12px; }
table { white-space: nowrap; }
th, td { padding: 16px; }
tbody + tbody { border-top: 1px solid var(--line); }
thead th { font-size: 13px; font-weight: 600; background: var(--soft); }
thead th:first-child { border-radius: 12px 0 0 12px; }
thead th:last-child { border-radius: 0 12px 12px 0; }
.identity { white-space: normal; overflow-wrap: anywhere; min-width: 160px; max-width: 320px; }
td button, .list-head button { height: 36px; font-size: 13px; }
.selected { background: var(--tint); }
.details { white-space: normal; overflow-wrap: anywhere; }
@media (max-width: 820px) {
  .summary { grid-template-columns: 1fr 1fr; gap: 10px; }
  .summary > div, .directory { padding: 16px; border-radius: 16px; }
  .summary dd { font-size: 21px; }
  .search { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); }
  .search label { grid-column: 1/-1; }
  .search select { min-width: 0; font-size: 13px; padding: 0 7px; }
  thead { position: absolute; clip-path: inset(50%); width: 1px; height: 1px; overflow: hidden; }
  table, tbody { display: block; }
  tr { display: flex; flex-wrap: wrap; align-items: center; padding: 14px 0; gap: 10px; }
  td, th { padding: 0; font-size: 13px; }
  .identity, td:last-child { width: 100%; max-width: none; font-size: 15px; }
  .joined::before { content: "가입 "; color: var(--secondary); }
  .selected { padding: 12px; border-radius: 12px; }
}
</style>
