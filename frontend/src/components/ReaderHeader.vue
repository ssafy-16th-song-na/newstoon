<script setup>
import { computed, nextTick, ref } from "vue";
import { Bell, LogOut, Search, Settings, Shield, X } from "lucide-vue-next";
import NewsToonLogo from "./NewsToonLogo.vue";

const props = defineProps({
  activeSection: { type: String, required: true },
  bookmarksCount: Number,
  unreadNotifications: Number,
  noticesCount: Number,
  failedBatchesCount: Number,
  isAdminAuthenticated: Boolean,
  currentUser: Object,
});
const emit = defineEmits(["selectSection", "openAuthModal", "adminLogout", "userLogout"]);
const query = defineModel("query", { type: String, required: true });
const expanded = defineModel("expanded", { type: Boolean, required: true });
const search = ref(null);
const links = computed(() => [
  { id: "home", label: "홈" },
  { id: "reels", label: "4컷 릴스" },
  { id: "bookmarks", label: "저장함", count: props.bookmarksCount },
  { id: "notices", label: "공지사항", count: props.noticesCount },
]);

async function toggleSearch() {
  expanded.value = !expanded.value;
  if (expanded.value) {
    await nextTick();
    search.value?.focus();
  }
}

function submit() {
  expanded.value = false;
  search.value?.blur();
  emit("selectSection", "home");
}
</script>

<template>
  <header class="reader-header">
    <div class="page-width top-line">
      <button aria-label="뉴스툰 홈" @click="emit('selectSection', 'home')"><NewsToonLogo /></button>
      <nav aria-label="주요 메뉴">
        <button v-for="link in links" :key="link.id" :aria-current="activeSection === link.id ? 'page' : undefined"
          @click="emit('selectSection', link.id)">
          {{ link.label }}<small v-if="link.count">{{ link.count }}</small>
        </button>
      </nav>
      <div class="tools">
        <template v-if="['home', 'reels'].includes(activeSection)">
          <form role="search" :class="{ expanded }" @submit.prevent="submit">
            <Search :size="19" />
            <input ref="search" v-model="query" aria-label="뉴스 검색" placeholder="궁금한 뉴스를 검색해 보세요"
              @keydown.esc="expanded = false; query = ''" />
            <button v-if="query" type="button" aria-label="검색어 지우기" @click="query = ''; search?.focus()"><X :size="17" /></button>
          </form>
          <button class="round-action search-toggle" aria-label="검색창 열기 또는 닫기" :aria-expanded="expanded" @click="toggleSearch">
            <X v-if="expanded" /><Search v-else />
          </button>
        </template>
        <button class="round-action" title="알림" :aria-label="'알림, 안 읽은 알림 ' + unreadNotifications + '개'"
          @click="emit('selectSection', 'notifications')"><Bell /><i v-if="unreadNotifications" /></button>
        <button class="round-action" title="개인 설정" aria-label="개인 설정" @click="emit('selectSection', 'profile')"><Settings /></button>
        <template v-if="isAdminAuthenticated">
          <button class="round-action" title="관리자 콘솔" aria-label="관리자 콘솔" @click="emit('selectSection', 'admin')">
            <Shield /><i v-if="failedBatchesCount" />
          </button>
          <button class="round-action" aria-label="관리자 로그아웃" title="관리자 로그아웃" @click="emit('adminLogout')"><LogOut /></button>
        </template>
        <template v-else-if="currentUser">
          <button class="account" @click="emit('selectSection', 'profile')">{{ currentUser.nickname }}</button>
          <button class="round-action logout" aria-label="로그아웃" title="로그아웃" @click="emit('userLogout')"><LogOut /></button>
        </template>
        <button v-else class="account" @click="emit('openAuthModal', 'reader')">로그인</button>
      </div>
    </div>
  </header>
</template>

<style scoped>
.reader-header { z-index: 30; flex: none; background: var(--paper); border-bottom: 1px solid var(--line); }
.top-line, .tools, nav, form { display: flex; align-items: center; }
.top-line { min-height: 74px; gap: clamp(24px, 4vw, 62px); }
nav { gap: clamp(20px, 2.5vw, 38px); white-space: nowrap; color: var(--secondary); font-weight: 650; }
nav [aria-current], nav button:hover { color: var(--blue); }
small { margin-left: 4px; font-size: 12px; color: var(--blue); }
.tools { margin-left: auto; gap: 5px; min-width: 0; }
.tools i { position: absolute; top: 7px; right: 7px; background: #fa5252; width: 8px; height: 8px; border-radius: 50%; border: 1px solid var(--paper); }
form { width: clamp(205px, 22vw, 310px); height: 42px; border-radius: 14px; padding: 0 14px; background: var(--soft); gap: 9px; margin-right: 10px; color: var(--muted); }
form:focus-within { box-shadow: 0 0 0 2px var(--blue); }
input { width: 0; flex: 1; outline: none; color: var(--ink); font-size: 14px; }
input::placeholder { color: var(--muted); }
.account { margin-left: 8px; border-radius: 12px; background: var(--tint); padding: 10px 17px; color: var(--blue); font-size: 14px; font-weight: 700; max-width: 108px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.search-toggle { display: none; }
@media (max-width: 1023px) {
  .top-line { min-height: 60px; gap: 6px; }
  nav, form, .logout { display: none; }
  .tools { gap: 0; }
  .search-toggle { display: grid; }
  .account { padding: 8px 10px; font-size: 13px; margin-left: 3px; max-width: 75px; }
  .tools .round-action { width: clamp(32px, 10vw, 42px); }
  form.expanded { display: flex; position: absolute; top: 60px; left: 0; right: 0; width: 100%; border-radius: 0; height: 54px; padding: 0 20px; z-index: 2; background: var(--paper); box-shadow: 0 10px 20px #13284912; }
  form.expanded input { font-size: 16px; }
}
</style>
