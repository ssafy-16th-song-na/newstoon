<script setup>
import { computed, ref } from "vue";
import {
  AlertCircle,
  ArrowUpDown,
  BarChart3,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  ExternalLink,
  Layers,
  Loader2,
  LogOut,
  Megaphone,
  Pencil,
  Pin,
  Play,
  Plus,
  RotateCw,
  Search,
  Shield,
  Trash2,
  Users,
  X,
} from "lucide-vue-next";
import { AGE_GROUP_META, NOTICE_CATEGORIES } from "../data/adminData.js";

const props = defineProps({
  notices: { type: Array, required: true },
  batchJobs: { type: Array, required: true },
  publisherStats: { type: Array, required: true },
  members: { type: Array, required: true },
  toonsCount: { type: Number, required: true },
  adminEmail: { type: String, default: "" },
});

const emit = defineEmits([
  "runManualBatch",
  "retryBatchJob",
  "createNotice",
  "updateNotice",
  "deleteNotice",
  "togglePinNotice",
  "togglePublishNotice",
  "updateMemberRole",
  "toggleMemberStatus",
  "openUserNotices",
  "adminLogout",
]);

// Active Admin Tab
const activeTab = ref("batch");

const ADMIN_TABS = [
  { id: "batch", label: "배치처리 현황", icon: Layers },
  { id: "stats", label: "신문별 통계", icon: BarChart3 },
  { id: "notices", label: "공지사항 관리", icon: Megaphone },
  { id: "members", label: "회원 관리", icon: Users },
];

// ==========================================
// 1. BATCH PROCESSING STATE & COMPUTEDS
// ==========================================
const batchStatusFilter = ref("ALL");
const manualBatchStage = ref("보도자료 수집");
const expandedBatchId = ref(null);

const MANUAL_STAGES = ["보도자료 수집", "외신 번역", "4컷 대본 생성"];

const failedBatchCount = computed(
  () => props.batchJobs.filter((j) => j.status === "FAILED").length
);

const runningBatchCount = computed(
  () => props.batchJobs.filter((j) => j.status === "RUNNING").length
);

const batchSummary = computed(() => {
  const totalRuns = props.batchJobs.length;
  const totalItems = props.batchJobs.reduce((acc, j) => acc + j.totalItems, 0);
  const successItems = props.batchJobs.reduce((acc, j) => acc + j.successItems, 0);
  const failedItems = props.batchJobs.reduce((acc, j) => acc + j.failedItems, 0);
  const successRate =
    totalItems > 0 ? ((successItems / totalItems) * 100).toFixed(1) : "100.0";
  const completedJobs = props.batchJobs.filter((j) => j.durationSec > 0);
  const avgDuration =
    completedJobs.length > 0
      ? Math.round(
          completedJobs.reduce((acc, j) => acc + j.durationSec, 0) /
            completedJobs.length
        )
      : 0;
  return {
    totalRuns,
    totalItems,
    successItems,
    failedItems,
    successRate,
    avgDuration,
  };
});

const filteredBatchJobs = computed(() => {
  if (batchStatusFilter.value === "ALL") return props.batchJobs;
  return props.batchJobs.filter((j) => j.status === batchStatusFilter.value);
});

function toggleBatchLog(jobId) {
  expandedBatchId.value = expandedBatchId.value === jobId ? null : jobId;
}

function handleTriggerManualBatch() {
  emit("runManualBatch", manualBatchStage.value);
}

// ==========================================
// 2. PUBLISHER STATS STATE & COMPUTEDS
// ==========================================
const statsPeriod = ref("7d");
const publisherTypeFilter = ref("ALL");
const statsSortKey = ref("views");
const statsSortDir = ref("desc");
const selectedStatsPublisherId = ref("ALL");

const PERIOD_OPTIONS = [
  { key: "7d", label: "최근 7일" },
  { key: "30d", label: "최근 30일" },
  { key: "all", label: "전체 누적" },
];

const PUBLISHER_TYPE_OPTIONS = [
  { key: "ALL", label: "전체 매체" },
  { key: "국내 공공", label: "국내 공공" },
  { key: "해외 외신", label: "해외 외신" },
];

function getTopAgeGroup(ageGroups) {
  let topKey = "20s";
  let topVal = -1;
  for (const meta of AGE_GROUP_META) {
    const val = ageGroups?.[meta.key] ?? 0;
    if (val > topVal) {
      topVal = val;
      topKey = meta.key;
    }
  }
  const found = AGE_GROUP_META.find((m) => m.key === topKey) || AGE_GROUP_META[1];
  return { key: found.key, label: found.label, percent: topVal };
}

const filteredPublishers = computed(() => {
  const period = statsPeriod.value;
  return props.publisherStats
    .filter(
      (p) =>
        publisherTypeFilter.value === "ALL" || p.type === publisherTypeFilter.value
    )
    .map((p) => {
      const topAge = getTopAgeGroup(p.demographics?.ageGroups);
      return {
        ...p,
        periodArticles: p.articles[period],
        periodViews: p.views[period],
        periodLikes: p.likes[period],
        topAge,
      };
    });
});

const sortedPublishers = computed(() => {
  const list = [...filteredPublishers.value];
  const key = statsSortKey.value;
  const dir = statsSortDir.value === "desc" ? -1 : 1;
  return list.sort((a, b) => {
    const valA =
      key === "articles"
        ? a.periodArticles
        : key === "views"
          ? a.periodViews
          : key === "likes"
            ? a.periodLikes
            : a[key];
    const valB =
      key === "articles"
        ? b.periodArticles
        : key === "views"
          ? b.periodViews
          : key === "likes"
            ? b.periodLikes
            : b[key];
    return (valA - valB) * dir;
  });
});

const statsSummary = computed(() => {
  const list = filteredPublishers.value;
  const totalArticles = list.reduce((acc, p) => acc + p.periodArticles, 0);
  const totalViews = list.reduce((acc, p) => acc + p.periodViews, 0);
  const avgCompletion =
    list.length > 0
      ? (
          list.reduce((acc, p) => acc + p.completionRate, 0) / list.length
        ).toFixed(1)
      : "0.0";
  const maxViews = Math.max(1, ...list.map((p) => p.periodViews));
  return {
    publisherCount: list.length,
    totalArticles,
    totalViews,
    avgCompletion,
    maxViews,
  };
});

const activeDemographics = computed(() => {
  const list = filteredPublishers.value;
  const selected =
    selectedStatsPublisherId.value === "ALL"
      ? null
      : list.find((p) => p.id === selectedStatsPublisherId.value) || null;

  if (selected && selected.demographics) {
    const ageList = AGE_GROUP_META.map((m) => ({
      ...m,
      percent: selected.demographics.ageGroups[m.key] ?? 0,
    }));
    const topAge = getTopAgeGroup(selected.demographics.ageGroups);
    const maxAgePct = Math.max(1, ...ageList.map((a) => a.percent));
    const female = selected.demographics.gender.female;
    const male = selected.demographics.gender.male;
    return {
      scopeLabel: selected.name,
      scopeSub: `${selected.type} · 선택 기간 조회 ${selected.periodViews.toLocaleString()}건 기준`,
      totalViews: selected.periodViews,
      female,
      male,
      femaleViews: Math.round((selected.periodViews * female) / 100),
      maleViews: Math.round((selected.periodViews * male) / 100),
      ageList,
      topAge,
      maxAgePct,
      isFilteredSingle: true,
    };
  }

  // Weighted average across filtered publishers by period views
  const totalViews = list.reduce((acc, p) => acc + p.periodViews, 0) || 1;
  const femaleWeighted = Math.round(
    list.reduce(
      (acc, p) => acc + (p.demographics?.gender?.female ?? 50) * p.periodViews,
      0
    ) / totalViews
  );
  const maleWeighted = 100 - femaleWeighted;

  const rawAge = {};
  let sumAge = 0;
  for (const meta of AGE_GROUP_META) {
    const val = Math.round(
      list.reduce(
        (acc, p) => acc + (p.demographics?.ageGroups?.[meta.key] ?? 0) * p.periodViews,
        0
      ) / totalViews
    );
    rawAge[meta.key] = val;
    sumAge += val;
  }
  if (sumAge !== 100) {
    rawAge["30s"] = Math.max(0, (rawAge["30s"] ?? 0) + (100 - sumAge));
  }

  const ageList = AGE_GROUP_META.map((m) => ({
    ...m,
    percent: rawAge[m.key] ?? 0,
  }));
  const topAge = getTopAgeGroup(rawAge);
  const maxAgePct = Math.max(1, ...ageList.map((a) => a.percent));

  return {
    scopeLabel:
      publisherTypeFilter.value === "ALL"
        ? "전체 연동 매체 합산"
        : `${publisherTypeFilter.value} 합산`,
    scopeSub: `총 ${list.length}개 매체 · 조회수 가중 평균 (${statsSummary.value.totalViews.toLocaleString()}건)`,
    totalViews: statsSummary.value.totalViews,
    female: femaleWeighted,
    male: maleWeighted,
    femaleViews: Math.round((statsSummary.value.totalViews * femaleWeighted) / 100),
    maleViews: Math.round((statsSummary.value.totalViews * maleWeighted) / 100),
    ageList,
    topAge,
    maxAgePct,
    isFilteredSingle: false,
  };
});

const barRankedPublishers = computed(() =>
  [...filteredPublishers.value].sort((a, b) => b.periodViews - a.periodViews)
);

function selectStatsPublisher(pubId) {
  selectedStatsPublisherId.value =
    selectedStatsPublisherId.value === pubId ? "ALL" : pubId;
}

function toggleStatsSort(key) {
  if (statsSortKey.value === key) {
    statsSortDir.value = statsSortDir.value === "desc" ? "asc" : "desc";
  } else {
    statsSortKey.value = key;
    statsSortDir.value = "desc";
  }
}

// ==========================================
// 3. NOTICES MANAGEMENT STATE & COMPUTEDS
// ==========================================
const noticeStatusFilter = ref("ALL");
const noticeSearchQuery = ref("");
const editorOpen = ref(false);
const editingNoticeId = ref(null);
const confirmDeleteNoticeId = ref(null);
const formError = ref("");

const noticeForm = ref({
  category: "SERVICE",
  title: "",
  content: "",
  author: "운영팀",
  isPinned: false,
  status: "PUBLISHED",
});

const editableCategories = computed(() =>
  NOTICE_CATEGORIES.filter((c) => c.key !== "ALL")
);

const filteredAdminNotices = computed(() => {
  const q = noticeSearchQuery.value.trim().toLowerCase();
  return [...props.notices]
    .filter((n) => {
      if (
        noticeStatusFilter.value !== "ALL" &&
        n.status !== noticeStatusFilter.value
      ) {
        return false;
      }
      if (!q) return true;
      return (
        n.title.toLowerCase().includes(q) ||
        n.content.toLowerCase().includes(q) ||
        n.author.toLowerCase().includes(q)
      );
    })
    .sort((a, b) => {
      if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
      return b.createdAt.localeCompare(a.createdAt);
    });
});

function openCreateNoticeForm() {
  activeTab.value = "notices";
  editingNoticeId.value = null;
  formError.value = "";
  noticeForm.value = {
    category: "SERVICE",
    title: "",
    content: "",
    author: "운영팀",
    isPinned: false,
    status: "PUBLISHED",
  };
  editorOpen.value = true;
}

function openEditNoticeForm(notice) {
  editingNoticeId.value = notice.id;
  formError.value = "";
  noticeForm.value = {
    category: notice.category,
    title: notice.title,
    content: notice.content,
    author: notice.author,
    isPinned: notice.isPinned,
    status: notice.status,
  };
  editorOpen.value = true;
}

function closeNoticeForm() {
  editorOpen.value = false;
  editingNoticeId.value = null;
  formError.value = "";
}

function submitNoticeForm() {
  const title = noticeForm.value.title.trim();
  const content = noticeForm.value.content.trim();
  if (!title) {
    formError.value = "공지 제목을 입력해 주세요.";
    return;
  }
  if (!content) {
    formError.value = "공지 내용을 입력해 주세요.";
    return;
  }
  const catObj =
    editableCategories.value.find((c) => c.key === noticeForm.value.category) ||
    editableCategories.value[0];

  const payload = {
    category: catObj.key,
    categoryLabel: catObj.label,
    title,
    content,
    author: noticeForm.value.author.trim() || "운영팀",
    isPinned: Boolean(noticeForm.value.isPinned),
    status: noticeForm.value.status,
  };

  if (editingNoticeId.value) {
    emit("updateNotice", editingNoticeId.value, payload);
  } else {
    emit("createNotice", payload);
  }
  closeNoticeForm();
}

function confirmDeleteNotice(id) {
  emit("deleteNotice", id);
  confirmDeleteNoticeId.value = null;
}

// ==========================================
// 4. MEMBERS MANAGEMENT STATE & COMPUTEDS
// ==========================================
const memberSearchQuery = ref("");
const memberRoleFilter = ref("ALL");
const memberStatusFilter = ref("ALL");
const expandedMemberId = ref(null);

const memberSummary = computed(() => {
  const total = props.members.length;
  const active = props.members.filter((m) => m.status === "ACTIVE").length;
  const admins = props.members.filter((m) => m.role === "ADMIN").length;
  const suspended = props.members.filter((m) => m.status === "SUSPENDED").length;
  return { total, active, admins, suspended };
});

const filteredMembers = computed(() => {
  const q = memberSearchQuery.value.trim().toLowerCase();
  return props.members.filter((m) => {
    if (memberRoleFilter.value !== "ALL" && m.role !== memberRoleFilter.value) {
      return false;
    }
    if (
      memberStatusFilter.value !== "ALL" &&
      m.status !== memberStatusFilter.value
    ) {
      return false;
    }
    if (!q) return true;
    return (
      m.name.toLowerCase().includes(q) ||
      m.nickname.toLowerCase().includes(q) ||
      m.email.toLowerCase().includes(q)
    );
  });
});

function memberStatusLabel(status) {
  if (status === "ACTIVE") return "정상";
  if (status === "DORMANT") return "휴면";
  return "정지";
}

function toggleMemberDetail(id) {
  expandedMemberId.value = expandedMemberId.value === id ? null : id;
}

function handleRoleChange(memberId, event) {
  emit("updateMemberRole", memberId, event.target.value);
}
</script>

<template>
  <div class="max-w-6xl mx-auto px-4 sm:px-6 py-6 pb-24 lg:pb-12 space-y-6">
    <!-- Admin Masthead -->
    <div
      class="flex flex-col sm:flex-row sm:items-end justify-between gap-4 pb-4 border-b-2 border-[#171717] dark:border-[#EDEDEA]"
    >
      <div>
        <h1
          class="font-editorial text-xl sm:text-2xl font-extrabold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-2"
        >
          <Shield :stroke-width="1.75" class="w-5 h-5 text-[#D9381E]" />
          <span>관리자 콘솔</span>
        </h1>
        <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84] mt-1">
          배치 파이프라인 현황, 신문·매체별 통계, 공지사항 발행 및 회원 권한을 관리합니다.
        </p>
      </div>

      <div class="flex items-center gap-2 shrink-0">
        <button
          type="button"
          class="inline-flex items-center gap-1.5 px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] hover:bg-[#FAF9F6] dark:hover:bg-[#242320] transition-colors whitespace-nowrap shrink-0"
          @click="emit('openUserNotices')"
        >
          <ExternalLink :stroke-width="1.75" class="w-3.5 h-3.5" />
          <span>사용자 공지 화면</span>
        </button>

        <button
          v-if="activeTab === 'batch'"
          type="button"
          class="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold hover:opacity-90 transition-opacity whitespace-nowrap shrink-0"
          @click="handleTriggerManualBatch"
        >
          <Play :stroke-width="1.75" class="w-3.5 h-3.5" />
          <span>수동 배치 실행</span>
        </button>

        <button
          v-else-if="activeTab === 'notices'"
          type="button"
          class="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-[#D9381E] text-[#FFFFFF] text-xs font-bold hover:opacity-90 transition-opacity whitespace-nowrap shrink-0"
          @click="openCreateNoticeForm"
        >
          <Plus :stroke-width="1.75" class="w-3.5 h-3.5" />
          <span>새 공지 작성</span>
        </button>

        <button
          type="button"
          class="inline-flex items-center gap-1.5 px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#D9381E] hover:border-[#D9381E] transition-colors whitespace-nowrap shrink-0"
          :title="adminEmail ? `${adminEmail} 로그아웃` : '관리자 로그아웃'"
          @click="emit('adminLogout')"
        >
          <LogOut :stroke-width="1.75" class="w-3.5 h-3.5" />
          <span>로그아웃</span>
        </button>
      </div>
    </div>

    <!-- Admin Section Underline Tabs -->
    <div class="border-b border-[#E2DFD6] dark:border-[#2A2926] flex items-center gap-6 overflow-x-auto no-scrollbar">
      <button
        v-for="tab in ADMIN_TABS"
        :key="tab.id"
        type="button"
        :class="[
          'relative pb-3 text-[13.5px] flex items-center gap-2 whitespace-nowrap shrink-0 transition-colors',
          activeTab === tab.id
            ? 'font-bold text-[#171717] dark:text-[#EDEDEA]'
            : 'font-medium text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
        ]"
        @click="activeTab = tab.id"
      >
        <component
          :is="tab.icon"
          :stroke-width="1.75"
          :class="[
            'w-4 h-4 shrink-0',
            activeTab === tab.id
              ? 'text-[#D9381E]'
              : 'text-[#8E8C84] dark:text-[#7A7870]',
          ]"
        />
        <span>{{ tab.label }}</span>
        <span
          v-if="tab.id === 'batch' && failedBatchCount > 0"
          class="font-mono-num text-[11px] font-bold text-[#D9381E]"
        >
          실패 {{ failedBatchCount }}
        </span>
        <span
          v-else-if="tab.id === 'notices'"
          class="font-mono-num text-[11px] text-[#7A7870] dark:text-[#8E8C84]"
        >
          {{ notices.length }}
        </span>
        <span
          v-else-if="tab.id === 'members'"
          class="font-mono-num text-[11px] text-[#7A7870] dark:text-[#8E8C84]"
        >
          {{ members.length }}
        </span>
        <span
          v-if="activeTab === tab.id"
          class="absolute bottom-0 left-0 right-0 h-[2px] bg-[#D9381E]"
          aria-hidden="true"
        />
      </button>
    </div>

    <!-- ================================================= -->
    <!-- TAB 1: 배치처리 현황 (BATCH PROCESSING STATUS)    -->
    <!-- ================================================= -->
    <section v-if="activeTab === 'batch'" class="space-y-5">
      <!-- 4-Column Flat Hairline KPI Strip -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] grid grid-cols-2 lg:grid-cols-4 divide-y lg:divide-y-0 lg:divide-x divide-[#E8E5DC] dark:divide-[#2A2926]"
      >
        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            총 배치 실행 이력
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ batchSummary.totalRuns }}건
          </p>
          <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
            <span v-if="runningBatchCount > 0" class="text-[#B45309] dark:text-[#F59E0B] font-semibold">
              현재 실행 중 {{ runningBatchCount }}건
            </span>
            <span v-else>현재 발행 중인 4컷 {{ toonsCount }}편</span>
          </p>
        </div>

        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            문서 처리 성공률
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#1F6E43] dark:text-[#5AB37D]">
            {{ batchSummary.successRate }}%
          </p>
          <p class="text-[11.5px] font-mono-num text-[#6E6C64] dark:text-[#8E8C84]">
            성공 {{ batchSummary.successItems }} / 실패 {{ batchSummary.failedItems }}
          </p>
        </div>

        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            누적 처리 건수
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ batchSummary.totalItems.toLocaleString() }}건
          </p>
          <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
            보도자료 · 외신 · 4컷 대본 합계
          </p>
        </div>

        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            평균 배치 소요시간
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ batchSummary.avgDuration }}초
          </p>
          <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
            정기 스케줄 07:00 · 18:00 기준
          </p>
        </div>
      </div>

      <!-- Batch Filter & Manual Run Controls -->
      <div class="flex flex-col md:flex-row md:items-center justify-between gap-3">
        <div
          class="flex items-center gap-1 p-1 rounded-md bg-[#EFECE4] dark:bg-[#23221F] border border-[#E2DFD6] dark:border-[#2E2D29] overflow-x-auto no-scrollbar"
        >
          <button
            v-for="opt in [
              { key: 'ALL', label: '전체' },
              { key: 'SUCCESS', label: '성공' },
              { key: 'RUNNING', label: '실행 중' },
              { key: 'FAILED', label: '실패' },
            ]"
            :key="opt.key"
            type="button"
            :class="[
              'px-3 py-1.5 rounded text-xs font-semibold transition-colors whitespace-nowrap shrink-0',
              batchStatusFilter === opt.key
                ? 'bg-[#FFFFFF] dark:bg-[#171614] text-[#171717] dark:text-[#EDEDEA] shadow-xs'
                : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="batchStatusFilter = opt.key"
          >
            {{ opt.label }}
          </button>
        </div>

        <div class="flex items-center gap-2">
          <label for="manual-stage-select" class="text-xs text-[#6E6C64] dark:text-[#8E8C84] whitespace-nowrap">
            수동 작업 단계
          </label>
          <select
            id="manual-stage-select"
            v-model="manualBatchStage"
            class="px-2.5 py-1.5 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-medium text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          >
            <option v-for="stage in MANUAL_STAGES" :key="stage" :value="stage">
              {{ stage }}
            </option>
          </select>
          <button
            type="button"
            class="inline-flex items-center gap-1 px-3 py-1.5 rounded-md border border-[#171717] dark:border-[#EDEDEA] text-xs font-bold text-[#171717] dark:text-[#EDEDEA] hover:bg-[#171717] hover:text-[#F6F5F0] dark:hover:bg-[#EDEDEA] dark:hover:text-[#141413] transition-colors whitespace-nowrap shrink-0"
            @click="handleTriggerManualBatch"
          >
            <Play :stroke-width="1.75" class="w-3 h-3" />
            <span>실행</span>
          </button>
        </div>
      </div>

      <!-- High-Density Batch Jobs Table -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
      >
        <div class="overflow-x-auto">
          <table class="w-full text-left border-collapse">
            <thead>
              <tr
                class="border-b border-[#E8E5DC] dark:border-[#2A2926] bg-[#FAF9F6] dark:bg-[#171614] text-[11.5px] font-semibold text-[#6E6C64] dark:text-[#8E8C84]"
              >
                <th class="py-3 px-4">작업명 / 대상 매체</th>
                <th class="py-3 px-3 whitespace-nowrap">스케줄</th>
                <th class="py-3 px-3 whitespace-nowrap">최근 실행 시각</th>
                <th class="py-3 px-3 text-right whitespace-nowrap">처리 현황</th>
                <th class="py-3 px-3 text-right whitespace-nowrap">소요</th>
                <th class="py-3 px-3 whitespace-nowrap">상태</th>
                <th class="py-3 px-4 text-right whitespace-nowrap">관리</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926] text-[13px]">
              <template v-for="job in filteredBatchJobs" :key="job.id">
                <tr class="hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors">
                  <td class="py-3.5 px-4 min-w-[220px]">
                    <p class="font-bold text-[#171717] dark:text-[#EDEDEA]">
                      {{ job.jobName }}
                    </p>
                    <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] mt-0.5">
                      {{ job.stage }} · {{ job.sourceGroup }}
                    </p>
                  </td>
                  <td class="py-3.5 px-3 text-xs text-[#575650] dark:text-[#A4A29A] whitespace-nowrap">
                    {{ job.schedule }}
                  </td>
                  <td class="py-3.5 px-3 font-mono-num text-xs text-[#575650] dark:text-[#A4A29A] whitespace-nowrap">
                    {{ job.startedAt }}
                  </td>
                  <td class="py-3.5 px-3 text-right font-mono-num text-xs whitespace-nowrap">
                    <span class="font-semibold text-[#171717] dark:text-[#EDEDEA]">
                      {{ job.successItems }}/{{ job.totalItems }}건
                    </span>
                    <span
                      v-if="job.failedItems > 0"
                      class="block text-[11px] font-bold text-[#D9381E]"
                    >
                      실패 {{ job.failedItems }}건
                    </span>
                  </td>
                  <td class="py-3.5 px-3 text-right font-mono-num text-xs text-[#575650] dark:text-[#A4A29A] whitespace-nowrap">
                    {{ job.status === "RUNNING" ? "진행 중" : `${job.durationSec}초` }}
                  </td>
                  <td class="py-3.5 px-3 whitespace-nowrap">
                    <span
                      v-if="job.status === 'SUCCESS'"
                      class="inline-flex items-center gap-1 text-xs font-bold text-[#1F6E43] dark:text-[#5AB37D]"
                    >
                      <CheckCircle2 :stroke-width="1.75" class="w-3.5 h-3.5" />
                      <span>성공</span>
                    </span>
                    <span
                      v-else-if="job.status === 'RUNNING'"
                      class="inline-flex items-center gap-1 text-xs font-bold text-[#B45309] dark:text-[#F59E0B]"
                    >
                      <Loader2 :stroke-width="1.75" class="w-3.5 h-3.5 animate-spin" />
                      <span>실행 중</span>
                    </span>
                    <span
                      v-else
                      class="inline-flex items-center gap-1 text-xs font-bold text-[#D9381E]"
                    >
                      <AlertCircle :stroke-width="1.75" class="w-3.5 h-3.5" />
                      <span>실패</span>
                    </span>
                  </td>
                  <td class="py-3.5 px-4 text-right whitespace-nowrap">
                    <div class="inline-flex items-center gap-2">
                      <button
                        v-if="job.status === 'FAILED'"
                        type="button"
                        class="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[#D9381E] text-[#D9381E] text-xs font-bold hover:bg-[#D9381E] hover:text-white transition-colors whitespace-nowrap"
                        @click="emit('retryBatchJob', job.id)"
                      >
                        <RotateCw :stroke-width="1.75" class="w-3 h-3" />
                        <span>재실행</span>
                      </button>
                      <button
                        type="button"
                        class="inline-flex items-center gap-1 px-2 py-1 rounded text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926] transition-colors whitespace-nowrap"
                        @click="toggleBatchLog(job.id)"
                      >
                        <span>로그</span>
                        <ChevronUp
                          v-if="expandedBatchId === job.id"
                          :stroke-width="1.75"
                          class="w-3.5 h-3.5"
                        />
                        <ChevronDown v-else :stroke-width="1.75" class="w-3.5 h-3.5" />
                      </button>
                    </div>
                  </td>
                </tr>

                <!-- Inline Expandable Execution Log -->
                <tr
                  v-if="expandedBatchId === job.id"
                  class="bg-[#FAF9F6] dark:bg-[#171614]"
                >
                  <td colspan="7" class="px-5 py-3.5">
                    <p class="text-[11px] font-bold text-[#6E6C64] dark:text-[#8E8C84] mb-2">
                      실행 로그 ({{ job.id }})
                    </p>
                    <ul class="space-y-1 font-mono-num text-[11.5px] text-[#2E2D2A] dark:text-[#D7D5CE]">
                      <li v-for="(line, idx) in job.logs" :key="idx" class="leading-relaxed">
                        {{ line }}
                      </li>
                    </ul>
                  </td>
                </tr>
              </template>

              <tr v-if="filteredBatchJobs.length === 0">
                <td colspan="7" class="py-10 text-center text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                  선택한 상태의 배치 실행 이력이 없습니다.
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <!-- ================================================= -->
    <!-- TAB 2: 신문별 통계 (PUBLISHER STATISTICS)          -->
    <!-- ================================================= -->
    <section v-else-if="activeTab === 'stats'" class="space-y-5">
      <!-- Period & Type Controls -->
      <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div
          class="flex items-center gap-1 p-1 rounded-md bg-[#EFECE4] dark:bg-[#23221F] border border-[#E2DFD6] dark:border-[#2E2D29] overflow-x-auto no-scrollbar"
        >
          <button
            v-for="opt in PERIOD_OPTIONS"
            :key="opt.key"
            type="button"
            :class="[
              'px-3 py-1.5 rounded text-xs font-semibold transition-colors whitespace-nowrap shrink-0',
              statsPeriod === opt.key
                ? 'bg-[#FFFFFF] dark:bg-[#171614] text-[#171717] dark:text-[#EDEDEA] shadow-xs'
                : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="statsPeriod = opt.key"
          >
            {{ opt.label }}
          </button>
        </div>

        <div class="flex items-center gap-1.5">
          <button
            v-for="tOpt in PUBLISHER_TYPE_OPTIONS"
            :key="tOpt.key"
            type="button"
            :class="[
              'px-3 py-1.5 rounded-md border text-xs font-semibold transition-colors whitespace-nowrap shrink-0',
              publisherTypeFilter === tOpt.key
                ? 'border-[#171717] dark:border-[#EDEDEA] bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413]'
                : 'border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="publisherTypeFilter = tOpt.key"
          >
            {{ tOpt.label }}
          </button>
        </div>
      </div>

      <!-- 4-Column Flat Hairline KPI Strip -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] grid grid-cols-2 lg:grid-cols-4 divide-y lg:divide-y-0 lg:divide-x divide-[#E8E5DC] dark:divide-[#2A2926]"
      >
        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            집계 대상 매체
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ statsSummary.publisherCount }}곳
          </p>
          <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
            공공누리 · 외신 파트너
          </p>
        </div>

        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            발행 4컷 편수
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ statsSummary.totalArticles.toLocaleString() }}편
          </p>
          <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
            선택 기간 기준
          </p>
        </div>

        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            총 누적 조회수
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ statsSummary.totalViews.toLocaleString() }}
          </p>
          <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
            4컷 릴스 · 지면 합산
          </p>
        </div>

        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            평균 4컷 완독률
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#1F6E43] dark:text-[#5AB37D]">
            {{ statsSummary.avgCompletion }}%
          </p>
          <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
            4컷 끝까지 열독한 비율
          </p>
        </div>
      </div>

      <!-- Reader Demographics Panel (Age Groups + Gender Ratio by Publisher) -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
      >
        <div
          class="px-5 py-3.5 border-b border-[#E8E5DC] dark:border-[#2A2926] flex flex-col md:flex-row md:items-center justify-between gap-3"
        >
          <div>
            <h2 class="font-editorial text-[15px] font-bold text-[#171717] dark:text-[#EDEDEA]">
              신문별 독자 연령대 · 성비 분석
            </h2>
            <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] mt-0.5">
              {{ activeDemographics.scopeLabel }} · {{ activeDemographics.scopeSub }}
            </p>
          </div>

          <div class="flex items-center gap-2 shrink-0">
            <label
              for="stats-publisher-select"
              class="text-xs text-[#6E6C64] dark:text-[#8E8C84] whitespace-nowrap"
            >
              매체 선택
            </label>
            <select
              id="stats-publisher-select"
              v-model="selectedStatsPublisherId"
              class="px-2.5 py-1.5 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
            >
              <option value="ALL">전체 매체 합산</option>
              <option
                v-for="pub in filteredPublishers"
                :key="pub.id"
                :value="pub.id"
              >
                {{ pub.name }}
              </option>
            </select>
          </div>
        </div>

        <div class="grid grid-cols-1 lg:grid-cols-12 divide-y lg:divide-y-0 lg:divide-x divide-[#E8E5DC] dark:divide-[#2A2926]">
          <!-- Gender Ratio Breakdown -->
          <div class="lg:col-span-5 p-5 space-y-4">
            <div class="flex items-baseline justify-between">
              <h3 class="text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
                독자 성비
              </h3>
              <span class="font-mono-num text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                여성 {{ activeDemographics.female }}% · 남성 {{ activeDemographics.male }}%
              </span>
            </div>

            <!-- 2-Segment Proportional Bar -->
            <div class="space-y-2">
              <div class="h-3.5 w-full rounded-xs overflow-hidden flex bg-[#EFECE4] dark:bg-[#262522]">
                <div
                  class="h-full bg-[#D9381E] transition-all duration-300"
                  :style="{ width: `${activeDemographics.female}%` }"
                />
                <div
                  class="h-full bg-[#171717] dark:bg-[#EDEDEA] transition-all duration-300"
                  :style="{ width: `${activeDemographics.male}%` }"
                />
              </div>

              <div class="grid grid-cols-2 gap-3 pt-1">
                <div class="space-y-0.5">
                  <div class="flex items-center gap-1.5 text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                    <span class="w-2.5 h-2.5 rounded-xs bg-[#D9381E]" aria-hidden="true" />
                    <span>여성 독자</span>
                  </div>
                  <p class="font-mono-num text-xl font-bold text-[#171717] dark:text-[#EDEDEA]">
                    {{ activeDemographics.female }}%
                  </p>
                  <p class="font-mono-num text-[11px] text-[#7A7870] dark:text-[#8E8C84]">
                    약 {{ activeDemographics.femaleViews.toLocaleString() }}회 열독
                  </p>
                </div>

                <div class="space-y-0.5 text-right">
                  <div class="flex items-center justify-end gap-1.5 text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                    <span>남성 독자</span>
                    <span class="w-2.5 h-2.5 rounded-xs bg-[#171717] dark:bg-[#EDEDEA]" aria-hidden="true" />
                  </div>
                  <p class="font-mono-num text-xl font-bold text-[#171717] dark:text-[#EDEDEA]">
                    {{ activeDemographics.male }}%
                  </p>
                  <p class="font-mono-num text-[11px] text-[#7A7870] dark:text-[#8E8C84]">
                    약 {{ activeDemographics.maleViews.toLocaleString() }}회 열독
                  </p>
                </div>
              </div>
            </div>
          </div>

          <!-- Age Group Distribution -->
          <div class="lg:col-span-7 p-5 space-y-3.5">
            <div class="flex items-baseline justify-between gap-2">
              <h3 class="text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
                연령대별 열독 비중
              </h3>
              <span class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                핵심 독자층
                <strong class="font-mono-num text-[#D9381E]">
                  {{ activeDemographics.topAge.label }} ({{ activeDemographics.topAge.percent }}%)
                </strong>
              </span>
            </div>

            <div class="space-y-2.5">
              <div
                v-for="age in activeDemographics.ageList"
                :key="age.key"
                class="grid grid-cols-12 items-center gap-2.5 text-xs"
              >
                <span
                  :class="[
                    'col-span-2 font-semibold whitespace-nowrap',
                    age.key === activeDemographics.topAge.key
                      ? 'text-[#D9381E] font-bold'
                      : 'text-[#575650] dark:text-[#A4A29A]',
                  ]"
                >
                  {{ age.label }}
                </span>
                <div class="col-span-8 h-2.5 rounded-xs bg-[#EFECE4] dark:bg-[#262522] overflow-hidden">
                  <div
                    :class="[
                      'h-full rounded-xs transition-all duration-300',
                      age.key === activeDemographics.topAge.key
                        ? 'bg-[#D9381E]'
                        : 'bg-[#171717] dark:bg-[#EDEDEA]',
                    ]"
                    :style="{
                      width: `${Math.max(4, Math.round((age.percent / activeDemographics.maxAgePct) * 100))}%`,
                    }"
                  />
                </div>
                <span
                  :class="[
                    'col-span-2 text-right font-mono-num',
                    age.key === activeDemographics.topAge.key
                      ? 'font-bold text-[#D9381E]'
                      : 'font-semibold text-[#171717] dark:text-[#EDEDEA]',
                  ]"
                >
                  {{ age.percent }}%
                </span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- Comparative Views Breakdown Bar Chart -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] p-5 space-y-4"
      >
        <div class="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-[#E8E5DC] dark:border-[#2A2926]">
          <div>
            <h2 class="font-editorial text-[15px] font-bold text-[#171717] dark:text-[#EDEDEA]">
              매체별 조회수 비중 비교
            </h2>
            <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] mt-0.5">
              매체를 클릭하면 상단 연령대·성비 분석 패널에서 해당 신문의 독자 분포를 확인할 수 있습니다.
            </p>
          </div>
          <div class="flex items-center gap-4 text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
            <span class="inline-flex items-center gap-1.5">
              <span class="w-2.5 h-2.5 rounded-xs bg-[#171717] dark:bg-[#EDEDEA]" aria-hidden="true" />
              <span>국내 공공</span>
            </span>
            <span class="inline-flex items-center gap-1.5">
              <span class="w-2.5 h-2.5 rounded-xs bg-[#D9381E]" aria-hidden="true" />
              <span>해외 외신</span>
            </span>
          </div>
        </div>

        <div class="space-y-3">
          <button
            v-for="pub in barRankedPublishers"
            :key="pub.id"
            type="button"
            class="w-full text-left space-y-1.5 group rounded p-1.5 -mx-1.5 hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors"
            @click="selectStatsPublisher(pub.id)"
          >
            <div class="flex items-center justify-between gap-2 text-xs">
              <div class="flex items-center gap-2 min-w-0">
                <span
                  :class="[
                    'font-bold truncate transition-colors',
                    selectedStatsPublisherId === pub.id
                      ? 'text-[#D9381E]'
                      : 'text-[#171717] dark:text-[#EDEDEA] group-hover:text-[#D9381E]',
                  ]"
                >
                  {{ pub.name }}
                </span>
                <span class="text-[11px] text-[#7A7870] dark:text-[#8E8C84] shrink-0">
                  {{ pub.type }} · 주 독자 {{ pub.topAge.label }} ({{ pub.topAge.percent }}%)
                </span>
              </div>
              <div class="flex items-center gap-3 font-mono-num text-xs shrink-0">
                <span class="text-[#6E6C64] dark:text-[#8E8C84]">
                  {{ pub.periodArticles }}편
                </span>
                <span class="font-bold text-[#171717] dark:text-[#EDEDEA] w-20 text-right">
                  {{ pub.periodViews.toLocaleString() }}
                </span>
              </div>
            </div>
            <div class="h-2 w-full rounded-xs bg-[#EFECE4] dark:bg-[#262522] overflow-hidden">
              <div
                :class="[
                  'h-full rounded-xs transition-all duration-300',
                  pub.type === '해외 외신'
                    ? 'bg-[#D9381E]'
                    : 'bg-[#171717] dark:bg-[#EDEDEA]',
                ]"
                :style="{
                  width: `${Math.max(4, Math.round((pub.periodViews / statsSummary.maxViews) * 100))}%`,
                }"
              />
            </div>
          </button>
        </div>
      </div>

      <!-- Sortable Publisher Detail Table -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
      >
        <div class="overflow-x-auto">
          <table class="w-full text-left border-collapse">
            <thead>
              <tr
                class="border-b border-[#E8E5DC] dark:border-[#2A2926] bg-[#FAF9F6] dark:bg-[#171614] text-[11.5px] font-semibold text-[#6E6C64] dark:text-[#8E8C84]"
              >
                <th class="py-3 px-4">신문 · 발행 기관</th>
                <th class="py-3 px-3 whitespace-nowrap">핵심 연령층</th>
                <th class="py-3 px-3 whitespace-nowrap">성비 (여 / 남)</th>
                <th class="py-3 px-3 text-right whitespace-nowrap">
                  <button
                    type="button"
                    class="inline-flex items-center gap-1 hover:text-[#171717] dark:hover:text-[#EDEDEA]"
                    @click="toggleStatsSort('articles')"
                  >
                    <span>발행 편수</span>
                    <ArrowUpDown :stroke-width="1.75" class="w-3 h-3" />
                  </button>
                </th>
                <th class="py-3 px-3 text-right whitespace-nowrap">
                  <button
                    type="button"
                    class="inline-flex items-center gap-1 hover:text-[#171717] dark:hover:text-[#EDEDEA]"
                    @click="toggleStatsSort('views')"
                  >
                    <span>조회수</span>
                    <ArrowUpDown :stroke-width="1.75" class="w-3 h-3" />
                  </button>
                </th>
                <th class="py-3 px-3 text-right whitespace-nowrap">
                  <button
                    type="button"
                    class="inline-flex items-center gap-1 hover:text-[#171717] dark:hover:text-[#EDEDEA]"
                    @click="toggleStatsSort('completionRate')"
                  >
                    <span>완독률</span>
                    <ArrowUpDown :stroke-width="1.75" class="w-3 h-3" />
                  </button>
                </th>
                <th class="py-3 px-4 text-right whitespace-nowrap">
                  <button
                    type="button"
                    class="inline-flex items-center gap-1 hover:text-[#171717] dark:hover:text-[#EDEDEA]"
                    @click="toggleStatsSort('batchSuccessRate')"
                  >
                    <span>수집 성공률</span>
                    <ArrowUpDown :stroke-width="1.75" class="w-3 h-3" />
                  </button>
                </th>
              </tr>
            </thead>
            <tbody class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926] text-[13px]">
              <tr
                v-for="pub in sortedPublishers"
                :key="pub.id"
                :class="[
                  'cursor-pointer transition-colors',
                  selectedStatsPublisherId === pub.id
                    ? 'bg-[#FAF7F2] dark:bg-[#24221F]'
                    : 'hover:bg-[#FAF9F6] dark:hover:bg-[#22211E]',
                ]"
                @click="selectStatsPublisher(pub.id)"
              >
                <td class="py-3.5 px-4 min-w-[200px]">
                  <p class="font-bold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-1.5">
                    <span>{{ pub.name }}</span>
                    <span
                      v-if="selectedStatsPublisherId === pub.id"
                      class="text-[10.5px] font-bold text-[#D9381E]"
                    >
                      선택됨
                    </span>
                  </p>
                  <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] mt-0.5">
                    {{ pub.type }} · {{ pub.license }}
                  </p>
                </td>
                <td class="py-3.5 px-3 whitespace-nowrap">
                  <p class="text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
                    {{ pub.topAge.label }}
                    <span class="font-mono-num text-[#D9381E]">{{ pub.topAge.percent }}%</span>
                  </p>
                  <p class="font-mono-num text-[11px] text-[#6E6C64] dark:text-[#8E8C84]">
                    20·30대 {{ (pub.demographics.ageGroups["20s"] + pub.demographics.ageGroups["30s"]) }}%
                  </p>
                </td>
                <td class="py-3.5 px-3 min-w-[136px] whitespace-nowrap">
                  <div class="space-y-1">
                    <div class="h-1.5 w-28 rounded-xs overflow-hidden flex bg-[#EFECE4] dark:bg-[#262522]">
                      <div
                        class="h-full bg-[#D9381E]"
                        :style="{ width: `${pub.demographics.gender.female}%` }"
                      />
                      <div
                        class="h-full bg-[#171717] dark:bg-[#EDEDEA]"
                        :style="{ width: `${pub.demographics.gender.male}%` }"
                      />
                    </div>
                    <p class="font-mono-num text-[11px] text-[#575650] dark:text-[#A4A29A]">
                      여 {{ pub.demographics.gender.female }}% · 남 {{ pub.demographics.gender.male }}%
                    </p>
                  </div>
                </td>
                <td class="py-3.5 px-3 text-right font-mono-num text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] whitespace-nowrap">
                  {{ pub.periodArticles }}편
                </td>
                <td class="py-3.5 px-3 text-right font-mono-num text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] whitespace-nowrap">
                  {{ pub.periodViews.toLocaleString() }}
                </td>
                <td class="py-3.5 px-3 text-right font-mono-num text-xs font-semibold text-[#1F6E43] dark:text-[#5AB37D] whitespace-nowrap">
                  {{ pub.completionRate.toFixed(1) }}%
                </td>
                <td
                  :class="[
                    'py-3.5 px-4 text-right font-mono-num text-xs font-semibold whitespace-nowrap',
                    pub.batchSuccessRate < 95
                      ? 'text-[#D9381E]'
                      : 'text-[#575650] dark:text-[#A4A29A]',
                  ]"
                >
                  {{ pub.batchSuccessRate.toFixed(1) }}%
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <!-- ================================================= -->
    <!-- TAB 3: 공지사항 관리 (NOTICES CRUD)                -->
    <!-- ================================================= -->
    <section v-else-if="activeTab === 'notices'" class="space-y-5">
      <!-- Inline Create / Edit Form -->
      <div
        v-if="editorOpen"
        class="rounded-lg border border-[#171717] dark:border-[#6E6C64] bg-[#FFFFFF] dark:bg-[#1C1B19] p-5 space-y-4"
      >
        <div class="flex items-center justify-between pb-3 border-b border-[#E8E5DC] dark:border-[#2A2926]">
          <h2 class="font-editorial text-base font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ editingNoticeId ? "공지사항 수정" : "새 공지사항 작성" }}
          </h2>
          <button
            type="button"
            class="text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
            aria-label="작성창 닫기"
            @click="closeNoticeForm"
          >
            <X :stroke-width="1.75" class="w-4 h-4" />
          </button>
        </div>

        <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <div class="space-y-1">
            <label for="notice-cat" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
              분류
            </label>
            <select
              id="notice-cat"
              v-model="noticeForm.category"
              class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
            >
              <option v-for="cat in editableCategories" :key="cat.key" :value="cat.key">
                {{ cat.label }}
              </option>
            </select>
          </div>

          <div class="space-y-1">
            <label for="notice-status" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
              게시 상태
            </label>
            <select
              id="notice-status"
              v-model="noticeForm.status"
              class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
            >
              <option value="PUBLISHED">게시 중 (사용자 화면 노출)</option>
              <option value="DRAFT">임시저장 (관리자만 열람)</option>
            </select>
          </div>

          <div class="space-y-1">
            <label for="notice-author" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
              작성 부서
            </label>
            <input
              id="notice-author"
              v-model="noticeForm.author"
              type="text"
              placeholder="예: 뉴스툰 운영팀"
              class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
            />
          </div>
        </div>

        <div class="space-y-1">
          <label for="notice-title" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
            제목
          </label>
          <input
            id="notice-title"
            v-model="noticeForm.title"
            type="text"
            placeholder="독자에게 안내할 공지 제목을 입력하세요"
            class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          />
        </div>

        <div class="space-y-1">
          <label for="notice-content" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
            본문 내용
          </label>
          <textarea
            id="notice-content"
            v-model="noticeForm.content"
            rows="5"
            placeholder="공지 본문을 작성하세요. 게시 상태로 저장하면 사용자 공지사항 화면에 즉시 반영됩니다."
            class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] leading-relaxed focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          />
        </div>

        <div class="flex flex-wrap items-center justify-between gap-3 pt-1">
          <label class="inline-flex items-center gap-2 text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] cursor-pointer">
            <input
              v-model="noticeForm.isPinned"
              type="checkbox"
              class="rounded border-[#DDD9CE] dark:border-[#32312C] accent-[#D9381E]"
            />
            <span>상단 고정 공지 및 사용자 화면 상단 배너 노출</span>
          </label>

          <div class="flex items-center gap-2">
            <span v-if="formError" class="text-xs font-semibold text-[#D9381E]">
              {{ formError }}
            </span>
            <button
              type="button"
              class="px-3.5 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
              @click="closeNoticeForm"
            >
              취소
            </button>
            <button
              type="button"
              class="px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold hover:opacity-90"
              @click="submitNoticeForm"
            >
              {{ editingNoticeId ? "수정 저장" : "공지 등록" }}
            </button>
          </div>
        </div>
      </div>

      <!-- Notice Filter & Search -->
      <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div
          class="flex items-center gap-1 p-1 rounded-md bg-[#EFECE4] dark:bg-[#23221F] border border-[#E2DFD6] dark:border-[#2E2D29]"
        >
          <button
            v-for="opt in [
              { key: 'ALL', label: '전체' },
              { key: 'PUBLISHED', label: '게시 중' },
              { key: 'DRAFT', label: '임시저장' },
            ]"
            :key="opt.key"
            type="button"
            :class="[
              'px-3 py-1.5 rounded text-xs font-semibold transition-colors whitespace-nowrap shrink-0',
              noticeStatusFilter === opt.key
                ? 'bg-[#FFFFFF] dark:bg-[#171614] text-[#171717] dark:text-[#EDEDEA] shadow-xs'
                : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="noticeStatusFilter = opt.key"
          >
            {{ opt.label }}
          </button>
        </div>

        <div class="relative flex items-center sm:w-64">
          <Search
            :stroke-width="1.75"
            class="w-3.5 h-3.5 text-[#8E8C84] absolute left-3 pointer-events-none"
          />
          <input
            v-model="noticeSearchQuery"
            type="text"
            placeholder="공지 제목, 작성 부서 검색"
            class="w-full pl-8 pr-7 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          />
          <button
            v-if="noticeSearchQuery"
            type="button"
            class="absolute right-2 text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
            aria-label="검색어 지우기"
            @click="noticeSearchQuery = ''"
          >
            <X :stroke-width="1.75" class="w-3.5 h-3.5" />
          </button>
        </div>
      </div>

      <!-- Notices Management Table -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
      >
        <div class="overflow-x-auto">
          <table class="w-full text-left border-collapse">
            <thead>
              <tr
                class="border-b border-[#E8E5DC] dark:border-[#2A2926] bg-[#FAF9F6] dark:bg-[#171614] text-[11.5px] font-semibold text-[#6E6C64] dark:text-[#8E8C84]"
              >
                <th class="py-3 px-4 whitespace-nowrap">분류</th>
                <th class="py-3 px-3">제목 / 작성 부서</th>
                <th class="py-3 px-3 whitespace-nowrap">게시 상태</th>
                <th class="py-3 px-3 text-right whitespace-nowrap">조회수</th>
                <th class="py-3 px-3 whitespace-nowrap">작성일</th>
                <th class="py-3 px-4 text-right whitespace-nowrap">관리</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926] text-[13px]">
              <tr
                v-for="notice in filteredAdminNotices"
                :key="notice.id"
                class="hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors"
              >
                <td class="py-3.5 px-4 text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] whitespace-nowrap">
                  {{ notice.categoryLabel }}
                </td>
                <td class="py-3.5 px-3 min-w-[260px]">
                  <div class="flex items-center gap-1.5">
                    <span
                      v-if="notice.isPinned"
                      class="inline-flex items-center gap-0.5 text-[11px] font-bold text-[#D9381E] shrink-0"
                    >
                      <Pin :stroke-width="1.75" class="w-3 h-3" />
                      <span>고정</span>
                    </span>
                    <span v-if="notice.isPinned" class="text-[#8E8C84]" aria-hidden="true">·</span>
                    <p class="font-bold text-[#171717] dark:text-[#EDEDEA] truncate">
                      {{ notice.title }}
                    </p>
                  </div>
                  <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] mt-0.5">
                    {{ notice.author }}
                  </p>
                </td>
                <td class="py-3.5 px-3 whitespace-nowrap">
                  <span
                    :class="[
                      'text-xs font-bold',
                      notice.status === 'PUBLISHED'
                        ? 'text-[#1F6E43] dark:text-[#5AB37D]'
                        : 'text-[#7A7870] dark:text-[#8E8C84]',
                    ]"
                  >
                    {{ notice.status === "PUBLISHED" ? "게시 중" : "임시저장" }}
                  </span>
                </td>
                <td class="py-3.5 px-3 text-right font-mono-num text-xs text-[#575650] dark:text-[#A4A29A] whitespace-nowrap">
                  {{ notice.views.toLocaleString() }}
                </td>
                <td class="py-3.5 px-3 font-mono-num text-xs text-[#575650] dark:text-[#A4A29A] whitespace-nowrap">
                  {{ notice.createdAt }}
                </td>
                <td class="py-3.5 px-4 text-right whitespace-nowrap">
                  <div
                    v-if="confirmDeleteNoticeId === notice.id"
                    class="inline-flex items-center gap-1.5"
                  >
                    <span class="text-[11.5px] text-[#D9381E] font-semibold">삭제할까요?</span>
                    <button
                      type="button"
                      class="px-2 py-1 rounded bg-[#D9381E] text-white text-xs font-bold"
                      @click="confirmDeleteNotice(notice.id)"
                    >
                      삭제
                    </button>
                    <button
                      type="button"
                      class="px-2 py-1 rounded border border-[#DDD9CE] dark:border-[#32312C] text-xs text-[#575650] dark:text-[#A4A29A]"
                      @click="confirmDeleteNoticeId = null"
                    >
                      취소
                    </button>
                  </div>

                  <div v-else class="inline-flex items-center gap-1.5">
                    <button
                      type="button"
                      class="px-2 py-1 rounded text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926]"
                      @click="emit('togglePinNotice', notice.id)"
                    >
                      {{ notice.isPinned ? "고정 해제" : "상단 고정" }}
                    </button>
                    <button
                      type="button"
                      class="px-2 py-1 rounded text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926]"
                      @click="emit('togglePublishNotice', notice.id)"
                    >
                      {{ notice.status === "PUBLISHED" ? "숨김" : "게시" }}
                    </button>
                    <button
                      type="button"
                      class="p-1.5 rounded text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926]"
                      aria-label="공지 수정"
                      @click="openEditNoticeForm(notice)"
                    >
                      <Pencil :stroke-width="1.75" class="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      class="p-1.5 rounded text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#D9381E] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926]"
                      aria-label="공지 삭제"
                      @click="confirmDeleteNoticeId = notice.id"
                    >
                      <Trash2 :stroke-width="1.75" class="w-3.5 h-3.5" />
                    </button>
                  </div>
                </td>
              </tr>

              <tr v-if="filteredAdminNotices.length === 0">
                <td colspan="6" class="py-10 text-center text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                  조건에 맞는 공지사항이 없습니다.
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <!-- ================================================= -->
    <!-- TAB 4: 회원 관리 (MEMBERS MANAGEMENT)              -->
    <!-- ================================================= -->
    <section v-else-if="activeTab === 'members'" class="space-y-5">
      <!-- 4-Column Member KPI Strip -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] grid grid-cols-2 lg:grid-cols-4 divide-y lg:divide-y-0 lg:divide-x divide-[#E8E5DC] dark:divide-[#2A2926]"
      >
        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            전체 등록 회원
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ memberSummary.total }}명
          </p>
        </div>
        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            정상 활성 회원
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#1F6E43] dark:text-[#5AB37D]">
            {{ memberSummary.active }}명
          </p>
        </div>
        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            관리자 계정
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ memberSummary.admins }}명
          </p>
        </div>
        <div class="p-4 space-y-1">
          <p class="text-[11.5px] font-medium text-[#6E6C64] dark:text-[#8E8C84]">
            이용 정지 계정
          </p>
          <p class="font-mono-num text-2xl font-bold text-[#D9381E]">
            {{ memberSummary.suspended }}명
          </p>
        </div>
      </div>

      <!-- Member Filters & Search -->
      <div class="flex flex-col md:flex-row md:items-center justify-between gap-3">
        <div class="flex flex-wrap items-center gap-2">
          <select
            v-model="memberRoleFilter"
            aria-label="회원 권한 필터"
            class="px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          >
            <option value="ALL">전체 권한</option>
            <option value="ADMIN">관리자</option>
            <option value="USER">일반 독자</option>
          </select>

          <select
            v-model="memberStatusFilter"
            aria-label="회원 상태 필터"
            class="px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          >
            <option value="ALL">전체 상태</option>
            <option value="ACTIVE">정상</option>
            <option value="DORMANT">휴면</option>
            <option value="SUSPENDED">정지</option>
          </select>
        </div>

        <div class="relative flex items-center md:w-72">
          <Search
            :stroke-width="1.75"
            class="w-3.5 h-3.5 text-[#8E8C84] absolute left-3 pointer-events-none"
          />
          <input
            v-model="memberSearchQuery"
            type="text"
            placeholder="이름, 닉네임, 이메일 검색"
            class="w-full pl-8 pr-7 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          />
          <button
            v-if="memberSearchQuery"
            type="button"
            class="absolute right-2 text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
            aria-label="검색어 지우기"
            @click="memberSearchQuery = ''"
          >
            <X :stroke-width="1.75" class="w-3.5 h-3.5" />
          </button>
        </div>
      </div>

      <!-- Members Table -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
      >
        <div class="overflow-x-auto">
          <table class="w-full text-left border-collapse">
            <thead>
              <tr
                class="border-b border-[#E8E5DC] dark:border-[#2A2926] bg-[#FAF9F6] dark:bg-[#171614] text-[11.5px] font-semibold text-[#6E6C64] dark:text-[#8E8C84]"
              >
                <th class="py-3 px-4">회원 정보</th>
                <th class="py-3 px-3 whitespace-nowrap">권한</th>
                <th class="py-3 px-3 whitespace-nowrap">가입일 · 최근 접속</th>
                <th class="py-3 px-3 text-right whitespace-nowrap">활동 (댓글 · 저장)</th>
                <th class="py-3 px-3 whitespace-nowrap">상태</th>
                <th class="py-3 px-4 text-right whitespace-nowrap">관리</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926] text-[13px]">
              <template v-for="member in filteredMembers" :key="member.id">
                <tr class="hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors">
                  <td class="py-3.5 px-4 min-w-[220px]">
                    <p class="font-bold text-[#171717] dark:text-[#EDEDEA]">
                      {{ member.name }}
                      <span class="font-normal text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                        ({{ member.nickname }})
                      </span>
                    </p>
                    <p class="font-mono-num text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] mt-0.5">
                      {{ member.email }}
                    </p>
                  </td>

                  <td class="py-3.5 px-3 whitespace-nowrap">
                    <select
                      :value="member.role"
                      :aria-label="`${member.name} 권한 변경`"
                      class="px-2 py-1 rounded border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
                      @change="handleRoleChange(member.id, $event)"
                    >
                      <option value="ADMIN">관리자</option>
                      <option value="USER">일반 독자</option>
                    </select>
                  </td>

                  <td class="py-3.5 px-3 whitespace-nowrap">
                    <p class="font-mono-num text-xs text-[#171717] dark:text-[#EDEDEA]">
                      {{ member.joinedAt }}
                    </p>
                    <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
                      최근 {{ member.lastActiveAt }}
                    </p>
                  </td>

                  <td class="py-3.5 px-3 text-right font-mono-num text-xs text-[#575650] dark:text-[#A4A29A] whitespace-nowrap">
                    댓글 {{ member.commentsCount }} · 저장 {{ member.bookmarksCount }}
                  </td>

                  <td class="py-3.5 px-3 whitespace-nowrap">
                    <span
                      :class="[
                        'text-xs font-bold',
                        member.status === 'ACTIVE'
                          ? 'text-[#1F6E43] dark:text-[#5AB37D]'
                          : member.status === 'DORMANT'
                            ? 'text-[#B45309] dark:text-[#F59E0B]'
                            : 'text-[#D9381E]',
                      ]"
                    >
                      {{ memberStatusLabel(member.status) }}
                    </span>
                  </td>

                  <td class="py-3.5 px-4 text-right whitespace-nowrap">
                    <div class="inline-flex items-center gap-1.5">
                      <button
                        type="button"
                        class="px-2 py-1 rounded text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926]"
                        @click="toggleMemberDetail(member.id)"
                      >
                        {{ expandedMemberId === member.id ? "접기" : "상세" }}
                      </button>
                      <button
                        v-if="member.role !== 'ADMIN'"
                        type="button"
                        :class="[
                          'px-2.5 py-1 rounded border text-xs font-bold transition-colors whitespace-nowrap',
                          member.status === 'SUSPENDED'
                            ? 'border-[#1F6E43] dark:border-[#5AB37D] text-[#1F6E43] dark:text-[#5AB37D] hover:bg-[#1F6E43] hover:text-white'
                            : 'border-[#D9381E] text-[#D9381E] hover:bg-[#D9381E] hover:text-white',
                        ]"
                        @click="emit('toggleMemberStatus', member.id)"
                      >
                        {{ member.status === "SUSPENDED" ? "정지 해제" : "이용 정지" }}
                      </button>
                    </div>
                  </td>
                </tr>

                <!-- Inline Member Detail Row -->
                <tr
                  v-if="expandedMemberId === member.id"
                  class="bg-[#FAF9F6] dark:bg-[#171614]"
                >
                  <td colspan="6" class="px-5 py-3.5 text-xs text-[#575650] dark:text-[#A4A29A]">
                    <div class="flex flex-wrap items-center gap-x-6 gap-y-1.5">
                      <span>
                        회원 ID:
                        <strong class="font-mono-num text-[#171717] dark:text-[#EDEDEA]">
                          {{ member.id }}
                        </strong>
                      </span>
                      <span>
                        선호 화풍:
                        <strong class="text-[#171717] dark:text-[#EDEDEA]">
                          {{ member.preferredStyle }}
                        </strong>
                      </span>
                      <span>
                        누적 댓글:
                        <strong class="font-mono-num text-[#171717] dark:text-[#EDEDEA]">
                          {{ member.commentsCount }}건
                        </strong>
                      </span>
                      <span>
                        저장 기사:
                        <strong class="font-mono-num text-[#171717] dark:text-[#EDEDEA]">
                          {{ member.bookmarksCount }}편
                        </strong>
                      </span>
                    </div>
                  </td>
                </tr>
              </template>

              <tr v-if="filteredMembers.length === 0">
                <td colspan="6" class="py-10 text-center text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                  검색 조건에 일치하는 회원이 없습니다.
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>
  </div>
</template>
