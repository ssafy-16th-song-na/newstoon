<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from "vue";
import { createInbox } from "./readerNotifications.js";
import { createPoll } from "./readerPoll.js";
import { sessionExpiry } from "./readerSession.js";
import { useReelNavigation } from "./reelNavigation.js";
import { createViewEvents } from "./viewEvents.js";
import { createVariants } from "./variants.js";
import { useAdminRoute } from "./admin/route.js";
import PublishedToon from "./components/PublishedToon.vue";
import { loadReels, loadReel, feedRoute, matchesCategory } from "./readerReels.js";
import { createReactions } from "./reactions.js";
import { createProfileAge } from "./profileAge.js";
import { createComments } from "./comments.js";
import { publicId, useReaderChat } from "./readerChat.js";
import { Bell, LogIn, Megaphone, Search, Shield, User, X } from "lucide-vue-next";
import {
  CATEGORY_TABS as baseCategories,
  CHARACTER_STYLES,
  INITIAL_COMMENTS,
  INITIAL_NOTIFICATIONS,
  INITIAL_TOONS,
} from "./data/mockToons.js";
import { useHomeNotices } from "./notices.js";
import NewsToonLogo from "./components/NewsToonLogo.vue";
import SidebarNav from "./components/SidebarNav.vue";
import MobileBottomNav from "./components/MobileBottomNav.vue";
import ReelsViewer from "./components/ReelsViewer.vue";
import RightContextPanel from "./components/RightContextPanel.vue";
import HomeFeedView from "./components/HomeFeedView.vue";
import BookmarksView from "./components/BookmarksView.vue";
import NotificationsView from "./components/NotificationsView.vue";
import ProfileSettingsView from "./components/ProfileSettingsView.vue";
import NoticesView from "./components/NoticesView.vue";
import AdminDashboardView from "./components/AdminDashboardView.vue";
import UnifiedAuthModal from "./components/UnifiedAuthModal.vue";

const STORAGE_KEYS = {
  theme: "newstoon_editorial_theme_v2",
  votes: "newstoon_votes_v1",
  settings: "newstoon_settings_v1",
};

function readStorage(key, fallback) {
  try {
    const raw = window.localStorage.getItem(key);
    if (!raw) return fallback;
    return JSON.parse(raw);
  } catch {
    return fallback;
  }
}

const DEFAULT_SETTINGS = {
  nickname: "독자",
  preferredStyle: "EDITORIAL",
  autoPlaySeconds: 3.5,
  defaultViewMode: "reels",
};

// Default to crisp Editorial Light Paper Mode
const isDark = ref(readStorage(STORAGE_KEYS.theme, "light") === "dark");

watch(
  isDark,
  (dark) => {
    const root = document.documentElement;
    if (dark) {
      root.classList.add("dark");
    } else {
      root.classList.remove("dark");
    }
    window.localStorage.setItem(STORAGE_KEYS.theme, JSON.stringify(dark ? "dark" : "light"));
  },
  { immediate: true }
);

// Core Navigation & Filters
const CATEGORY_TABS = [baseCategories[0], { key: "DOMESTIC", label: "국내" },
  ...baseCategories.slice(1, -1), { key: "SOCIETY", label: "사회" }, baseCategories.at(-1)];
const initialFeed = feedRoute(location.pathname);
const activeSection = ref(initialFeed.section);
const selectedCategory = ref(initialFeed.category);

function restoreFeed() {
  if (!/^\/(?:home|reels|$)/.test(location.pathname)) return;
  const route = feedRoute(location.pathname);
  activeSection.value = route.section;
  selectedCategory.value = route.category;
  searchQuery.value = "";
}
watch([activeSection, selectedCategory], ([section, category]) => {
  if (publishedId || !["home", "reels"].includes(section) || location.pathname.startsWith("/admin")) return;
  const path = "/" + section + (category === "ALL" ? "" : "/" + category);
  if (location.pathname !== path && !(path === "/reels" && location.pathname === "/")) {
    history.pushState(null, "", path);
  }
});
const searchQuery = ref("");
const mobileSearchOpen = ref(false);
const mobileSearchInputRef = ref(null);

watch(mobileSearchOpen, async (open) => {
  if (open) {
    await nextTick();
    mobileSearchInputRef.value?.focus();
  }
});

// Persisted Reader State
const settings = ref(readStorage(STORAGE_KEYS.settings, DEFAULT_SETTINGS));
const pollVotes = ref(readStorage(STORAGE_KEYS.votes, {}));
const sampleNotifications = ref([...INITIAL_NOTIFICATIONS]);
const selectedNoticeIdForUser = ref(null);

// Unified Auth Modal State (Role toggle: "reader" | "admin")
const authModalOpen = ref(false);
const authModalInitialRole = ref("reader");

function openAuthModal(role = "reader") {
  authModalInitialRole.value = role === "admin" ? "admin" : "reader";
  authModalOpen.value = true;
}

const publishedId = /^\/toons\/([1-9]\d{0,18})\/?$/.exec(location.pathname)?.[1];
const { route, adminEmail, isAdminAuthenticated, enterAdmin, navigateAdmin, requireAdmin, closeAuth,
  failedBatchesCount, handleAdminAuthenticated, handleAdminLogout } =
  useAdminRoute(activeSection, authModalOpen, openAuthModal, showToast);

// In-memory Reader User Session State (server-verified Bearer token; never stored in localStorage/sessionStorage)
const userToken = ref(null);
const currentUser = ref(null);

watch(
  settings,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.settings, JSON.stringify(val));
  },
  { deep: true }
);
watch(
  pollVotes,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.votes, JSON.stringify(val));
  },
  { deep: true }
);

// Active Toon & Playback State
const activeToonId = ref(INITIAL_TOONS[0].id);
const { cover, resetSlides, previousCut, togglePlay, activeCutIndex, viewMode, isPlaying, changeViewMode, selectCut, navigate, ending, showEnding, nextCut } =
  useReelNavigation(settings.value.defaultViewMode);

// Right Panel & Mobile Sheet
const rightTab = ref("chat");
const mobileSheetOpen = ref(false);

const readerToons = ref(import.meta.env.NEWSTOON_DEMO === true ? INITIAL_TOONS : []);
const feedStatus = ref("idle");
const demo = import.meta.env.NEWSTOON_DEMO === true;
const expiry = sessionExpiry(expireReader);
function expireReader() {
  if (!userToken.value) return;
  userToken.value = null;
  currentUser.value = null;
  if (activeSection.value !== "admin") {
    showToast("로그인이 만료되었습니다. 다시 로그인해 주세요.");
    openAuthModal("reader");
  }
}
const inbox = createInbox({ expired: expireReader, notify: showToast });
const notifications = computed(() => demo ? sampleNotifications.value : inbox.state.items);
let inboxTimer;
function refreshInbox() {
  if (!demo && userToken.value && document.visibilityState === "visible") inbox.refresh();
}
const viewEvents = createViewEvents();
const profileAge = createProfileAge({
  expired: expireReader,
  updated: ageGroup => { currentUser.value.ageGroup = ageGroup; },
});
const reactions = createReactions({
  login: requestReaderLogin, notify: showToast, expired: expireReader,
});
const comments = createComments({
  login: () => openAuthModal("reader"), expired: expireReader,
});
const { state: reaction } = reactions;
const bookmarkedToons = computed(() => reaction.status === "error" ? [] : reaction.saved);
let openVersion = 0;

function requestReaderLogin() {
  if (demo) return showToast("좋아요와 저장은 일반 실행에서 이용할 수 있습니다.");
  showToast("로그인하면 좋아요와 저장을 이용할 수 있습니다.");
  openAuthModal("reader");
}

watch(userToken, token => {
  expiry.cancel();
  if (!demo) inbox.reset(token);
  openVersion++;
  viewEvents.setReader(token);
  profileAge.reset();
  reactions.reset(demo ? null : token);
  comments.reset(demo ? null : token);
  reactions.bookmarks();
}, { flush: "sync" });

watch(activeToonId, id => {
  if (userToken.value && activeSection.value === "reels") reactions.sync(id);
});

watch([userToken, activeSection], ([token, section]) => {
  if (!demo && token && section === "profile") profileAge.open(token, currentUser.value?.userId);
});

watch([userToken, readerToons, activeSection], () => {
  if (userToken.value && ["home", "reels", "chat", "profile"].includes(activeSection.value)) {
    for (const toon of readerToons.value) reactions.sync(toon.id);
  }
});

function withReactions(toon) {
  const data = reaction.byId[toon.id];
  return {
    ...toon, likesCount: data?.likesCount ?? toon.likesCount,
    commentsCount: !demo && publicId(toon.id)
      ? comments.state.threads[toon.id]?.total ?? "—"
      : INITIAL_COMMENTS[toon.id]?.length ?? 0,
    liked: data?.liked ?? false, bookmarked: data?.bookmarked ?? false,
    busy: Boolean(reaction.pending[toon.id]), unavailable: Boolean(reaction.unavailable[toon.id]),
  };
}

async function refreshFeed() {
  if (feedStatus.value === "loading") return;
  feedStatus.value = "loading";
  try {
    const reels = demo ? INITIAL_TOONS : await loadReels();
    if (feedStatus.value !== "loading") return;
    if (!reels.length) {
      feedStatus.value = "empty";
      return;
    }
    readerToons.value = reels;
    if (demo) sampleNotifications.value = sampleNotifications.value.filter(n => !n.toonId || reels.some(t => t.id === n.toonId));
    activeToonId.value = reels[0].id;
    activeCutIndex.value = 0;
    feedStatus.value = demo ? "sample" : "ready";
  } catch {
    if (feedStatus.value === "loading") feedStatus.value = "error";
  }
}

// Quiet Toast Feedback
const toastMessage = ref(null);
let toastTimer = null;

function showToast(msg) {
  toastMessage.value = msg;
  if (toastTimer !== null) {
    window.clearTimeout(toastTimer);
  }
  toastTimer = window.setTimeout(() => {
    toastMessage.value = null;
  }, 2200);
}

// Filtered Toons
const filteredToons = computed(() => {
  const q = searchQuery.value.trim().toLowerCase();
  return readerToons.value.filter((t) => {
    if (!matchesCategory(t, selectedCategory.value)) {
      return false;
    }
    if (!q) return true;
    return (
      t.title.toLowerCase().includes(q) ||
      t.subtitle.toLowerCase().includes(q) ||
      t.sourceName.toLowerCase().includes(q) ||
      t.hashtags.some((h) => h.toLowerCase().includes(q)) ||
      t.cuts.some(
        (c) =>
          c.speakerName.toLowerCase().includes(q) ||
          c.primaryDialogue.toLowerCase().includes(q)
      )
    );
  }).map(withReactions);
});

const activeToonIndex = computed(() => {
  const idx = filteredToons.value.findIndex((t) => t.id === activeToonId.value);
  return idx >= 0 ? idx : 0;
});

const activeToon = computed(
  () => filteredToons.value[activeToonIndex.value] || withReactions(readerToons.value[0] ?? INITIAL_TOONS[0])
);
const currentArticleId = computed(() => filteredToons.value[activeToonIndex.value]?.id);
// Search and category changes can replace the visible article without a stepper click.
watch(currentArticleId, resetSlides);
const poll = createPoll({ login: () => openAuthModal("reader"), expired: expireReader, notify: showToast });
watch([currentArticleId, userToken, activeSection, feedStatus], ([id, token, section, status]) => {
  const reading = !demo && status === "ready" && ["reels", "chat"].includes(section);
  poll.open(reading ? id : null, token, currentUser.value?.userId, activeToon.value.category);
}, { immediate: true });
const shownPoll = computed(() => demo ? activeToon.value.poll : poll.state.poll);
const selectedVote = computed(() => demo ? pollVotes.value[activeToon.value.id] || null : poll.state.choice);
watch(activeCutIndex, () => {
  if (activeCutIndex.value !== 3) ending.value = false;
});
const chat = useReaderChat(() => currentArticleId.value);
function loadCurrentComments() {
  if (!demo && ["reels", "chat"].includes(activeSection.value)) {
    comments.load(currentArticleId.value);
  }
}
watch([currentArticleId, userToken, activeSection], loadCurrentComments);
watch(rightTab, tab => {
  if (tab === "comments") loadCurrentComments();
});

const variants = createVariants({
  login: () => openAuthModal("reader"), expired: expireReader,
});
watch([currentArticleId, userToken, activeSection, rightTab, feedStatus], ([id, token, section, tab, status]) => {
  const reading = !demo && status === "ready" && ["reels", "chat"].includes(section);
  variants.context(reading ? id : null, token);
  if (reading && tab === "detail") isPlaying.value = false;
  if (reading && tab === "custom") {
    isPlaying.value = false;
    variants.open();
  }
}, { immediate: true });

const activeVariant = computed(() => variants.state.active);
const activeCuts = computed(() => activeVariant.value?.cuts ?? activeToon.value.cuts);
const isRemixing = computed(() => Boolean(variants.state.pending));
const readerBlocked = computed(() => authModalOpen.value || mobileSheetOpen.value || mobileSearchOpen.value);
const trackedReel = computed(() => !demo && feedStatus.value === "ready" && !readerBlocked.value &&
  !isRemixing.value && publicId(currentArticleId.value) ? viewEvents : null);
const activeStylePreset = computed(() => ({
  ...(CHARACTER_STYLES.find(s => s.key === activeVariant.value?.styleKey) ?? CHARACTER_STYLES[0]),
  imageFilter: "none",
}));

// Stepper Handlers
function goToToonByIndex(nextIdx) {
  if (filteredToons.value.length === 0) return;
  const wrapped =
    (nextIdx + filteredToons.value.length) % filteredToons.value.length;
  activeToonId.value = filteredToons.value[wrapped].id;
  activeCutIndex.value = 0;
}

function handlePrevToon() {
  goToToonByIndex(activeToonIndex.value - 1);
}

function handleNextToon() {
  goToToonByIndex(activeToonIndex.value + 1);
}

// Desktop keyboard navigation
function onKeyDown(e) {
  if (publishedId || !["reels", "chat"].includes(activeSection.value) ||
      authModalOpen.value || mobileSheetOpen.value || !currentArticleId.value) return;
  navigate(e, handlePrevToon, handleNextToon);
}

onMounted(() => {
  if (!publishedId && activeSection.value !== "admin") refreshFeed();
  inboxTimer = window.setInterval(refreshInbox, 60000);
  document.addEventListener("visibilitychange", refreshInbox);
  window.addEventListener("popstate", restoreFeed);
  window.addEventListener("online", viewEvents.retryPending);
  window.addEventListener("keydown", onKeyDown);
});

onUnmounted(() => {
  window.clearInterval(inboxTimer);
  document.removeEventListener("visibilitychange", refreshInbox);
  inbox.reset(null);
  expiry.cancel();
  openVersion++;
  reactions.reset(null);
  comments.reset(null);
  variants.dispose();
  window.removeEventListener("popstate", restoreFeed);
  window.removeEventListener("online", viewEvents.retryPending);
  viewEvents.dispose();
  window.removeEventListener("keydown", onKeyDown);
  if (toastTimer !== null) {
    window.clearTimeout(toastTimer);
  }
});

// Mobile vertical swipe for Reels
let touchStartY = null;

function handleTouchStart(e) {
  if (activeSection.value !== "reels") return;
  touchStartY = e.touches[0].clientY;
}

function handleTouchEnd(e) {
  if (activeSection.value !== "reels" || touchStartY === null) return;
  const deltaY = touchStartY - e.changedTouches[0].clientY;
  touchStartY = null;
  if (Math.abs(deltaY) > 65) {
    if (deltaY > 0) handleNextToon();
    else handlePrevToon();
  }
}

// Actions
function handleToggleLike(toonId) {
  reactions.sync(toonId, "like");
}

function handleToggleBookmark(toonId) {
  reactions.sync(toonId, "bookmark");
}

function handleVote(choice) {
  if (!demo) {
    isPlaying.value = false;
    return poll.sync(choice);
  }
  pollVotes.value = { ...pollVotes.value, [activeToon.value.id]: choice };
  const label =
    choice === "A"
      ? activeToon.value.poll.optionALabel
      : activeToon.value.poll.optionBLabel;
  showToast(`'${label}'에 의견이 반영되었습니다.`);
}

function handleShare() {
  const toon = activeToon.value;
  const url = feedStatus.value === "ready" ? location.origin + "/toons/" + toon.id : location.href;
  const shareText = `[뉴스툰] ${toon.title} - ${url}`;
  if (navigator.clipboard?.writeText) {
    navigator.clipboard.writeText(shareText).catch(() => {});
  }
  showToast("기사 주소를 복사했습니다.");
}

function handleUserAuthenticated({ token, user, isNewAccount, expiresIn }) {
  userToken.value = token;
  currentUser.value = user;
  if (!demo) {
    expiry.start(expiresIn);
    if (activeSection.value === "reels") isPlaying.value = false;
  }
  closeAuth();
  if (demo && user?.nickname) {
    settings.value = { ...settings.value, nickname: user.nickname };
  }
  if (demo) activeSection.value = "profile";
  if (demo || !["comments", "custom"].includes(rightTab.value)) mobileSheetOpen.value = false;
  showToast(
    isNewAccount
      ? `${user.nickname}님, 회원가입을 환영합니다.`
      : `${user.nickname}님으로 로그인했습니다.`
  );
}

async function handleUserLogout() {
  const token = userToken.value;
  userToken.value = null;
  currentUser.value = null;
  if (demo && token) {
    fetch("/api/user/auth/logout", {
      method: "POST",
      headers: { Authorization: `Bearer ${token}` },
    }).catch(() => {});
  }
  showToast("로그아웃되었습니다.");
}

function handleUserProfileUpdated(updatedUser) {
  currentUser.value = updatedUser;
  refreshInbox();
  if (demo && updatedUser?.nickname) {
    settings.value = { ...settings.value, nickname: updatedUser.nickname };
  }
  showToast("개인정보가 수정되었습니다.");
}

function handlePasswordChange() {
  userToken.value = null;
  currentUser.value = null;
  openAuthModal("reader");
  showToast("비밀번호가 변경됐습니다. 새 비밀번호로 로그인해 주세요.");
}

function handleUserAccountDeleted() {
  userToken.value = null;
  currentUser.value = null;
  activeSection.value = "reels";
  showToast("회원 탈퇴가 완료되었습니다.");
}

function handleSelectSection(section) {
  if (section === "admin") {
    enterAdmin();
    mobileSheetOpen.value = false;
    return;
  }
  if (section === "chat") {
    activeSection.value = "chat";
    rightTab.value = "chat";
    return;
  }
  activeSection.value = section;
  mobileSheetOpen.value = false;
}

async function handleOpenToonInReels(toonId, openChat = false) {
  const version = ++openVersion;
  if (activeSection.value === "bookmarks" || !readerToons.value.some(toon => toon.id === toonId)) {
    try {
      const reel = await loadReel(toonId);
      if (version !== openVersion) return;
      const current = feedStatus.value === "ready" ? readerToons.value : [];
      readerToons.value = current.some(toon => toon.id === toonId)
        ? current.map(toon => toon.id === toonId ? reel : toon)
        : [...current, reel];
      feedStatus.value = "ready";
    } catch {
      if (version !== openVersion) return;
      showToast("기사를 열 수 없습니다. 저장함을 다시 확인해 주세요.");
      reactions.bookmarks();
      return;
    }
  }
  selectedCategory.value = "ALL";
  searchQuery.value = "";
  activeToonId.value = toonId;
  resetSlides();
  activeSection.value = "reels";
  if (openChat) {
    rightTab.value = "chat";
    if (window.innerWidth < 1024) {
      mobileSheetOpen.value = true;
    }
  }
}

function handleOpenPanelTab(tab) {
  rightTab.value = tab;
  if (window.innerWidth < 1024) {
    mobileSheetOpen.value = true;
  }
}

function handleUpdateSettings(partial) {
  settings.value = { ...settings.value, ...partial };
  if (partial.defaultViewMode) {
    changeViewMode(partial.defaultViewMode);
  }
}

async function handleMarkAllRead() {
  if (demo) {
    sampleNotifications.value = sampleNotifications.value.map(n => ({ ...n, read: true }));
  } else if (!await inbox.mark()) return;
  showToast("모든 알림을 읽음으로 표시했습니다.");
}

async function handleClickNotification(n) {
  if (demo) {
    sampleNotifications.value = sampleNotifications.value.map(item =>
      item.id === n.id ? { ...item, read: true } : item);
  } else if (!await inbox.mark(n) || activeSection.value !== "notifications") return;
  if (n.toonId) handleOpenToonInReels(n.toonId, false);
  else if (n.noticeId) handleOpenUserNotices(n.noticeId);
}

function handleSelectCategory(catKey) {
  selectedCategory.value = catKey;
  activeCutIndex.value = 0;
}

function handleQuickKeyword(kw) {
  selectedCategory.value = "ALL";
  searchQuery.value = kw;
}

function handleResetFilters() {
  selectedCategory.value = "ALL";
  searchQuery.value = "";
}

function handleOpenUserNotices(noticeId = null) {
  selectedNoticeIdForUser.value = noticeId;
  activeSection.value = "notices";
  mobileSheetOpen.value = false;
}

const {
  preview: noticePreview, count: publishedNoticesCount, dismissed: dismissedBanner,
  change: noticeChange, refresh: refreshNotices,
} = useHomeNotices();

watch(activeSection, section => {
  if (section === "reels") resetSlides();
  openVersion++;
  if (section === "notifications") refreshInbox();
  if (section === "bookmarks" || section === "profile") reactions.bookmarks();
  if (section !== "admin" && feedStatus.value === "idle" && !publishedId) refreshFeed();
  if (section !== "notices") selectedNoticeIdForUser.value = null;
  if (section === "home" || section === "reels") refreshNotices();
});

const unreadNotifications = computed(
  () => notifications.value.filter((n) => !n.read).length
);
const likedToons = computed(() =>
  readerToons.value.filter((t) => reaction.byId[t.id]?.liked)
);
const myComments = computed(() => {
  const list = [];
  for (const toon of readerToons.value) {
    for (const c of comments.state.threads[toon.id]?.items ?? []) {
      if (c.isMine) {
        list.push({
          id: c.id,
          toonId: toon.id,
          toonTitle: toon.title,
          content: c.content,
          createdAt: c.createdAt,
        });
      }
    }
  }
  return list;
});
const showRightPanelOnDesktop = computed(
  () => activeSection.value === "reels" || activeSection.value === "chat"
);
</script>

<template>
  <PublishedToon v-if="publishedId" :id="publishedId" :events="demo ? null : viewEvents" />
  <div v-else @click.capture="$event.target.closest('a[target=_blank], [data-caption]') && (isPlaying = false)" class="min-h-screen flex bg-[#F6F5F0] dark:bg-[#141413] text-[#171717] dark:text-[#EDEDEA]">
    <!-- LEFT DESKTOP SIDEBAR -->
    <SidebarNav
      :active-section="activeSection"
      :bookmarks-count="bookmarkedToons.length"
      :unread-notifications="unreadNotifications"
      :notices-count="publishedNoticesCount"
      :failed-batches-count="failedBatchesCount"
      :is-admin-authenticated="isAdminAuthenticated"
      :admin-email="adminEmail"
      :current-user="currentUser"
      :is-dark="isDark"
      @select-section="handleSelectSection"
      @toggle-theme="isDark = !isDark"
      @open-settings="activeSection = 'profile'"
      @open-auth-modal="openAuthModal"
      @user-logout="handleUserLogout"
      @admin-logout="handleAdminLogout"
    />

    <!-- CENTER WORKSPACE -->
    <div class="flex-1 min-w-0 flex flex-col h-screen overflow-hidden">
      <!-- TOP HEADER BAR -->
      <header
        class="h-12 lg:h-14 px-4 lg:px-6 border-b border-[#E2DFD6] dark:border-[#2A2926] bg-[#FFFFFF] dark:bg-[#1A1917] flex items-center justify-between gap-4 shrink-0 z-30"
      >
        <div class="lg:hidden flex items-center">
          <button
            type="button"
            class="focus-visible:outline-none"
            @click="activeSection = 'reels'"
          >
            <NewsToonLogo compact />
          </button>
        </div>

        <!-- Desktop Search Input -->
        <div class="hidden lg:flex items-center flex-1 max-w-sm relative">
          <Search
            :stroke-width="1.75"
            class="w-4 h-4 text-[#8E8C84] absolute left-3 pointer-events-none"
          />
          <input
            v-model="searchQuery"
            type="text"
            placeholder="기사 제목, 키워드, 출처 검색"
            class="w-full pl-9 pr-8 py-1.5 rounded-md bg-[#F6F5F0] dark:bg-[#23221F] border border-[#E2DFD6] dark:border-[#302F2B] text-[13px] text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none transition-colors"
          />
          <button
            v-if="searchQuery"
            type="button"
            class="absolute right-2.5 text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA] p-0.5"
            aria-label="검색어 지우기"
            @click="searchQuery = ''"
          >
            <X :stroke-width="1.75" class="w-3.5 h-3.5" />
          </button>
        </div>

        <!-- Right Header Controls -->
        <div class="flex items-center gap-2 sm:gap-3 shrink-0">
          <span class="hidden xl:inline text-[12px] text-[#6E6C64] dark:text-[#8E8C84]">
            불러온 기사
            <strong class="font-mono-num text-[#171717] dark:text-[#EDEDEA]">
              {{ readerToons.length }}
            </strong>
            편
          </span>
          <button
            v-if="currentUser"
            type="button"
            :class="[
              'inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md border text-xs font-bold transition-colors whitespace-nowrap shrink-0',
              activeSection === 'profile'
                ? 'border-[#171717] dark:border-[#EDEDEA] bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413]'
                : 'border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717]',
            ]"
            @click="activeSection = 'profile'"
          >
            <User :stroke-width="1.75" class="w-3.5 h-3.5" />
            <span class="max-w-[84px] truncate">{{ currentUser.nickname }}</span>
          </button>
          <button
            v-else-if="!isAdminAuthenticated"
            type="button"
            class="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold hover:opacity-90 transition-opacity whitespace-nowrap shrink-0"
            @click="openAuthModal('reader')"
          >
            <LogIn :stroke-width="1.75" class="w-3.5 h-3.5" />
            <span>로그인</span>
          </button>
          <button
            type="button"
            class="lg:hidden w-9 h-9 rounded-md flex items-center justify-center text-[#464540] dark:text-[#B5B3AB] hover:bg-[#F2F0E9] dark:hover:bg-[#262522]"
            aria-label="검색 열기"
            @click="mobileSearchOpen = !mobileSearchOpen"
          >
            <Search :stroke-width="1.75" class="w-[18px] h-[18px]" />
          </button>
          <button
            v-if="isAdminAuthenticated"
            type="button"
            :class="[
              'lg:hidden w-9 h-9 rounded-md flex items-center justify-center transition-colors',
              activeSection === 'admin'
                ? 'bg-[#EFECE4] dark:bg-[#262522] text-[#D9381E]'
                : 'text-[#464540] dark:text-[#B5B3AB] hover:bg-[#F2F0E9] dark:hover:bg-[#262522]',
            ]"
            aria-label="관리자 콘솔 열기"
            @click="handleSelectSection('admin')"
          >
            <Shield :stroke-width="1.75" class="w-[18px] h-[18px]" />
          </button>
          <button
            type="button"
            class="relative w-9 h-9 rounded-md flex items-center justify-center text-[#464540] dark:text-[#B5B3AB] hover:bg-[#F2F0E9] dark:hover:bg-[#262522] transition-colors"
            aria-label="알림 보기"
            @click="activeSection = 'notifications'"
          >
            <Bell :stroke-width="1.75" class="w-[18px] h-[18px]" />
            <span
              v-if="unreadNotifications > 0"
              class="absolute top-1.5 right-1.5 w-1.5 h-1.5 rounded-full bg-[#D9381E]"
            />
          </button>
        </div>
      </header>

      <!-- Mobile Expandable Search -->
      <div
        v-if="mobileSearchOpen"
        class="lg:hidden px-4 py-2 border-b border-[#E2DFD6] dark:border-[#2A2926] bg-[#FFFFFF] dark:bg-[#1A1917] shrink-0"
      >
        <div class="relative flex items-center">
          <Search :stroke-width="1.75" class="w-4 h-4 text-[#8E8C84] absolute left-3" />
          <input
            ref="mobileSearchInputRef"
            v-model="searchQuery"
            type="text"
            placeholder="기사 제목, 키워드, 출처 검색"
            class="w-full pl-9 pr-8 py-2 rounded-md bg-[#F6F5F0] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none"
          />
          <button
            type="button"
            class="absolute right-2.5 text-[#8E8C84]"
            aria-label="검색 닫기"
            @click="
              searchQuery = '';
              mobileSearchOpen = false;
            "
          >
            <X :stroke-width="1.75" class="w-4 h-4" />
          </button>
        </div>
      </div>

      <!-- EDITORIAL SECTION FILTER STRIP -->
      <div
        v-if="activeSection === 'reels' || activeSection === 'home'"
        class="px-4 lg:px-6 border-b border-[#E2DFD6] dark:border-[#2A2926] bg-[#FAF9F6] dark:bg-[#171614] flex items-center justify-between gap-4 shrink-0"
      >
        <div class="flex items-center gap-5 overflow-x-auto no-scrollbar">
          <button
            v-for="cat in CATEGORY_TABS"
            :key="cat.key"
            type="button"
            :class="[
              'relative py-2.5 text-[13px] whitespace-nowrap shrink-0 transition-colors',
              selectedCategory === cat.key
                ? 'font-bold text-[#171717] dark:text-[#EDEDEA]'
                : 'font-medium text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="handleSelectCategory(cat.key)"
          >
            {{ cat.label }}
            <span
              v-if="selectedCategory === cat.key"
              class="absolute bottom-0 left-0 right-0 h-[2px] bg-[#D9381E]"
              aria-hidden="true"
            />
          </button>
        </div>

        <div
          class="hidden xl:flex items-center gap-2 text-[12px] text-[#6E6C64] dark:text-[#8E8C84] truncate min-w-0"
        >
          <span class="font-bold text-[#D9381E] shrink-0">주요 이슈</span>
          <template v-for="(item, index) in readerToons.slice(0, 2)" :key="item.id">
            <span v-if="index" aria-hidden="true">/</span>
            <button type="button" class="hover:underline truncate" @click="handleOpenToonInReels(item.id)">
              {{ item.title }}
            </button>
          </template>
        </div>
      </div>

      <!-- PINNED NOTICE BANNER (USER-FACING) -->
      <div
        v-if="
          (activeSection === 'reels' || activeSection === 'home') &&
          noticePreview.banner
        "
        class="px-4 lg:px-6 py-2 border-b border-[#E2DFD6] dark:border-[#2A2926] bg-[#FFFFFF] dark:bg-[#1C1B19] flex items-center justify-between gap-3 shrink-0"
      >
        <button
          type="button"
          class="flex items-center gap-2 min-w-0 text-left group"
          @click="handleOpenUserNotices(noticePreview.banner.id)"
        >
          <Megaphone :stroke-width="1.75" class="w-3.5 h-3.5 text-[#D9381E] shrink-0" />
          <span class="text-[11.5px] font-bold text-[#D9381E] shrink-0">공지</span>
          <span
            class="text-[12.5px] text-[#2E2D2A] dark:text-[#D7D5CE] group-hover:text-[#D9381E] transition-colors truncate"
          >
            {{ noticePreview.banner.title }}
          </span>
        </button>
        <div class="flex items-center gap-2 shrink-0">
          <button
            v-if="activeSection !== 'home' || !noticePreview.items.length"
            type="button"
            class="text-[11.5px] font-semibold text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA] whitespace-nowrap"
            @click="handleOpenUserNotices(null)"
          >
            전체 공지
          </button>
          <button
            type="button"
            class="text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA] p-0.5"
            aria-label="공지 배너 닫기"
            @click="dismissedBanner = noticePreview.key"
          >
            <X :stroke-width="1.75" class="w-3.5 h-3.5" />
          </button>
        </div>
      </div>

      <!-- MAIN STAGE -->
      <main
        class="flex-1 min-h-0 overflow-y-auto scrollbar-thin"
        @touchstart="handleTouchStart"
        @touchend="handleTouchEnd"
      >
        <section v-if="['home', 'reels', 'chat'].includes(activeSection) && !['ready', 'sample'].includes(feedStatus)"
                 class="mx-auto max-w-lg p-10 text-center space-y-4" role="status">
          <p v-if="feedStatus === 'error'">기사를 불러오지 못했습니다. 연결을 확인해 주세요.</p>
          <p v-else-if="feedStatus === 'empty'">아직 발행된 뉴스툰이 없습니다.</p>
          <p v-else>기사를 불러오고 있습니다.</p>
          <button v-if="['empty', 'error'].includes(feedStatus)" class="underline font-bold" @click="refreshFeed">
            {{ feedStatus === 'error' ? '다시 시도' : '새로고침' }}
          </button>
        </section>
        <!-- 4-CUT REELS VIEW -->
        <div
          v-else-if="activeSection === 'reels'"
          class="h-full pb-14 lg:pb-0 flex items-center justify-center"
        >
          <div
            v-if="filteredToons.length === 0"
            class="max-w-md mx-auto text-center p-8 space-y-4"
          >
            <div class="space-y-1">
              <p class="font-editorial text-base font-bold text-[#171717] dark:text-[#EDEDEA]">
                검색어와 일치하는 4컷 기사가 없습니다
              </p>
              <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                검색어를 바꾸거나 전체 목록으로 돌아가 보세요.
              </p>
            </div>
            <div v-if="feedStatus !== 'ready'" class="flex flex-wrap justify-center gap-1.5">
              <button
                v-for="kw in ['청년주택', '기후협약', 'AI반도체', 'K패스']"
                :key="kw"
                type="button"
                class="px-2.5 py-1 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-semibold"
                @click="handleQuickKeyword(kw)"
              >
                #{{ kw }}
              </button>
            </div>
            <button
              type="button"
              class="px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold"
              @click="handleResetFilters"
            >
              전체 뉴스툰 보기
            </button>
          </div>

          <ReelsViewer
            v-else
            :key="userToken ? 'member' : 'guest'"
            :events="trackedReel"
            :blocked="readerBlocked"
            :cover="cover"
            @previous-cut="previousCut"
            :ending="ending"
            @show-ending="showEnding"
            @next-cut="nextCut"
            :toon="activeToon"
            :cuts="activeCuts"
            :toon-index="activeToonIndex"
            :total-toons="filteredToons.length"
            :active-cut-index="activeCutIndex"
            :view-mode="viewMode"
            :is-playing="isPlaying"
            :is-remixing="isRemixing"
            :auto-play-seconds="settings.autoPlaySeconds"
            :is-liked="activeToon.liked"
            :is-bookmarked="activeToon.bookmarked"
            :comments-count="activeToon.commentsCount"
            :user-vote="selectedVote"
            :poll="shownPoll"
            :vote-busy="poll.state.busy"
            :vote-failed="poll.state.failed"
            :style-preset="activeStylePreset"
            :custom-style-label="activeVariant?.styleLabel"
            @select-cut="selectCut"
            @prev-toon="handlePrevToon"
            @next-toon="handleNextToon"
            @change-view-mode="changeViewMode"
            @toggle-play="togglePlay"
            @toggle-like="handleToggleLike(activeToon.id)"
            @toggle-bookmark="handleToggleBookmark(activeToon.id)"
            @vote="handleVote"
            @open-panel-tab="handleOpenPanelTab"
            @share="handleShare"
          />
        </div>

        <!-- MOBILE DEDICATED Q&A VIEW -->
        <template v-else-if="activeSection === 'chat'">
          <div class="hidden lg:flex h-full items-center justify-center">
            <ReelsViewer
              :key="userToken ? 'member' : 'guest'"
              :events="trackedReel"
              :blocked="readerBlocked"
              :cover="cover"
              @previous-cut="previousCut"
              :ending="ending"
              @show-ending="showEnding"
              @next-cut="nextCut"
              :toon="activeToon"
              :cuts="activeCuts"
              :toon-index="activeToonIndex"
              :total-toons="filteredToons.length"
              :active-cut-index="activeCutIndex"
              :view-mode="viewMode"
              :is-playing="isPlaying"
              :is-remixing="isRemixing"
              :auto-play-seconds="settings.autoPlaySeconds"
              :is-liked="activeToon.liked"
              :is-bookmarked="activeToon.bookmarked"
              :comments-count="activeToon.commentsCount"
              :user-vote="selectedVote"
              :poll="shownPoll"
              :vote-busy="poll.state.busy"
              :vote-failed="poll.state.failed"
              :style-preset="activeStylePreset"
              :custom-style-label="activeVariant?.styleLabel"
              @select-cut="selectCut"
              @prev-toon="handlePrevToon"
              @next-toon="handleNextToon"
              @change-view-mode="changeViewMode"
              @toggle-play="togglePlay"
              @toggle-like="handleToggleLike(activeToon.id)"
              @toggle-bookmark="handleToggleBookmark(activeToon.id)"
              @vote="handleVote"
              @open-panel-tab="handleOpenPanelTab"
              @share="handleShare"
            />
          </div>
          <div class="lg:hidden h-full pb-14">
            <RightContextPanel
              :toon="activeToon"
              :active-cuts="activeCuts"
              :active-cut-index="cover || ending ? -1 : activeCutIndex"
              :active-tab="rightTab"
              :chat="chat" :feed-status="feedStatus" @refresh-feed="refreshFeed"
              :comments="comments"
              :variants="variants" :preferred-style="settings.preferredStyle"
              @select-cut="selectCut"
              @change-tab="(tab) => (rightTab = tab)"
            />
          </div>
        </template>

        <!-- BROADSHEET HOME VIEW -->
        <HomeFeedView
          v-else-if="activeSection === 'home'"
          :notices="noticePreview.items"
          :show-example-keywords="feedStatus !== 'ready'"
          @open-notice="handleOpenUserNotices"
          :toons="filteredToons"
          @toggle-like="handleToggleLike"
          @open-toon-in-reels="handleOpenToonInReels"
          @toggle-bookmark="handleToggleBookmark"
          @reset-filters="handleResetFilters"
          @quick-search="handleQuickKeyword"
        />

        <!-- BOOKMARKS VIEW -->
        <BookmarksView
          v-else-if="activeSection === 'bookmarks'"
          :bookmarked-toons="bookmarkedToons"
          :status="reaction.status"
          :pending="reaction.pending"
          :demo="demo"
          @login="requestReaderLogin"
          @retry="reactions.bookmarks"
          @open-toon-in-reels="(id) => handleOpenToonInReels(id, false)"
          @remove-bookmark="(id) => reactions.sync(id, 'remove')"
          @explore-reels="activeSection = 'reels'"
        />

        <!-- NOTIFICATIONS VIEW -->
        <NotificationsView
          v-else-if="activeSection === 'notifications'"
          :notifications="notifications"
          :status="demo ? 'ready' : inbox.state.status"
          :enabled="demo || inbox.state.enabled"
          @login="openAuthModal('reader')"
          @retry="inbox.refresh"
          @mark-all-read="handleMarkAllRead"
          @click-notification="handleClickNotification"
        />

        <!-- MY PAGE / SETTINGS VIEW -->
        <ProfileSettingsView
          v-else-if="activeSection === 'profile'"
          :user="currentUser"
          :key="currentUser?.userId ?? 'guest'"
          :user-token="userToken"
          :articles="readerToons"
          @expired="expireReader"
          @password-changed="handlePasswordChange"
          :profile-age="profileAge"
          :settings="settings"
          :liked-toons="likedToons"
          :bookmarked-toons="bookmarkedToons"
          :bookmark-status="reaction.status"
          @retry-bookmarks="reactions.bookmarks"
          :my-comments="myComments"
          :is-dark="isDark"
          @update-settings="handleUpdateSettings"
          @toggle-theme="isDark = !isDark"
          @open-user-login="openAuthModal('reader')"
          @user-logout="handleUserLogout"
          @user-profile-updated="handleUserProfileUpdated"
          @user-account-deleted="handleUserAccountDeleted"
          @open-toon-in-reels="(id) => handleOpenToonInReels(id, false)"
          @show-toast="showToast"
        />

        <!-- USER-FACING NOTICES VIEW -->
        <NoticesView
          v-else-if="activeSection === 'notices'"
          :initial-notice-id="selectedNoticeIdForUser"
          :change="noticeChange"
          @refresh-home="refreshNotices"
          @clear-initial-notice="selectedNoticeIdForUser = null"
        />

        <!-- ADMIN CONSOLE VIEW (AUTHENTICATED ADMIN ONLY) -->
        <AdminDashboardView
          v-else-if="activeSection === 'admin' && isAdminAuthenticated"
          :route="route"
          :admin-email="adminEmail || ''"
          :failed-batch-count="failedBatchesCount"
          @navigate="navigateAdmin"
          @unauthorized="requireAdmin"
          @failed-count="failedBatchesCount = $event"
          @open-user-notices="handleOpenUserNotices(null)"
          @admin-logout="handleAdminLogout"
        />
        <p v-else-if="activeSection === 'admin'" class="p-8 text-sm" role="status">
          {{ authModalOpen ? '관리자 로그인이 필요합니다.' : '관리자 권한을 확인하고 있습니다.' }}
        </p>
      </main>
    </div>

    <!-- DESKTOP RIGHT CONTEXT PANEL -->
    <aside
      v-if="showRightPanelOnDesktop && filteredToons.length"
      class="hidden lg:block w-[388px] xl:w-[412px] shrink-0 h-screen sticky top-0"
    >
      <RightContextPanel
        :toon="activeToon"
        :active-cuts="activeCuts"
        :active-cut-index="cover || ending ? -1 : activeCutIndex"
        :active-tab="rightTab"
        :chat="chat" :feed-status="feedStatus" @refresh-feed="refreshFeed"
        :comments="comments"
        :variants="variants" :preferred-style="settings.preferredStyle"
        @select-cut="selectCut"
        @change-tab="(tab) => (rightTab = tab)"
      />
    </aside>

    <!-- MOBILE BOTTOM SHEET -->
    <div
      v-if="mobileSheetOpen"
      class="lg:hidden fixed inset-0 z-50 flex flex-col justify-end"
    >
      <button
        type="button"
        class="absolute inset-0 bg-black/50"
        aria-label="배경 닫기"
        @click="mobileSheetOpen = false"
      />
      <div class="relative z-10 h-[82vh] max-h-[680px] w-full">
        <RightContextPanel
          :toon="activeToon"
          :active-cuts="activeCuts"
          :active-cut-index="cover || ending ? -1 : activeCutIndex"
          :active-tab="rightTab"
          :chat="chat" :feed-status="feedStatus" @refresh-feed="refreshFeed"
          :comments="comments"
          :variants="variants" :preferred-style="settings.preferredStyle"
          is-mobile-sheet
          @select-cut="
            (idx) => {
              selectCut(idx);
              mobileSheetOpen = false;
            }
          "
          @change-tab="(tab) => (rightTab = tab)"
          @close-mobile-sheet="mobileSheetOpen = false"
        />
      </div>
    </div>

    <!-- MOBILE BOTTOM TAB BAR -->
    <MobileBottomNav
      :active-section="activeSection"
      :bookmarks-count="bookmarkedToons.length"
      @select-section="handleSelectSection"
    />

    <!-- UNIFIED AUTH MODAL (독자 / 관리자 TOGGLE) -->
    <UnifiedAuthModal
      v-if="authModalOpen"
      :open="authModalOpen"
      :initial-role="authModalInitialRole"
      @close="closeAuth"
      @user-authenticated="handleUserAuthenticated"
      @admin-authenticated="handleAdminAuthenticated"
    />

    <!-- QUIET EDITORIAL TOAST -->
    <div
      v-if="toastMessage"
      role="status"
      aria-live="polite"
      class="fixed bottom-16 lg:bottom-6 left-1/2 -translate-x-1/2 z-50 px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-[12.5px] font-semibold shadow-lg whitespace-nowrap"
    >
      {{ toastMessage }}
    </div>
  </div>
</template>
