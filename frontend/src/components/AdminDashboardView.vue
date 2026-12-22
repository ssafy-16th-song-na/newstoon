<script setup>
import { computed } from "vue";
import {
  Activity,
  BarChart3,
  ExternalLink,
  Layers,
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
]);

// Active Admin Tab
const activeTab = computed(() => props.route.tab);

const ADMIN_TABS = [
  { id: "batch", label: "배치 현황", compact: "배치", icon: Layers },
  { id: "usage", label: "GMS 사용량", compact: "사용량", icon: Activity },
  { id: "stats", label: "시청 통계", compact: "통계", icon: BarChart3 },
  { id: "notices", label: "공지사항 관리", compact: "공지", icon: Megaphone },
  { id: "members", label: "회원 관리", compact: "회원", icon: Users },
];
</script>

<template>
  <div class="admin page-width">
    <header>
      <div class="account">
        <span class="icon"><Shield :size="24" /></span>
        <div class="min-w-0">
          <h1>관리자 콘솔</h1>
          <p v-if="adminEmail" class="truncate">{{ adminEmail }}</p>
        </div>
      </div>
      <button type="button" class="notice-link" @click="emit('openUserNotices')">
        사용자 공지 화면 <ExternalLink :size="16" />
      </button>
    </header>
    <nav aria-label="관리자 메뉴" class="no-scrollbar">
      <button v-for="tab in ADMIN_TABS" :key="tab.id" type="button"
        :aria-label="tab.id === 'batch' && failedBatchCount ? tab.label + ', 실패 ' + failedBatchCount : tab.label"
        :aria-current="activeTab === tab.id ? 'page' : undefined" @click="emit('navigate', tab.id)">
        <component :is="tab.icon" :size="18" />
        <span class="full">{{ tab.label }}</span><span class="compact">{{ tab.compact }}</span>
        <span v-if="tab.id === 'batch' && failedBatchCount" class="failed">실패 {{ failedBatchCount }}</span>
      </button>
    </nav>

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

    <NoticeConsole
      v-else-if="activeTab === 'notices'"
      @unauthorized="emit('unauthorized')"
    />

    <MemberConsole
      v-else-if="activeTab === 'members'"
      @unauthorized="emit('unauthorized')"
    />
  </div>
</template>

<style scoped>
.admin { padding: 30px 0 88px; --rule: var(--line); --wash: var(--soft); --accent: var(--blue); }
header, .account, nav, nav button, .notice-link { display: flex; align-items: center; }
header { justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.account { gap: 14px; min-width: 0; }
.icon { flex: none; width: 50px; height: 50px; display: grid; place-items: center; color: var(--blue); background: var(--paper); border-radius: 17px; box-shadow: var(--shadow); }
h1 { font-size: clamp(22px, 2.3vw, 28px); line-height: 1.25; font-weight: 780; letter-spacing: -.04em; }
p { font-size: 14px; margin-top: 3px; color: var(--secondary); }
.notice-link { gap: 8px; border-radius: 13px; background: var(--paper); font-size: 14px; font-weight: 650; padding: 11px 15px; color: var(--secondary); }
nav { margin: 23px 0 20px; padding: 6px; gap: 4px; overflow-x: auto; background: var(--paper); border-radius: 19px; box-shadow: var(--shadow); }
nav button { justify-content: center; gap: 8px; flex: 1 0 auto; padding: 13px; border-radius: 14px; font-size: 15px; color: var(--secondary); font-weight: 650; }
nav button:hover, .notice-link:hover { background: var(--soft); }
nav [aria-current=page] { color: var(--blue); background: var(--tint); font-weight: 740; }
.compact { display: none; }
.failed { font-size: 12px; border-radius: 10px; padding: 1px 7px; color: #c13044; background: #ffe9ed; }
.admin > section:not(.console, .members) { background: var(--paper); border-radius: 22px; box-shadow: var(--shadow); padding: clamp(14px, 2.1vw, 28px); }
@media (max-width: 800px) {
  .admin { padding-top: 20px; }
  nav { margin: 16px 0; display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); }
  nav button { position: relative; padding: 9px 0; font-size: 13px; flex-direction: column; gap: 4px; }
  .compact { display: inline; }
  .full { display: none; }
  .failed { position: absolute; top: 5px; right: 12%; width: 7px; height: 7px; padding: 0; background: #f04452; font-size: 0; }
  .notice-link { font-size: 13px; padding: 8px; }
}
</style>
