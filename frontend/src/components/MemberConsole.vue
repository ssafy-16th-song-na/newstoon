<script setup>
import { onMounted, onUnmounted, reactive } from "vue";
import { ChevronLeft, ChevronRight, RefreshCw, Search } from "lucide-vue-next";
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
    <dl class="summary grid grid-cols-2 lg:grid-cols-4">
      <div v-for="[key, title] in summaries" :key="key">
        <dt>{{ title }}</dt>
        <dd :class="['font-mono-num', key]">{{ state.counts ? state.counts[key].toLocaleString() + '명' : '—' }}</dd>
      </div>
    </dl>

    <form class="flex flex-wrap gap-2 items-center" role="search" @submit.prevent="search">
      <label class="relative grow">
        <Search class="absolute left-3 top-2.5 muted" :size="16" aria-hidden="true" />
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
    <div class="flex items-center justify-between gap-3">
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
            <td>{{ member.role === "ADMIN" ? "관리자" : "일반 회원" }}</td>
            <td class="font-mono-num">{{ joined(member).slice(0, 10) }}</td>
            <td :class="member.status === 'ACTIVE' ? 'active' : 'suspended'" class="font-bold">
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
                  <div><dt>선호 화풍</dt><dd>{{ state.detail.preferredStyleKey || "미설정" }}</dd></div>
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
  </section>
</template>

<style scoped>
.members {
  --line: #ddd9ce;
  --paper: #fff;
  --ink: #171717;
  --muted: #65635c;
  --good: #1f6e43;
  --bad: #b33420;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}
.dark .members {
  --line: #393832;
  --paper: #1c1b19;
  --ink: #ededea;
  --muted: #b5b3aa;
  --good: #75d09c;
  --bad: #ff907a;
}
.summary { border: 1px solid var(--line); border-radius: 8px; background: var(--paper); }
.summary > div { padding: 16px 20px; }
.summary > div + div { border-left: 1px solid var(--line); }
dt, .muted, .empty { color: var(--muted); }
dt { font-size: 12px; }
dd { font-weight: 650; margin-top: 4px; }
.summary dd { font-size: 23px; }
.active { color: var(--good); }
.danger, .suspended { color: var(--bad); }
input, select, button {
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: 6px;
  padding: 0 12px;
  height: 36px;
}
input { padding-left: 36px; min-width: 180px; }
button, select { font-weight: 600; cursor: pointer; }
button { display: inline-flex; align-items: center; gap: 6px; }
button:enabled:hover, select:enabled:hover { border-color: currentColor; }
:disabled { cursor: default; opacity: .55; }
.primary { background: var(--ink); color: var(--paper); }
.stop { background: #b33420; color: #fff; }
.empty { text-align: center; padding: 42px 0; border-top: 1px solid var(--line); }
.notice { padding: 10px 12px; background: var(--paper); border-left: 3px solid currentColor; }
table { white-space: nowrap; border-top: 2px solid currentColor; }
th, td { border-bottom: 1px solid var(--line); padding: 12px 16px; }
thead th { font-size: 12px; }
.identity { white-space: normal; overflow-wrap: anywhere; min-width: 170px; max-width: 320px; }
td button { height: 30px; font-size: 12px; }
.selected { background: color-mix(in srgb, currentColor 4%, transparent); }
.details { white-space: normal; padding: 16px; overflow-wrap: anywhere; }
</style>
