<script setup>
import { computed } from "vue";
import {
  Activity,
  BarChart3,
  ExternalLink,
  Layers,
  LogOut,
  Megaphone,
  Shield,
  Users,
} from "lucide-vue-next";
import BatchConsole from "./BatchConsole.vue";
import MemberConsole from "./MemberConsole.vue";
import NoticeConsole from "./NoticeConsole.vue";
import UsageConsole from "./UsageConsole.vue";
import StatisticsConsole from "./StatisticsConsole.vue";

const props = defineProps({
  route: { type: Object, required: true },
  failedBatchCount: { type: Number, default: 0 },
  adminEmail: { type: String, default: "" },
});

const emit = defineEmits([
  "navigate",
  "unauthorized",
  "failedCount",
  "openUserNotices",
  "adminLogout",
]);

// Active Admin Tab
const activeTab = computed(() => props.route.tab);

const ADMIN_TABS = [
  { id: "batch", label: "배치처리 현황", icon: Layers },
  { id: "usage", label: "GMS 사용량", icon: Activity },
  { id: "stats", label: "시청 통계", icon: BarChart3 },
  { id: "notices", label: "공지사항 관리", icon: Megaphone },
  { id: "members", label: "회원 관리", icon: Users },
];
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
          배치 현황, GMS 사용량과 시청 통계를 확인하고 공지사항과 회원을 관리합니다.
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
        @click="emit('navigate', tab.id)"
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
          v-if="activeTab === tab.id"
          class="absolute bottom-0 left-0 right-0 h-[2px] bg-[#D9381E]"
          aria-hidden="true"
        />
      </button>
    </div>

    <!-- ================================================= -->
    <!-- TAB 1: 배치처리 현황 (BATCH PROCESSING STATUS)    -->
    <!-- ================================================= -->
    <BatchConsole
      v-if="activeTab === 'batch'"
      :execution-id="route.id"
      @select="emit('navigate', 'batch', $event)"
      @unauthorized="emit('unauthorized')"
      @failed-count="emit('failedCount', $event)"
    />

    <UsageConsole
      v-else-if="activeTab === 'usage'"
      @unauthorized="emit('unauthorized')"
    />

    <StatisticsConsole
      v-else-if="activeTab === 'stats'"
      @unauthorized="emit('unauthorized')"
      @open-batch="emit('navigate', 'batch')"
    />

    <!-- ================================================= -->
    <!-- TAB 3: 공지사항 관리 (NOTICES CRUD)                -->
    <!-- ================================================= -->
    <NoticeConsole
      v-else-if="activeTab === 'notices'"
      @unauthorized="emit('unauthorized')"
    />

    <!-- ================================================= -->
    <!-- TAB 4: 회원 관리 (MEMBERS MANAGEMENT)              -->
    <!-- ================================================= -->
    <MemberConsole
      v-else-if="activeTab === 'members'"
      @unauthorized="emit('unauthorized')"
    />
  </div>
</template>
