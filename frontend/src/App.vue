<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from "vue";
import { createInbox } from "./readerNotifications.js";
import { createPoll } from "./readerPoll.js";
import { sessionExpiry } from "./readerSession.js";
import { adjacentArticle, useReelNavigation } from "./reelNavigation.js";
import { createViewEvents } from "./viewEvents.js";
import { createVariants } from "./variants.js";
import { useAdminRoute } from "./admin/route.js";
import PublishedToon from "./components/PublishedToon.vue";
import { loadReels, loadReel, feedRoute, matchesCategory } from "./readerReels.js";
import { createReactions } from "./reactions.js";
import { createProfileAge } from "./profileAge.js";
import { createComments } from "./comments.js";
import { publicId, useReaderChat } from "./readerChat.js";
import {
  CATEGORY_TABS as baseCategories,
  CHARACTER_STYLES,
  INITIAL_COMMENTS,
  INITIAL_NOTIFICATIONS,
  INITIAL_TOONS,
} from "./data/mockToons.js";
import { useHomeNotices } from "./notices.js";
import ReaderHeader from "./components/ReaderHeader.vue";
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
  if (location.pathname !== path && !(path === "/home" && location.pathname === "/")) {
    history.pushState(null, "", path);
  }
});
const searchQuery = ref("");
const mobileSearchOpen = ref(false);
const order = ref("feed");
const main = ref(null);
let homeScroll = 0;
const mobile = window.matchMedia("(max-width: 1023px)");
const smallScreen = ref(mobile.matches);
function syncScreen() { smallScreen.value = mobile.matches; }

// Persisted Reader State
const settings = ref({ ...DEFAULT_SETTINGS, ...readStorage(STORAGE_KEYS.settings, {}) });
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
const rightTab = ref("");
const questionCut = ref(-1);
const continueAfterEnd = ref(false);
watch(ending, () => { if (!ending.value) continueAfterEnd.value = false; });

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
  if (userToken.value && ["home", "reels", "profile"].includes(activeSection.value)) {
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
  const matches = readerToons.value.filter((t) => {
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
  });
  if (order.value !== "feed") {
    const direction = order.value === "latest" ? -1 : 1;
    matches.sort((a, b) => direction * (a.publishedAt ?? "").localeCompare(b.publishedAt ?? ""));
  }
  return matches.map(withReactions);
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
watch(currentArticleId, () => {
  resetSlides();
  if (!currentArticleId.value) rightTab.value = "";
  questionCut.value = -1;
});
const poll = createPoll({ login: () => openAuthModal("reader"), expired: expireReader, notify: showToast });
watch([currentArticleId, userToken, activeSection, feedStatus], ([id, token, section, status]) => {
  const reading = !demo && status === "ready" && section === "reels";
  poll.open(reading ? id : null, token, currentUser.value?.userId, activeToon.value.category);
}, { immediate: true });
const shownPoll = computed(() => demo ? activeToon.value.poll : poll.state.poll);
const selectedVote = computed(() => demo ? pollVotes.value[activeToon.value.id] || null : poll.state.choice);
watch(activeCutIndex, () => {
  if (activeCutIndex.value !== 3) ending.value = false;
});
const chat = useReaderChat(() => currentArticleId.value);
watch([currentArticleId, userToken, activeSection, rightTab], ([id, , section, tab]) => {
  if (!demo && id && section === "reels" && tab === "comments") comments.load(id);
});

const variants = createVariants({
  login: () => openAuthModal("reader"), expired: expireReader,
});
const readingId = computed(() => !demo && feedStatus.value === "ready" && activeSection.value === "reels"
  ? currentArticleId.value : null);
watch([readingId, userToken], ([id, token]) => variants.context(id, token), { immediate: true });
watch([readingId, rightTab], ([id, tab]) => {
  if (id && tab === "custom") variants.open();
});
// Only restore existing artwork. A new generation always requires a deliberate selection.
watch(readingId, async (id, _, onCleanup) => {
  const key = settings.value.preferredStyle;
  if (!id || !key || key === "EDITORIAL" || key === "CUSTOM") return;
  let cancelled = false;
  onCleanup(() => { cancelled = true; });
  await variants.open();
  const state = variants.state;
  if (!cancelled && state.id === id && !state.active && !state.characterIds.length &&
      !state.pending && state.availability[key] === "ready") {
    await variants.apply(key);
  }
});

const activeVariant = computed(() => variants.state.active);
const activeCuts = computed(() => activeVariant.value?.cuts ?? activeToon.value.cuts);
const isRemixing = computed(() => Boolean(variants.state.pending || variants.state.loading));
const readerBlocked = computed(() => authModalOpen.value || Boolean(rightTab.value) || mobileSearchOpen.value);
const trackedReel = computed(() => !demo && feedStatus.value === "ready" && !readerBlocked.value &&
  !isRemixing.value && publicId(currentArticleId.value) ? viewEvents : null);
const activeStylePreset = computed(() => ({
  ...(CHARACTER_STYLES.find(s => s.key === activeVariant.value?.styleKey) ?? CHARACTER_STYLES[0]),
  imageFilter: "none",
}));

// Stepper Handlers
function stepArticle(delta) {
  const index = adjacentArticle(activeToonIndex.value, delta, filteredToons.value.length);
  if (index !== null) chooseArticle(filteredToons.value[index].id);
}

function chooseArticle(id) {
  rightTab.value = "";
  if (currentArticleId.value !== id) activeToonId.value = id;
}

function handlePrevToon() { stepArticle(-1); }
function handleNextToon() { stepArticle(1); }

function advanceAutomatically() {
  if (readerBlocked.value || document.hidden || isRemixing.value || viewMode.value !== "reels") return;
  if (ending.value) {
    if (continueAfterEnd.value) handleNextToon();
  } else if (isPlaying.value) {
    nextCut();
    continueAfterEnd.value = ending.value && filteredToons.value.length > 1;
  }
}

function onKeyDown(e) {
  if (publishedId || activeSection.value !== "reels" || authModalOpen.value || !currentArticleId.value) return;
  if (e.key === "Escape" && rightTab.value) {
    e.preventDefault();
    rightTab.value = "";
    return;
  }
  if (readerBlocked.value || isRemixing.value) return;
  if (!e.defaultPrevented && !e.isComposing && !e.ctrlKey && !e.altKey && !e.metaKey && !e.shiftKey &&
      e.key === " " && continueAfterEnd.value && !e.target.closest?.("button, a, input, textarea, select")) {
    e.preventDefault();
    continueAfterEnd.value = false;
    return;
  }
  navigate(e, handlePrevToon, handleNextToon, true);
}

onMounted(() => {
  mobile.addEventListener("change", syncScreen);
  if (!publishedId && activeSection.value !== "admin") refreshFeed();
  inboxTimer = window.setInterval(refreshInbox, 60000);
  document.addEventListener("visibilitychange", refreshInbox);
  window.addEventListener("popstate", restoreFeed);
  window.addEventListener("online", viewEvents.retryPending);
  window.addEventListener("keydown", onKeyDown);
});

onUnmounted(() => {
  mobile.removeEventListener("change", syncScreen);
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

const shareUrl = computed(() => feedStatus.value === "ready"
  ? location.origin + "/toons/" + currentArticleId.value : location.href);
async function handleShare() {
  try {
    await navigator.clipboard.writeText(shareUrl.value);
    showToast("기사 주소를 복사했습니다.");
  } catch {
    showToast("주소를 선택해 직접 복사해 주세요.");
  }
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
  if (demo) rightTab.value = "";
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
  rightTab.value = "";
  mobileSearchOpen.value = false;
  if (section === "admin") return enterAdmin();
  if (section === "reels" && activeSection.value !== "reels") {
    activeToonId.value = filteredToons.value[0]?.id ?? activeToonId.value;
    changeViewMode("reels");
  }
  activeSection.value = section;
}

async function handleOpenToonInReels(toonId, openChat = false, cutIndex = null) {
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
  if (activeSection.value !== "home") handleResetFilters();
  activeToonId.value = toonId;
  changeViewMode(settings.value.defaultViewMode);
  resetSlides();
  activeSection.value = "reels";
  // Wait for article and route watchers to initialize the new reel before seeking.
  if (cutIndex !== null) {
    await nextTick();
    selectCut(cutIndex);
    isPlaying.value = false;
  }
  if (openChat) handleOpenPanelTab("chat", -1);
}

function handleOpenPanelTab(tab, index = cover.value || ending.value ? -1 : activeCutIndex.value) {
  if (tab === "chat") questionCut.value = index;
  rightTab.value = tab;
}

function openTranscriptCut(index) {
  isPlaying.value = false;
  selectCut(index);
  rightTab.value = "";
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
  main.value?.scrollTo(0, 0);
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
  rightTab.value = "";
}

const {
  preview: noticePreview, count: publishedNoticesCount, dismissed: dismissedBanner,
  change: noticeChange, refresh: refreshNotices,
} = useHomeNotices();

watch(activeSection, (section, previous) => {
  if (previous === "home") homeScroll = main.value?.scrollTop ?? 0;
  if (section === "home") nextTick(() => main.value?.scrollTo(0, homeScroll));
  mobileSearchOpen.value = false;
  if (section === "reels") resetSlides();
  else rightTab.value = "";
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
</script>

<template>
  <PublishedToon v-if="publishedId" :id="publishedId" :events="demo ? null : viewEvents" />
  <div v-else class="reader-app" @click.capture="$event.target.closest('a[target=_blank], [data-caption]') && (isPlaying = false)">
    <ReaderHeader :class="{ 'hidden lg:block': activeSection === 'reels' && filteredToons.length && ['ready', 'sample'].includes(feedStatus) }"
      v-model:query="searchQuery" v-model:expanded="mobileSearchOpen"
      :active-section="activeSection" :bookmarks-count="bookmarkedToons.length"
      :unread-notifications="unreadNotifications" :notices-count="publishedNoticesCount"
      :failed-batches-count="failedBatchesCount" :is-admin-authenticated="isAdminAuthenticated"
      :current-user="currentUser"
      @select-section="handleSelectSection" @open-auth-modal="openAuthModal"
      @user-logout="handleUserLogout" @admin-logout="handleAdminLogout"
    />
    <div class="reading-area flex flex-1 min-h-0" :class="{ 'is-reader': activeSection === 'reels' }">
      <!-- MAIN STAGE -->
      <main ref="main" :key="activeSection" :inert="smallScreen && Boolean(rightTab)"
        class="flex-1 min-w-0 min-h-0 overflow-y-auto scrollbar-thin"
      >
        <section v-if="['home', 'reels'].includes(activeSection) && !['ready', 'sample'].includes(feedStatus)"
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
          class="h-full flex items-center justify-center"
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
            :active-tab="rightTab"
            :question-cut="questionCut"
            :continue-after-end="continueAfterEnd"
            :bubbles="settings.bubbles !== false"
            @back="handleSelectSection('home')"
            @change-settings="handleUpdateSettings"
            @advance="advanceAutomatically"
            @cancel-next="continueAfterEnd = false"
            @previous-cut="cover ? handlePrevToon() : previousCut()"
            :ending="ending"
            @show-ending="showEnding"
            @next-cut="ending ? handleNextToon() : nextCut()"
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
            @ask-cut="(i) => handleOpenPanelTab('chat', i)"
          />
        </div>

        <!-- BROADSHEET HOME VIEW -->
        <HomeFeedView
          v-else-if="activeSection === 'home'"
          :notices="noticePreview.items"
          v-model:order="order"
          :categories="CATEGORY_TABS" :category="selectedCategory" :query="searchQuery.trim()"
          :banner="noticePreview.banner || undefined"
          @dismiss-banner="dismissedBanner = noticePreview.key"
          @select-category="handleSelectCategory"
          @open-notice="handleOpenUserNotices"
          :toons="filteredToons"
          @toggle-like="handleToggleLike"
          @open-toon-in-reels="handleOpenToonInReels"
          @toggle-bookmark="handleToggleBookmark"
          @reset-filters="handleResetFilters"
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

      <RightContextPanel
        v-if="activeSection === 'reels' && rightTab && filteredToons.length"
        :toon="activeToon" :toons="filteredToons" :active-cuts="activeCuts"
        :active-cut-index="cover || ending ? -1 : activeCutIndex"
        :active-tab="rightTab" :modal="smallScreen" v-model:question-cut="questionCut"
        :chat="chat" :feed-status="feedStatus" :comments="comments"
        :variants="variants" :preferred-style="settings.preferredStyle"
        :share-url="shareUrl"
        @share="handleShare" @select-article="chooseArticle" @select-cut="openTranscriptCut"
        @change-tab="handleOpenPanelTab" @close="rightTab = ''"
      />
    </div>

    <!-- MOBILE BOTTOM TAB BAR -->
    <MobileBottomNav v-if="activeSection !== 'reels' || !filteredToons.length"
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
