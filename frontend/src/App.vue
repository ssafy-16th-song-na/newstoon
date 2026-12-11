<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from "vue";
import { Bell, LogIn, Megaphone, Search, Shield, User, X } from "lucide-vue-next";
import {
  CATEGORY_TABS,
  CHARACTER_STYLES,
  INITIAL_COMMENTS,
  INITIAL_NOTIFICATIONS,
  INITIAL_TOONS,
} from "./data/mockToons.js";
import {
  INITIAL_BATCH_JOBS,
  INITIAL_MEMBERS,
  INITIAL_NOTICES,
  PUBLISHER_STATS,
} from "./data/adminData.js";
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
  likes: "newstoon_likes_v1",
  bookmarks: "newstoon_bookmarks_v1",
  votes: "newstoon_votes_v1",
  comments: "newstoon_comments_v1",
  settings: "newstoon_settings_v1",
  variants: "newstoon_variants_v1",
  notices: "newstoon_notices_v1",
  batchJobs: "newstoon_batch_jobs_v1",
  members: "newstoon_members_v1",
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
  dailyCustomCount: 0,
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
const activeSection = ref("reels");
const selectedCategory = ref("ALL");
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
const likedIds = ref(readStorage(STORAGE_KEYS.likes, []));
const bookmarkedIds = ref(readStorage(STORAGE_KEYS.bookmarks, ["toon-youth-housing"]));
const pollVotes = ref(readStorage(STORAGE_KEYS.votes, {}));
const commentsByToon = ref(readStorage(STORAGE_KEYS.comments, INITIAL_COMMENTS));
const notifications = ref([...INITIAL_NOTIFICATIONS]);
const notices = ref(readStorage(STORAGE_KEYS.notices, INITIAL_NOTICES));
const batchJobs = ref(readStorage(STORAGE_KEYS.batchJobs, INITIAL_BATCH_JOBS));
const members = ref(
  readStorage(STORAGE_KEYS.members, INITIAL_MEMBERS).map((m) =>
    m.role === "EDITOR"
      ? {
          ...m,
          role: "ADMIN",
          nickname: m.nickname === "외신에디터" ? "운영관리자" : m.nickname,
        }
      : m
  )
);
const selectedNoticeIdForUser = ref(null);
const dismissedNoticeBannerId = ref(null);
const activeBatchTimers = new Set();

// Unified Auth Modal State (Role toggle: "reader" | "admin")
const authModalOpen = ref(false);
const authModalInitialRole = ref("reader");

function openAuthModal(role = "reader") {
  authModalInitialRole.value = role === "admin" ? "admin" : "reader";
  authModalOpen.value = true;
}

// In-memory Admin Session State (server-verified Bearer token; never stored in localStorage/sessionStorage)
const adminToken = ref(null);
const adminEmail = ref(null);
const isAdminAuthenticated = computed(() => Boolean(adminToken.value));

// In-memory Reader User Session State (server-verified Bearer token; never stored in localStorage/sessionStorage)
const userToken = ref(null);
const currentUser = ref(null);

// Cached Style Variants
function initVariantCache() {
  const stored = readStorage(STORAGE_KEYS.variants, {});
  const seeded = {};
  for (const toon of INITIAL_TOONS) {
    if (toon.presetVariants) {
      for (const [sKey, variant] of Object.entries(toon.presetVariants)) {
        if (variant) {
          seeded[`${toon.id}:${sKey}`] = variant;
        }
      }
    }
  }
  return { ...seeded, ...stored };
}

const variantCache = ref(initVariantCache());

watch(
  settings,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.settings, JSON.stringify(val));
  },
  { deep: true }
);
watch(
  likedIds,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.likes, JSON.stringify(val));
  },
  { deep: true }
);
watch(
  bookmarkedIds,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.bookmarks, JSON.stringify(val));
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
watch(
  commentsByToon,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.comments, JSON.stringify(val));
  },
  { deep: true }
);
watch(
  variantCache,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.variants, JSON.stringify(val));
  },
  { deep: true }
);
watch(
  notices,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.notices, JSON.stringify(val));
  },
  { deep: true }
);
watch(
  batchJobs,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.batchJobs, JSON.stringify(val));
  },
  { deep: true }
);
watch(
  members,
  (val) => {
    window.localStorage.setItem(STORAGE_KEYS.members, JSON.stringify(val));
  },
  { deep: true }
);

// Active Toon & Playback State
const activeToonId = ref(INITIAL_TOONS[0].id);
const activeCutIndex = ref(1);
const viewMode = ref(settings.value.defaultViewMode);
const isPlaying = ref(true);

// Right Panel & Mobile Sheet
const rightTab = ref("chat");
const mobileSheetOpen = ref(false);

// Style & Remix State with Retry Memory
const styleByToon = ref({});
const isRemixing = ref(false);
const remixError = ref(null);
const lastFailedRemixArgs = ref(null);

// Chat State with Retry Memory
function initChatMap() {
  const map = {};
  for (const t of INITIAL_TOONS) {
    map[t.id] = [...t.initialChat];
  }
  return map;
}

const chatByToon = ref(initChatMap());
const isChatLoading = ref(false);
const chatError = ref(null);
const lastFailedChatMessage = ref(null);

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
  return INITIAL_TOONS.filter((t) => {
    if (selectedCategory.value !== "ALL" && t.category !== selectedCategory.value) {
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
});

const activeToonIndex = computed(() => {
  const idx = filteredToons.value.findIndex((t) => t.id === activeToonId.value);
  return idx >= 0 ? idx : 0;
});

const activeToon = computed(
  () => filteredToons.value[activeToonIndex.value] || INITIAL_TOONS[0]
);

const activeStyleKey = computed(
  () =>
    styleByToon.value[activeToon.value.id] ||
    settings.value.preferredStyle ||
    "EDITORIAL"
);

const activeStylePreset = computed(
  () =>
    CHARACTER_STYLES.find((s) => s.key === activeStyleKey.value) ||
    CHARACTER_STYLES[0]
);

const activeVariant = computed(
  () => variantCache.value[`${activeToon.value.id}:${activeStyleKey.value}`]
);

const activeCuts = computed(() => {
  if (activeStyleKey.value === "EDITORIAL" || !activeVariant.value) {
    return activeToon.value.cuts;
  }
  return activeVariant.value.cuts;
});

const cachedStyleKeysForActiveToon = computed(() => {
  const keys = [];
  for (const s of CHARACTER_STYLES) {
    if (variantCache.value[`${activeToon.value.id}:${s.key}`]) {
      keys.push(s.key);
    }
  }
  return keys;
});

// Stepper Handlers
function goToToonByIndex(nextIdx) {
  if (filteredToons.value.length === 0) return;
  const wrapped =
    (nextIdx + filteredToons.value.length) % filteredToons.value.length;
  activeToonId.value = filteredToons.value[wrapped].id;
  activeCutIndex.value = 0;
  chatError.value = null;
  lastFailedChatMessage.value = null;
  remixError.value = null;
  lastFailedRemixArgs.value = null;
}

function handlePrevToon() {
  goToToonByIndex(activeToonIndex.value - 1);
}

function handleNextToon() {
  goToToonByIndex(activeToonIndex.value + 1);
}

// Desktop keyboard navigation
function onKeyDown(e) {
  if (activeSection.value !== "reels") return;
  const target = e.target;
  if (
    target &&
    (target.tagName === "INPUT" ||
      target.tagName === "TEXTAREA" ||
      target.isContentEditable)
  ) {
    return;
  }
  if (e.key === "ArrowDown") {
    e.preventDefault();
    handleNextToon();
  } else if (e.key === "ArrowUp") {
    e.preventDefault();
    handlePrevToon();
  } else if (e.key === "ArrowRight") {
    e.preventDefault();
    activeCutIndex.value = (activeCutIndex.value + 1) % activeCuts.value.length;
  } else if (e.key === "ArrowLeft") {
    e.preventDefault();
    activeCutIndex.value =
      activeCutIndex.value > 0
        ? activeCutIndex.value - 1
        : activeCuts.value.length - 1;
  } else if (e.key === " ") {
    e.preventDefault();
    isPlaying.value = !isPlaying.value;
  }
}

onMounted(() => {
  window.addEventListener("keydown", onKeyDown);
});

onUnmounted(() => {
  window.removeEventListener("keydown", onKeyDown);
  if (toastTimer !== null) {
    window.clearTimeout(toastTimer);
  }
  for (const timerId of activeBatchTimers) {
    window.clearTimeout(timerId);
  }
  activeBatchTimers.clear();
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
  if (likedIds.value.includes(toonId)) {
    likedIds.value = likedIds.value.filter((id) => id !== toonId);
  } else {
    likedIds.value = [...likedIds.value, toonId];
  }
}

function handleToggleBookmark(toonId) {
  const exists = bookmarkedIds.value.includes(toonId);
  showToast(exists ? "저장함에서 뺐습니다." : "저장함에 보관했습니다.");
  if (exists) {
    bookmarkedIds.value = bookmarkedIds.value.filter((id) => id !== toonId);
  } else {
    bookmarkedIds.value = [...bookmarkedIds.value, toonId];
  }
}

function handleVote(choice) {
  pollVotes.value = { ...pollVotes.value, [activeToon.value.id]: choice };
  const label =
    choice === "A"
      ? activeToon.value.poll.optionALabel
      : activeToon.value.poll.optionBLabel;
  showToast(`'${label}'에 의견이 반영되었습니다.`);
}

function handleAddComment(content) {
  const newComment = {
    id: `c-${Date.now()}`,
    author: settings.value.nickname || "독자",
    content,
    createdAt: "방금 전",
    isMine: true,
    likes: 0,
  };
  const current = commentsByToon.value[activeToon.value.id] || [];
  commentsByToon.value = {
    ...commentsByToon.value,
    [activeToon.value.id]: [newComment, ...current],
  };
  showToast("댓글을 남겼습니다.");
}

function handleDeleteComment(commentId) {
  const current = commentsByToon.value[activeToon.value.id] || [];
  commentsByToon.value = {
    ...commentsByToon.value,
    [activeToon.value.id]: current.filter((c) => c.id !== commentId),
  };
  showToast("댓글을 삭제했습니다.");
}

function handleShare() {
  const shareText = `[뉴스툰] ${activeToon.value.title} - ${window.location.href}`;
  if (navigator.clipboard?.writeText) {
    navigator.clipboard.writeText(shareText).catch(() => {});
  }
  showToast("기사 주소를 복사했습니다.");
}

// Context Q&A API Call
async function handleSendChat(text) {
  const toon = activeToon.value;
  const currentHistory = chatByToon.value[toon.id] || toon.initialChat;
  const isRetry = lastFailedChatMessage.value === text;
  const updatedHistory = isRetry
    ? currentHistory
    : [
        ...currentHistory,
        {
          id: `u-${Date.now()}`,
          role: "user",
          text,
          timestamp: "방금 전",
        },
      ];

  if (!isRetry) {
    chatByToon.value = {
      ...chatByToon.value,
      [toon.id]: updatedHistory,
    };
  }

  isChatLoading.value = true;
  chatError.value = null;
  lastFailedChatMessage.value = null;

  try {
    const res = await fetch("/api/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        toon: {
          title: toon.title,
          subtitle: toon.subtitle,
          categoryLabel: toon.categoryLabel,
          sourceName: toon.sourceName,
          licenseType: toon.licenseType,
          aiSummaryPoints: toon.aiSummaryPoints,
          fullArticleContext: toon.fullArticleContext,
          cuts: activeCuts.value,
        },
        styleName: activeVariant.value?.styleLabel || activeStylePreset.value.displayName,
        history: currentHistory.map((m) => ({ role: m.role, text: m.text })),
        message: text,
      }),
    });

    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || "답변을 불러오지 못했습니다.");
    }

    const aiMsg = {
      id: `a-${Date.now()}`,
      role: "assistant",
      text: data.reply,
      timestamp: "방금 전",
    };
    chatByToon.value = {
      ...chatByToon.value,
      [toon.id]: [...updatedHistory, aiMsg],
    };
  } catch (err) {
    const msg =
      err instanceof Error
        ? err.message
        : "서버와 연결되지 않았습니다. 잠시 후 다시 시도해 주세요.";
    chatError.value = msg;
    lastFailedChatMessage.value = text;
  } finally {
    isChatLoading.value = false;
  }
}

function handleResetChat() {
  chatByToon.value = {
    ...chatByToon.value,
    [activeToon.value.id]: [...activeToon.value.initialChat],
  };
  chatError.value = null;
  lastFailedChatMessage.value = null;
  showToast("대화를 처음 상태로 되돌렸습니다.");
}

// Style Remix API Call
async function generateStyleRemix(styleKey, styleName, toneGuide, customPrompt) {
  if (!userToken.value) {
    remixError.value = "화풍 각색은 회원 전용 기능입니다. 로그인 후 이용해 주세요.";
    lastFailedRemixArgs.value = { styleKey, styleName, toneGuide, customPrompt };
    openAuthModal("reader");
    return;
  }

  const toon = activeToon.value;
  isRemixing.value = true;
  remixError.value = null;
  lastFailedRemixArgs.value = null;

  try {
    const res = await fetch("/api/remix", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${userToken.value}`,
      },
      body: JSON.stringify({
        toon: {
          title: toon.title,
          subtitle: toon.subtitle,
          categoryLabel: toon.categoryLabel,
          sourceName: toon.sourceName,
          licenseType: toon.licenseType,
          aiSummaryPoints: toon.aiSummaryPoints,
          fullArticleContext: toon.fullArticleContext,
          cuts: toon.cuts,
        },
        styleKey,
        styleName,
        toneGuide,
        customPrompt,
      }),
    });

    const data = await res.json();
    if (!res.ok) {
      if (res.status === 401) {
        userToken.value = null;
        currentUser.value = null;
        openAuthModal("reader");
      }
      throw new Error(data.error || "대본 각색에 실패했습니다.");
    }

    const remixedCuts = toon.cuts.map((orig, idx) => {
      const gen = data.cuts[idx] || {};
      return {
        ...orig,
        sceneBanner: gen.sceneBanner || orig.sceneBanner,
        speakerName: gen.speakerName || orig.speakerName,
        primaryDialogue: gen.primaryDialogue || orig.primaryDialogue,
        secondarySpeaker: gen.secondarySpeaker || orig.secondarySpeaker,
        secondaryDialogue: gen.secondaryDialogue || orig.secondaryDialogue,
        bubbleType:
          gen.bubbleType === "THOUGHT" || gen.bubbleType === "NARRATION"
            ? gen.bubbleType
            : "SPEECH",
      };
    });

    const newVariant = {
      styleKey,
      styleLabel: customPrompt ? customPrompt : styleName,
      customPrompt,
      styleDnaNote: data.styleDnaNote || styleName,
      cuts: remixedCuts,
      createdAt: "방금 생성",
    };

    variantCache.value = {
      ...variantCache.value,
      [`${toon.id}:${styleKey}`]: newVariant,
    };
    styleByToon.value = { ...styleByToon.value, [toon.id]: styleKey };

    if (styleKey === "CUSTOM") {
      settings.value = {
        ...settings.value,
        dailyCustomCount: Math.min(3, settings.value.dailyCustomCount + 1),
      };
    }
    showToast(`'${newVariant.styleLabel}' 대본으로 바꿨습니다.`);
  } catch (err) {
    const msg =
      err instanceof Error ? err.message : "화풍 각색 중 문제가 생겼습니다.";
    remixError.value = msg;
    lastFailedRemixArgs.value = { styleKey, styleName, toneGuide, customPrompt };
  } finally {
    isRemixing.value = false;
  }
}

function handleRetryRemix() {
  if (!lastFailedRemixArgs.value) return;
  const { styleKey, styleName, toneGuide, customPrompt } = lastFailedRemixArgs.value;
  generateStyleRemix(styleKey, styleName, toneGuide, customPrompt);
}

function handleSelectPresetStyle(key) {
  remixError.value = null;
  lastFailedRemixArgs.value = null;

  if (key === "EDITORIAL") {
    styleByToon.value = { ...styleByToon.value, [activeToon.value.id]: "EDITORIAL" };
    showToast("기본 뉴스툰 오리지널 화풍으로 돌아왔습니다.");
    return;
  }

  const cacheKey = `${activeToon.value.id}:${key}`;
  if (variantCache.value[cacheKey]) {
    styleByToon.value = { ...styleByToon.value, [activeToon.value.id]: key };
    showToast(`'${variantCache.value[cacheKey].styleLabel}' 버전으로 전환했습니다.`);
    return;
  }

  const preset = CHARACTER_STYLES.find((s) => s.key === key);
  if (preset) {
    generateStyleRemix(preset.key, preset.displayName, preset.toneGuide);
  }
}

function handleRunCustomRemix(prompt) {
  if (settings.value.dailyCustomCount >= 3) {
    remixError.value = "오늘 직접 입력 횟수(3회)를 모두 사용했습니다.";
    return;
  }
  generateStyleRemix(
    "CUSTOM",
    prompt,
    "사용자 지정 캐릭터의 개성 있는 대화체",
    prompt
  );
}

async function verifyAdminSessionWithServer() {
  if (!adminToken.value) return false;
  try {
    const res = await fetch("/api/admin/verify", {
      headers: { Authorization: `Bearer ${adminToken.value}` },
    });
    if (!res.ok) {
      adminToken.value = null;
      adminEmail.value = null;
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

function handleAdminAuthenticated({ token, adminEmail: email, wasInitialSetup }) {
  adminToken.value = token;
  adminEmail.value = email;
  authModalOpen.value = false;
  activeSection.value = "admin";
  mobileSheetOpen.value = false;
  showToast(
    wasInitialSetup
      ? "관리자 비밀번호를 설정하고 로그인했습니다."
      : "관리자 계정으로 로그인했습니다."
  );
}

async function handleAdminLogout() {
  const token = adminToken.value;
  adminToken.value = null;
  adminEmail.value = null;
  if (activeSection.value === "admin") {
    activeSection.value = "reels";
  }
  if (token) {
    fetch("/api/admin/auth/logout", {
      method: "POST",
      headers: { Authorization: `Bearer ${token}` },
    }).catch(() => {});
  }
  showToast("관리자 로그아웃되었습니다.");
}

function handleUserAuthenticated({ token, user, isNewAccount }) {
  userToken.value = token;
  currentUser.value = user;
  authModalOpen.value = false;
  if (user?.nickname) {
    settings.value = { ...settings.value, nickname: user.nickname };
  }
  if (isNewAccount && user) {
    const exists = members.value.some((m) => m.email === user.email);
    if (!exists) {
      const styleLabel =
        CHARACTER_STYLES.find((s) => s.key === settings.value.preferredStyle)?.displayName ||
        "뉴스툰 오리지널";
      members.value = [
        {
          id: user.id,
          name: user.name,
          nickname: user.nickname,
          email: user.email,
          role: "USER",
          status: "ACTIVE",
          joinedAt: user.joinedAt,
          lastActiveAt: "방금 전",
          commentsCount: 0,
          bookmarksCount: bookmarkedIds.value.length,
          preferredStyle: styleLabel,
        },
        ...members.value,
      ];
    }
  }
  activeSection.value = "profile";
  mobileSheetOpen.value = false;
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
  if (token) {
    fetch("/api/user/auth/logout", {
      method: "POST",
      headers: { Authorization: `Bearer ${token}` },
    }).catch(() => {});
  }
  showToast("로그아웃되었습니다.");
}

function handleUserProfileUpdated(updatedUser) {
  currentUser.value = updatedUser;
  if (updatedUser?.nickname) {
    settings.value = { ...settings.value, nickname: updatedUser.nickname };
  }
  members.value = members.value.map((m) =>
    m.email === updatedUser.email
      ? { ...m, name: updatedUser.name, nickname: updatedUser.nickname }
      : m
  );
  showToast("개인정보가 수정되었습니다.");
}

function handleUserAccountDeleted() {
  const deletedEmail = currentUser.value?.email;
  if (deletedEmail) {
    members.value = members.value.filter((m) => m.email !== deletedEmail);
  }
  userToken.value = null;
  currentUser.value = null;
  activeSection.value = "reels";
  showToast("회원 탈퇴가 완료되었습니다.");
}

async function handleSelectSection(section) {
  if (section === "admin") {
    if (!isAdminAuthenticated.value) {
      openAuthModal("admin");
      return;
    }
    const stillValid = await verifyAdminSessionWithServer();
    if (!stillValid) {
      activeSection.value = "reels";
      openAuthModal("admin");
      showToast("관리자 세션이 만료되어 다시 로그인이 필요합니다.");
      return;
    }
    activeSection.value = "admin";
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

function handleOpenToonInReels(toonId, openChat = false) {
  selectedCategory.value = "ALL";
  searchQuery.value = "";
  activeToonId.value = toonId;
  activeCutIndex.value = 0;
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
    viewMode.value = partial.defaultViewMode;
  }
}

function handleMarkAllRead() {
  notifications.value = notifications.value.map((n) => ({ ...n, read: true }));
  showToast("모든 알림을 읽음으로 표시했습니다.");
}

function handleClickNotification(n) {
  notifications.value = notifications.value.map((item) =>
    item.id === n.id ? { ...item, read: true } : item
  );
  if (n.toonId) {
    handleOpenToonInReels(n.toonId, false);
  }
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

function formatTodayDotDate() {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, "0");
  const d = String(now.getDate()).padStart(2, "0");
  return `${y}.${m}.${d}`;
}

function formatNowTimestamp() {
  const now = new Date();
  const datePart = formatTodayDotDate();
  const hh = String(now.getHours()).padStart(2, "0");
  const mm = String(now.getMinutes()).padStart(2, "0");
  const ss = String(now.getSeconds()).padStart(2, "0");
  return { dateTime: `${datePart} ${hh}:${mm}:${ss}`, timeOnly: `${hh}:${mm}:${ss}` };
}

// Notice Handlers (User + Admin synchronized)
function handleOpenUserNotices(noticeId = null) {
  selectedNoticeIdForUser.value = noticeId;
  activeSection.value = "notices";
  mobileSheetOpen.value = false;
}

function handleViewNotice(noticeId) {
  notices.value = notices.value.map((n) =>
    n.id === noticeId ? { ...n, views: n.views + 1 } : n
  );
}

function handleCreateNotice(payload) {
  const newNotice = {
    id: `notice-${Date.now()}`,
    ...payload,
    createdAt: formatTodayDotDate(),
    views: 0,
  };
  notices.value = [newNotice, ...notices.value];
  if (newNotice.isPinned && newNotice.status === "PUBLISHED") {
    dismissedNoticeBannerId.value = null;
  }
  showToast(
    newNotice.status === "PUBLISHED"
      ? "공지사항을 등록하고 사용자 화면에 게시했습니다."
      : "공지사항을 임시저장했습니다."
  );
}

function handleUpdateNotice(id, payload) {
  notices.value = notices.value.map((n) =>
    n.id === id ? { ...n, ...payload } : n
  );
  showToast("공지사항을 수정했습니다.");
}

function handleDeleteNotice(id) {
  notices.value = notices.value.filter((n) => n.id !== id);
  if (selectedNoticeIdForUser.value === id) {
    selectedNoticeIdForUser.value = null;
  }
  showToast("공지사항을 삭제했습니다.");
}

function handleTogglePinNotice(id) {
  let pinnedNow = false;
  notices.value = notices.value.map((n) => {
    if (n.id !== id) return n;
    pinnedNow = !n.isPinned;
    return { ...n, isPinned: pinnedNow };
  });
  if (pinnedNow) {
    dismissedNoticeBannerId.value = null;
  }
  showToast(pinnedNow ? "상단 고정 공지로 설정했습니다." : "상단 고정을 해제했습니다.");
}

function handleTogglePublishNotice(id) {
  let publishedNow = false;
  notices.value = notices.value.map((n) => {
    if (n.id !== id) return n;
    publishedNow = n.status !== "PUBLISHED";
    return { ...n, status: publishedNow ? "PUBLISHED" : "DRAFT" };
  });
  showToast(
    publishedNow
      ? "공지를 사용자 화면에 게시했습니다."
      : "공지를 임시저장(숨김) 상태로 변경했습니다."
  );
}

// Batch Processing Handlers
function handleRunManualBatch(stage) {
  const { dateTime, timeOnly } = formatNowTimestamp();
  const jobId = `batch-manual-${Date.now()}`;
  const stageMeta = {
    "보도자료 수집": {
      jobName: "수동 국내 정책 보도자료 수집",
      sourceGroup: "국토부 · 기재부 · 과기정통부",
      items: 16,
      duration: 24,
    },
    "외신 번역": {
      jobName: "수동 해외 외신 수집 및 한국어 번역",
      sourceGroup: "The Guardian · Reuters · BBC",
      items: 10,
      duration: 31,
    },
    "4컷 대본 생성": {
      jobName: "수동 AI 4컷 대본 및 컷 구성 생성",
      sourceGroup: "API 수집 대기 기사",
      items: 4,
      duration: 38,
    },
  };
  const meta = stageMeta[stage] || stageMeta["보도자료 수집"];

  const newJob = {
    id: jobId,
    jobName: meta.jobName,
    stage,
    sourceGroup: meta.sourceGroup,
    schedule: "수동 실행",
    startedAt: dateTime,
    durationSec: 0,
    totalItems: meta.items,
    successItems: 0,
    failedItems: 0,
    status: "RUNNING",
    logs: [
      `${timeOnly} [시작] 관리자 수동 요청으로 '${stage}' 배치 작업을 시작했습니다.`,
      `${timeOnly} [연결] 대상 소스(${meta.sourceGroup}) 응답 확인 중...`,
    ],
  };

  batchJobs.value = [newJob, ...batchJobs.value];
  showToast(`'${stage}' 수동 배치를 시작했습니다.`);

  const timerId = window.setTimeout(() => {
    activeBatchTimers.delete(timerId);
    const doneTime = formatNowTimestamp().timeOnly;
    batchJobs.value = batchJobs.value.map((j) =>
      j.id === jobId
        ? {
            ...j,
            status: "SUCCESS",
            durationSec: meta.duration,
            successItems: meta.items,
            failedItems: 0,
            logs: [
              ...j.logs,
              `${doneTime} [처리] 총 ${meta.items}건 파싱 및 검증 통과`,
              `${doneTime} [완료] 수동 배치 정상 종료 (실패 0건)`,
            ],
          }
        : j
    );
    showToast(`'${stage}' 배치가 정상 완료되었습니다.`);
  }, 1400);
  activeBatchTimers.add(timerId);
}

function handleRetryBatchJob(jobId) {
  const { dateTime, timeOnly } = formatNowTimestamp();
  batchJobs.value = batchJobs.value.map((j) =>
    j.id === jobId
      ? {
          ...j,
          status: "RUNNING",
          startedAt: dateTime,
          logs: [
            ...j.logs,
            `${timeOnly} [재실행] 실패 항목 ${j.failedItems}건 재처리 요청 시작`,
          ],
        }
      : j
  );
  showToast("실패한 배치 작업을 재실행합니다.");

  const timerId = window.setTimeout(() => {
    activeBatchTimers.delete(timerId);
    const doneTime = formatNowTimestamp().timeOnly;
    batchJobs.value = batchJobs.value.map((j) =>
      j.id === jobId
        ? {
            ...j,
            status: "SUCCESS",
            successItems: j.totalItems,
            failedItems: 0,
            durationSec: Math.max(18, j.durationSec - 12),
            logs: [
              ...j.logs,
              `${doneTime} [복구] 재시도 큐 전량 처리 완료 (${j.totalItems}/${j.totalItems}건)`,
              `${doneTime} [완료] 배치 상태 정상 복구`,
            ],
          }
        : j
    );
    showToast("배치 재실행이 정상 완료되었습니다.");
  }, 1300);
  activeBatchTimers.add(timerId);
}

// Member Management Handlers
function handleUpdateMemberRole(memberId, role) {
  const roleLabel = role === "ADMIN" ? "관리자" : "일반 독자";
  members.value = members.value.map((m) =>
    m.id === memberId ? { ...m, role } : m
  );
  showToast(`회원 권한을 '${roleLabel}'로 변경했습니다.`);
}

function handleToggleMemberStatus(memberId) {
  let nextStatus = "ACTIVE";
  members.value = members.value.map((m) => {
    if (m.id !== memberId) return m;
    nextStatus = m.status === "SUSPENDED" ? "ACTIVE" : "SUSPENDED";
    return { ...m, status: nextStatus };
  });
  showToast(
    nextStatus === "SUSPENDED"
      ? "계정을 이용 정지 상태로 전환했습니다."
      : "계정 이용 정지를 해제했습니다."
  );
}

const unreadNotifications = computed(
  () => notifications.value.filter((n) => !n.read).length
);
const publishedNoticesCount = computed(
  () => notices.value.filter((n) => n.status === "PUBLISHED").length
);
const topPinnedNotice = computed(() => {
  const pinned = notices.value
    .filter((n) => n.status === "PUBLISHED" && n.isPinned)
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
  return pinned[0] || null;
});
const failedBatchesCount = computed(
  () => batchJobs.value.filter((j) => j.status === "FAILED").length
);
const activeComments = computed(
  () => commentsByToon.value[activeToon.value.id] || []
);
const activeChat = computed(
  () => chatByToon.value[activeToon.value.id] || activeToon.value.initialChat
);
const bookmarkedToons = computed(() =>
  INITIAL_TOONS.filter((t) => bookmarkedIds.value.includes(t.id))
);
const likedToons = computed(() =>
  INITIAL_TOONS.filter((t) => likedIds.value.includes(t.id))
);
const myComments = computed(() => {
  const list = [];
  for (const toon of INITIAL_TOONS) {
    const comments = commentsByToon.value[toon.id] || [];
    for (const c of comments) {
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
const activeCommentsCount = computed(
  () =>
    activeToon.value.commentsCount +
    activeComments.value.filter((c) => c.isMine).length
);
const showRightPanelOnDesktop = computed(
  () => activeSection.value === "reels" || activeSection.value === "chat"
);
</script>

<template>
  <div class="min-h-screen flex bg-[#F6F5F0] dark:bg-[#141413] text-[#171717] dark:text-[#EDEDEA]">
    <!-- LEFT DESKTOP SIDEBAR -->
    <SidebarNav
      :active-section="activeSection"
      :bookmarks-count="bookmarkedIds.length"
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
            오늘 발행
            <strong class="font-mono-num text-[#171717] dark:text-[#EDEDEA]">
              {{ INITIAL_TOONS.length }}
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
          <button
            type="button"
            class="hover:text-[#171717] dark:hover:text-[#EDEDEA] transition-colors truncate"
            @click="handleOpenToonInReels('toon-youth-housing')"
          >
            청년 주택 지원 완화
          </button>
          <span aria-hidden="true">/</span>
          <button
            type="button"
            class="hover:text-[#171717] dark:hover:text-[#EDEDEA] transition-colors truncate"
            @click="handleOpenToonInReels('toon-guardian-climate')"
          >
            영국·EU 기후 협약
          </button>
        </div>
      </div>

      <!-- PINNED NOTICE BANNER (USER-FACING) -->
      <div
        v-if="
          (activeSection === 'reels' || activeSection === 'home') &&
          topPinnedNotice &&
          dismissedNoticeBannerId !== topPinnedNotice.id
        "
        class="px-4 lg:px-6 py-2 border-b border-[#E2DFD6] dark:border-[#2A2926] bg-[#FFFFFF] dark:bg-[#1C1B19] flex items-center justify-between gap-3 shrink-0"
      >
        <button
          type="button"
          class="flex items-center gap-2 min-w-0 text-left group"
          @click="handleOpenUserNotices(topPinnedNotice.id)"
        >
          <Megaphone :stroke-width="1.75" class="w-3.5 h-3.5 text-[#D9381E] shrink-0" />
          <span class="text-[11.5px] font-bold text-[#D9381E] shrink-0">공지</span>
          <span
            class="text-[12.5px] text-[#2E2D2A] dark:text-[#D7D5CE] group-hover:text-[#D9381E] transition-colors truncate"
          >
            {{ topPinnedNotice.title }}
          </span>
        </button>
        <div class="flex items-center gap-2 shrink-0">
          <button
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
            @click="dismissedNoticeBannerId = topPinnedNotice.id"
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
        <!-- 4-CUT REELS VIEW -->
        <div
          v-if="activeSection === 'reels'"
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
                아래 추천 키워드를 누르거나 전체 목록으로 돌아가 보세요.
              </p>
            </div>
            <div class="flex flex-wrap justify-center gap-1.5">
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
            :toon="activeToon"
            :cuts="activeCuts"
            :toon-index="activeToonIndex"
            :total-toons="filteredToons.length"
            :active-cut-index="activeCutIndex"
            :view-mode="viewMode"
            :is-playing="isPlaying"
            :is-remixing="isRemixing"
            :auto-play-seconds="settings.autoPlaySeconds"
            :is-liked="likedIds.includes(activeToon.id)"
            :is-bookmarked="bookmarkedIds.includes(activeToon.id)"
            :comments-count="activeCommentsCount"
            :user-vote="pollVotes[activeToon.id] || null"
            :style-preset="activeStylePreset"
            :custom-style-label="activeVariant?.styleLabel"
            @select-cut="(idx) => (activeCutIndex = idx)"
            @prev-toon="handlePrevToon"
            @next-toon="handleNextToon"
            @change-view-mode="(mode) => (viewMode = mode)"
            @toggle-play="isPlaying = !isPlaying"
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
              :toon="activeToon"
              :cuts="activeCuts"
              :toon-index="activeToonIndex"
              :total-toons="filteredToons.length"
              :active-cut-index="activeCutIndex"
              :view-mode="viewMode"
              :is-playing="isPlaying"
              :is-remixing="isRemixing"
              :auto-play-seconds="settings.autoPlaySeconds"
              :is-liked="likedIds.includes(activeToon.id)"
              :is-bookmarked="bookmarkedIds.includes(activeToon.id)"
              :comments-count="activeCommentsCount"
              :user-vote="pollVotes[activeToon.id] || null"
              :style-preset="activeStylePreset"
              :custom-style-label="activeVariant?.styleLabel"
              @select-cut="(idx) => (activeCutIndex = idx)"
              @prev-toon="handlePrevToon"
              @next-toon="handleNextToon"
              @change-view-mode="(mode) => (viewMode = mode)"
              @toggle-play="isPlaying = !isPlaying"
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
              :active-cut-index="activeCutIndex"
              :active-tab="rightTab"
              :chat-messages="activeChat"
              :is-chat-loading="isChatLoading"
              :chat-error="chatError"
              :last-failed-chat-message="lastFailedChatMessage"
              :comments="activeComments"
              :active-style-key="activeStyleKey"
              :active-variant="activeVariant"
              :cached-style-keys="cachedStyleKeysForActiveToon"
              :is-remixing="isRemixing"
              :remix-error="remixError"
              :can-retry-remix="Boolean(lastFailedRemixArgs)"
              :daily-custom-count="settings.dailyCustomCount"
              @select-cut="(idx) => (activeCutIndex = idx)"
              @change-tab="(tab) => (rightTab = tab)"
              @send-chat="handleSendChat"
              @reset-chat="handleResetChat"
              @add-comment="handleAddComment"
              @delete-comment="handleDeleteComment"
              @retry-remix="handleRetryRemix"
              @select-preset-style="handleSelectPresetStyle"
              @run-custom-remix="handleRunCustomRemix"
            />
          </div>
        </template>

        <!-- BROADSHEET HOME VIEW -->
        <HomeFeedView
          v-else-if="activeSection === 'home'"
          :toons="filteredToons"
          :liked-ids="likedIds"
          :bookmarked-ids="bookmarkedIds"
          @open-toon-in-reels="handleOpenToonInReels"
          @toggle-bookmark="handleToggleBookmark"
          @reset-filters="handleResetFilters"
          @quick-search="handleQuickKeyword"
        />

        <!-- BOOKMARKS VIEW -->
        <BookmarksView
          v-else-if="activeSection === 'bookmarks'"
          :bookmarked-toons="bookmarkedToons"
          @open-toon-in-reels="(id) => handleOpenToonInReels(id, false)"
          @remove-bookmark="handleToggleBookmark"
          @explore-reels="activeSection = 'reels'"
        />

        <!-- NOTIFICATIONS VIEW -->
        <NotificationsView
          v-else-if="activeSection === 'notifications'"
          :notifications="notifications"
          @mark-all-read="handleMarkAllRead"
          @click-notification="handleClickNotification"
        />

        <!-- MY PAGE / SETTINGS VIEW -->
        <ProfileSettingsView
          v-else-if="activeSection === 'profile'"
          :user="currentUser"
          :user-token="userToken"
          :settings="settings"
          :liked-toons="likedToons"
          :bookmarked-toons="bookmarkedToons"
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
          :notices="notices"
          :initial-notice-id="selectedNoticeIdForUser"
          @view-notice="handleViewNotice"
          @clear-initial-notice="selectedNoticeIdForUser = null"
        />

        <!-- ADMIN CONSOLE VIEW (AUTHENTICATED ADMIN ONLY) -->
        <AdminDashboardView
          v-else-if="activeSection === 'admin' && isAdminAuthenticated"
          :notices="notices"
          :batch-jobs="batchJobs"
          :publisher-stats="PUBLISHER_STATS"
          :members="members"
          :toons-count="INITIAL_TOONS.length"
          :admin-email="adminEmail || ''"
          @run-manual-batch="handleRunManualBatch"
          @retry-batch-job="handleRetryBatchJob"
          @create-notice="handleCreateNotice"
          @update-notice="handleUpdateNotice"
          @delete-notice="handleDeleteNotice"
          @toggle-pin-notice="handleTogglePinNotice"
          @toggle-publish-notice="handleTogglePublishNotice"
          @update-member-role="handleUpdateMemberRole"
          @toggle-member-status="handleToggleMemberStatus"
          @open-user-notices="handleOpenUserNotices(null)"
          @admin-logout="handleAdminLogout"
        />
      </main>
    </div>

    <!-- DESKTOP RIGHT CONTEXT PANEL -->
    <aside
      v-if="showRightPanelOnDesktop"
      class="hidden lg:block w-[388px] xl:w-[412px] shrink-0 h-screen sticky top-0"
    >
      <RightContextPanel
        :toon="activeToon"
        :active-cuts="activeCuts"
        :active-cut-index="activeCutIndex"
        :active-tab="rightTab"
        :chat-messages="activeChat"
        :is-chat-loading="isChatLoading"
        :chat-error="chatError"
        :last-failed-chat-message="lastFailedChatMessage"
        :comments="activeComments"
        :active-style-key="activeStyleKey"
        :active-variant="activeVariant"
        :cached-style-keys="cachedStyleKeysForActiveToon"
        :is-remixing="isRemixing"
        :remix-error="remixError"
        :can-retry-remix="Boolean(lastFailedRemixArgs)"
        :daily-custom-count="settings.dailyCustomCount"
        @select-cut="(idx) => (activeCutIndex = idx)"
        @change-tab="(tab) => (rightTab = tab)"
        @send-chat="handleSendChat"
        @reset-chat="handleResetChat"
        @add-comment="handleAddComment"
        @delete-comment="handleDeleteComment"
        @retry-remix="handleRetryRemix"
        @select-preset-style="handleSelectPresetStyle"
        @run-custom-remix="handleRunCustomRemix"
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
          :active-cut-index="activeCutIndex"
          :active-tab="rightTab"
          :chat-messages="activeChat"
          :is-chat-loading="isChatLoading"
          :chat-error="chatError"
          :last-failed-chat-message="lastFailedChatMessage"
          :comments="activeComments"
          :active-style-key="activeStyleKey"
          :active-variant="activeVariant"
          :cached-style-keys="cachedStyleKeysForActiveToon"
          :is-remixing="isRemixing"
          :remix-error="remixError"
          :can-retry-remix="Boolean(lastFailedRemixArgs)"
          :daily-custom-count="settings.dailyCustomCount"
          is-mobile-sheet
          @select-cut="
            (idx) => {
              activeCutIndex = idx;
              mobileSheetOpen = false;
            }
          "
          @change-tab="(tab) => (rightTab = tab)"
          @send-chat="handleSendChat"
          @reset-chat="handleResetChat"
          @add-comment="handleAddComment"
          @delete-comment="handleDeleteComment"
          @retry-remix="handleRetryRemix"
          @select-preset-style="handleSelectPresetStyle"
          @run-custom-remix="handleRunCustomRemix"
          @close-mobile-sheet="mobileSheetOpen = false"
        />
      </div>
    </div>

    <!-- MOBILE BOTTOM TAB BAR -->
    <MobileBottomNav
      :active-section="activeSection"
      :bookmarks-count="bookmarkedIds.length"
      @select-section="handleSelectSection"
    />

    <!-- UNIFIED AUTH MODAL (독자 / 관리자 TOGGLE) -->
    <UnifiedAuthModal
      v-if="authModalOpen"
      :open="authModalOpen"
      :initial-role="authModalInitialRole"
      @close="authModalOpen = false"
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
