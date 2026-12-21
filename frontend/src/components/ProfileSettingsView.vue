<script setup>
import { computed, onUnmounted, ref, watch } from "vue";
import {
  Bookmark,
  Check,
  Heart,
  KeyRound,
  Loader2,
  LogIn,
  LogOut,
  MessageSquare,
  Moon,
  ShieldAlert,
  SlidersHorizontal,
  Sun,
  User,
} from "lucide-vue-next";
import { CHARACTER_STYLES } from "../data/mockToons.js";
import { ageLabels } from "../profileAge.js";

const props = defineProps({
  user: { type: Object, default: null },
  userToken: { type: String, default: null },
  profileAge: { type: Object, required: true },
  settings: { type: Object, required: true },
  articles: { type: Array, default: () => [] },
  likedToons: { type: Array, default: () => [] },
  bookmarkedToons: { type: Array, default: () => [] },
  bookmarkStatus: { type: String, required: true },
  myComments: { type: Array, default: () => [] },
  isDark: { type: Boolean, required: true },
});

const emit = defineEmits([
  "expired", "passwordChanged",
  "retryBookmarks",
  "updateSettings",
  "toggleTheme",
  "openUserLogin",
  "userLogout",
  "userProfileUpdated",
  "userAccountDeleted",
  "openToonInReels",
  "showToast",
]);

const activeTab = ref(props.user ? "profile" : "reading");

const TABS = [
  { id: "profile", label: "개인정보 수정", icon: User },
  { id: "reading", label: "읽기 환경", icon: SlidersHorizontal },
  { id: "activity", label: "내 활동", icon: Bookmark },
  { id: "security", label: "비밀번호 · 계정", icon: KeyRound },
];
const demo = import.meta.env.NEWSTOON_DEMO === true;
const tabs = TABS;

const INTEREST_OPTIONS = [
  { key: "POLICY", label: "정책" },
  { key: "ECONOMY", label: "경제" },
  { key: demo ? "TECH" : "IT", label: "IT·과학" },
  { key: "SOCIETY", label: "사회" },
  { key: "GLOBAL", label: "글로벌" },
];

const age = props.profileAge.state;
const agePlaceholder = computed(() => {
  if (age.status === "loadError") return "조회 실패";
  if (age.status === "idle" || age.status === "loading") return "불러오는 중…";
  return null;
});

const GENDER_LABELS = {
  FEMALE: "여성",
  MALE: "남성",
  UNSPECIFIED: "미선택",
};

const VIEW_MODES = [
  { id: "reels", label: "한 컷씩" },
  { id: "grid", label: "4컷 판" },
];

// Personal Info Form State
const profileForm = ref({
  name: "",
  nickname: "",
  phone: "",
  bio: "",
  ageGroup: "UNSPECIFIED",
  gender: "UNSPECIFIED",
  preferredCategories: ["POLICY", "ECONOMY"],
  noticePushOptIn: true,
  marketingEmailOptIn: false,
});

const isSavingProfile = ref(false);
const profileError = ref("");
const profileSaved = ref(false);

// Password Change Form State
const currentPassword = ref("");
const newPassword = ref("");
const confirmNewPassword = ref("");
const isUpdatingPassword = ref(false);
const passwordError = ref("");
const passwordSuccess = ref("");

// Account Withdrawal State
const deleteConfirmOpen = ref(false);
const deletePassword = ref("");
const isDeletingAccount = ref(false);
const deleteError = ref("");

function syncProfileFormFromUser(u) {
  if (!u) return;
  profileForm.value = {
    name: u.name || "",
    nickname: u.nickname || "",
    phone: u.phone || "",
    bio: u.bio || "",
    ageGroup: u.ageGroup || "UNSPECIFIED",
    gender: u.gender || "UNSPECIFIED",
    preferredCategories: Array.isArray(u.preferredCategories)
      ? [...u.preferredCategories]
      : ["POLICY", "ECONOMY"],
    noticePushOptIn: Boolean(u.noticePushOptIn),
    marketingEmailOptIn: Boolean(u.marketingEmailOptIn),
  };
}

const details = ref(null);
const loading = ref(false);
const failed = ref(false);
const likedToons = computed(() => !details.value ? props.likedToons :
  props.articles.filter(t => details.value.likedIds.includes(t.id)));
const myComments = computed(() => details.value?.comments ?? props.myComments);
const lifecycle = new AbortController();
onUnmounted(() => lifecycle.abort());

async function request(path, init = {}) {
  const res = await fetch((demo ? "/api/user/" : "/api/users/me/") + path, {
    ...init,
    headers: { Authorization: "Bearer " + props.userToken, ...init.headers },
    signal: AbortSignal.any([lifecycle.signal, AbortSignal.timeout(15000)]),
    redirect: "error",
  });
  if (res.status === 401 && !demo) {
    emit("expired");
    throw new Error();
  }
  return res;
}

async function loadProfile() {
  if (!props.user) return;
  if (demo) return syncProfileFormFromUser(props.user);
  loading.value = true;
  failed.value = false;
  try {
    const res = await request("profile");
    if (!res.ok) throw new Error();
    details.value = await res.json();
    syncProfileFormFromUser(details.value);
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

watch(() => props.userToken, loadProfile, { immediate: true });

const userInitials = computed(() => {
  if (!props.user) return "G";
  const source = (props.user.nickname || props.user.name || "독자").trim();
  return source.slice(0, 2);
});

function toggleInterestCategory(catKey) {
  const list = profileForm.value.preferredCategories;
  if (list.includes(catKey)) {
    profileForm.value.preferredCategories = list.filter((k) => k !== catKey);
  } else {
    profileForm.value.preferredCategories = [...list, catKey];
  }
}

async function handleSaveProfile() {
  if (!props.user || !props.userToken) {
    emit("openUserLogin");
    return;
  }
  profileError.value = "";
  profileSaved.value = false;

  if (profileForm.value.name.trim().length < 2) {
    profileError.value = "이름은 2자 이상 입력해 주세요.";
    return;
  }
  if (profileForm.value.nickname.trim().length < 2) {
    profileError.value = "닉네임은 2자 이상 입력해 주세요.";
    return;
  }

  isSavingProfile.value = true;
  try {
    const changes = { ...profileForm.value };
    if (!demo) delete changes.ageGroup;
    const res = await request("profile", {
      method: "PATCH",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${props.userToken}`,
      },
      body: JSON.stringify(changes),
    });
    const data = await res.json();
    if (!res.ok) {
      profileError.value = data.message || data.error || "개인정보를 저장하지 못했습니다.";
      return;
    }
    if (!demo) {
      details.value = data;
      syncProfileFormFromUser(data);
    }
    emit("userProfileUpdated", demo ? data.user : { ...props.user, nickname: data.nickname });
    profileSaved.value = true;
    window.setTimeout(() => {
      profileSaved.value = false;
    }, 2000);
  } catch {
    profileError.value = "서버와 연결되지 않았습니다. 잠시 후 다시 시도해 주세요.";
  } finally {
    isSavingProfile.value = false;
  }
}

async function handleChangePassword() {
  if (!props.user || !props.userToken) return;
  passwordError.value = "";
  passwordSuccess.value = "";

  if (!currentPassword.value.trim()) {
    passwordError.value = "현재 비밀번호를 입력해 주세요.";
    return;
  }
  if (newPassword.value.trim().length < 8) {
    passwordError.value = "새 비밀번호는 8자 이상으로 입력해 주세요.";
    return;
  }
  if (newPassword.value !== confirmNewPassword.value) {
    passwordError.value = "새 비밀번호 확인이 일치하지 않습니다.";
    return;
  }

  isUpdatingPassword.value = true;
  try {
    const res = await request("password", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${props.userToken}`,
      },
      body: JSON.stringify({
        currentPassword: currentPassword.value,
        newPassword: newPassword.value,
      }),
    });
    const data = await res.json();
    if (!res.ok) {
      passwordError.value = data.message || data.error || "비밀번호 변경에 실패했습니다.";
      return;
    }
    currentPassword.value = "";
    newPassword.value = "";
    confirmNewPassword.value = "";
    if (!demo) return emit("passwordChanged");
    passwordSuccess.value = "비밀번호가 안전하게 변경되었습니다.";
    emit("showToast", "비밀번호를 변경했습니다.");
  } catch {
    passwordError.value = "서버와 연결되지 않았습니다.";
  } finally {
    isUpdatingPassword.value = false;
  }
}

async function handleDeleteAccount() {
  if (!props.user || !props.userToken) return;
  deleteError.value = "";
  if (!deletePassword.value.trim()) {
    deleteError.value = "회원 탈퇴를 진행하려면 비밀번호를 입력해 주세요.";
    return;
  }

  isDeletingAccount.value = true;
  try {
    const res = await request("account", {
      method: "DELETE",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${props.userToken}`,
      },
      body: JSON.stringify({ password: deletePassword.value }),
    });
    const data = await res.json();
    if (!res.ok) {
      deleteError.value = data.message || data.error || "회원 탈퇴 처리에 실패했습니다.";
      return;
    }
    deletePassword.value = "";
    deleteConfirmOpen.value = false;
    emit("userAccountDeleted");
  } catch {
    deleteError.value = "서버와 연결되지 않았습니다.";
  } finally {
    isDeletingAccount.value = false;
  }
}
</script>

<template>
  <div class="max-w-4xl mx-auto px-4 sm:px-6 py-6 pb-24 lg:pb-12 space-y-6">
    <!-- Page Masthead -->
    <div
      class="flex flex-wrap items-end justify-between gap-3 pb-3 border-b-2 border-[#171717] dark:border-[#EDEDEA]"
    >
      <div>
        <h1
          class="font-editorial text-xl sm:text-2xl font-extrabold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-2"
        >
          <User :stroke-width="1.75" class="w-5 h-5 text-[#D9381E]" />
          <span>마이페이지</span>
        </h1>
        <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84] mt-1">
          내 계정 정보, 관심 분야, 읽기 환경과 활동 내역을 관리합니다.
        </p>
      </div>

      <button
        v-if="user"
        type="button"
        class="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#D9381E] hover:border-[#D9381E] transition-colors whitespace-nowrap shrink-0"
        @click="emit('userLogout')"
      >
        <LogOut :stroke-width="1.75" class="w-3.5 h-3.5" />
        <span>로그아웃</span>
      </button>

      <button
        v-else
        type="button"
        class="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold hover:opacity-90 transition-opacity whitespace-nowrap shrink-0"
        @click="emit('openUserLogin')"
      >
        <LogIn :stroke-width="1.75" class="w-3.5 h-3.5" />
        <span>로그인 · 회원가입</span>
      </button>
    </div>

    <!-- Account Overview Card (Single-Elevation Hairline) -->
    <div
      class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
    >
      <div
        class="p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-[#E8E5DC] dark:border-[#2A2926]"
      >
        <div v-if="user" class="flex items-center gap-4 min-w-0">
          <div
            class="w-12 h-12 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] font-editorial font-extrabold text-base flex items-center justify-center shrink-0"
          >
            {{ userInitials }}
          </div>
          <div class="min-w-0 space-y-0.5">
            <div class="flex items-center gap-2 flex-wrap">
              <p class="font-editorial text-base font-bold text-[#171717] dark:text-[#EDEDEA]">
                {{ user.name || user.nickname }}
              </p>
              <span v-if="user.name" class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                ({{ user.nickname }})
              </span>
              <span class="text-[11px] font-semibold text-[#1F6E43] dark:text-[#5AB37D]">
                일반 독자
              </span>
            </div>
            <p class="font-mono-num text-xs text-[#6E6C64] dark:text-[#8E8C84] truncate">
              {{ user.email }}<span v-if="user.joinedAt"> · 가입일 {{ user.joinedAt }}</span>
            </p>
            <p v-if="user.bio" class="text-xs text-[#2E2D2A] dark:text-[#D7D5CE] pt-0.5">
              {{ user.bio }}
            </p>
          </div>
        </div>

        <div v-else class="space-y-1">
          <p class="font-editorial text-[15px] font-bold text-[#171717] dark:text-[#EDEDEA]">
            로그인하고 나만의 뉴스툰 계정을 관리해 보세요
          </p>
          <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">
            로그인하면 좋아요를 누른 기사와 저장한 기사를 다시 볼 수 있습니다.
          </p>
        </div>

        <div v-if="demo && user" class="text-xs text-[#6E6C64] dark:text-[#8E8C84] shrink-0 space-y-0.5 sm:text-right">
          <p>
            연령대
            <strong class="text-[#171717] dark:text-[#EDEDEA]">
              {{ ageLabels[user.ageGroup] || "미선택" }}
            </strong>
          </p>
          <p>
            성별
            <strong class="text-[#171717] dark:text-[#EDEDEA]">
              {{ GENDER_LABELS[user.gender] || "미선택" }}
            </strong>
          </p>
        </div>
      </div>

      <form
        v-if="!demo && user"
        class="flex flex-col gap-3 border-b border-[#E8E5DC] px-5 py-4 sm:flex-row sm:items-center sm:justify-between dark:border-[#2A2926]"
        @submit.prevent="profileAge.save"
      >
        <div class="space-y-1">
          <label for="reader-age" class="text-sm font-bold text-[#171717] dark:text-[#EDEDEA]">
            연령대 <span class="text-xs font-normal text-[#6E6C64] dark:text-[#A4A29A]">(선택)</span>
          </label>
          <p id="age-hint" class="text-xs leading-5 text-[#6E6C64] dark:text-[#A4A29A]">
            기사별 독자 통계에 사용합니다. ‘선택 안 함’으로 저장하면 연령대가 삭제됩니다.
          </p>
          <p v-if="age.status === 'loadError'" role="alert" class="text-xs text-[#B8321B] dark:text-[#FF9B89]">
            연령대를 불러오지 못했습니다.
          </p>
          <p v-else-if="age.status === 'saveError'" role="alert" class="text-xs text-[#B8321B] dark:text-[#FF9B89]">
            저장 결과를 확인하지 못했습니다. 다시 시도해 주세요.
          </p>
          <p v-else-if="age.status === 'saved'" role="status" class="text-xs font-semibold text-[#1F6E43] dark:text-[#5AB37D]">
            {{ age.saved === null ? "연령대 선택을 해제했습니다." : "연령대를 저장했습니다." }}
          </p>
        </div>
        <div class="flex shrink-0 items-center gap-2">
          <select
            id="reader-age"
            :value="agePlaceholder ? '' : age.draft ?? ''"
            aria-describedby="age-hint"
            :disabled="!!agePlaceholder || age.status === 'saving'"
            class="min-w-32 flex-1 rounded-md border border-[#DDD9CE] bg-[#FAF9F6] px-3 py-2 text-sm text-[#171717] disabled:opacity-60 dark:border-[#45433E] dark:bg-[#22211E] dark:text-[#EDEDEA]"
            @change="profileAge.select($event.target.value || null)"
          >
            <option value="">{{ agePlaceholder ?? "선택 안 함" }}</option>
            <option v-for="(label, key) in ageLabels" :key="key" :value="key">{{ label }}</option>
          </select>
          <button
            v-if="age.status === 'loadError'"
            type="button"
            class="rounded-md border border-current px-4 py-2 text-sm font-semibold"
            @click="profileAge.reload"
          >다시 불러오기</button>
          <button
            v-else
            type="submit"
            :disabled="!profileAge.canSave()"
            class="rounded-md bg-[#171717] px-4 py-2 text-sm font-semibold text-white hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-40 dark:bg-[#EDEDEA] dark:text-[#141413]"
          >
            {{ age.status === "saving" ? "저장 중…" : age.status === "saveError" ? "다시 저장" : "저장" }}
          </button>
        </div>
      </form>

      <!-- 3-Column Activity KPI Strip -->
      <div
        class="grid grid-cols-3 divide-x divide-[#E8E5DC] dark:divide-[#2A2926]"
      >
        <button
          type="button"
          class="p-4 text-left hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors"
          @click="activeTab = 'activity'"
        >
          <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">좋아요한 기사</p>
          <p class="font-mono-num text-xl font-extrabold text-[#171717] dark:text-[#EDEDEA] mt-1">
            {{ likedToons.length }}
          </p>
        </button>
        <button
          type="button"
          class="p-4 text-left hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors"
          @click="activeTab = 'activity'"
        >
          <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">저장한 기사</p>
          <p class="font-mono-num text-xl font-extrabold text-[#171717] dark:text-[#EDEDEA] mt-1">
            {{ bookmarkedToons.length }}
          </p>
        </button>
        <button
          type="button"
          class="p-4 text-left hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors"
          @click="activeTab = 'activity'"
        >
          <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">작성한 댓글</p>
          <p class="font-mono-num text-xl font-extrabold text-[#171717] dark:text-[#EDEDEA] mt-1">
            {{ myComments.length }}
          </p>
        </button>
      </div>
    </div>

    <!-- Underline Section Tabs -->
    <div
      class="border-b border-[#E2DFD6] dark:border-[#2A2926] flex items-center gap-6 overflow-x-auto no-scrollbar"
    >
      <button
        v-for="tab in tabs"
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
            activeTab === tab.id ? 'text-[#D9381E]' : 'text-[#8E8C84]',
          ]"
        />
        <span>{{ tab.label }}</span>
        <span
          v-if="activeTab === tab.id"
          class="absolute bottom-0 left-0 right-0 h-[2px] bg-[#D9381E]"
          aria-hidden="true"
        />
      </button>
    </div>

    <!-- ===================================== -->
    <!-- TAB 1: 개인정보 수정 (PROFILE EDIT)    -->
    <!-- ===================================== -->
    <p v-if="loading" role="status">회원 정보를 불러오는 중입니다.</p>
    <div v-else-if="failed" role="alert">
      회원 정보를 불러오지 못했습니다.
      <button type="button" class="underline" @click="loadProfile">다시 시도</button>
    </div>
    <section v-else-if="activeTab === 'profile'">
      <div
        v-if="!user"
        class="rounded-lg border border-dashed border-[#D5D2C8] dark:border-[#363530] bg-[#FFFFFF] dark:bg-[#1C1B19] p-10 text-center space-y-3"
      >
        <p class="font-editorial text-base font-bold text-[#171717] dark:text-[#EDEDEA]">
          개인정보 수정은 로그인 후 이용할 수 있습니다
        </p>
        <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">
          회원가입 또는 로그인하시면 이름, 닉네임, 연락처, 연령대·성별, 관심 분야를 저장할 수 있습니다.
        </p>
        <button
          type="button"
          class="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold"
          @click="emit('openUserLogin')"
        >
          <LogIn :stroke-width="1.75" class="w-3.5 h-3.5" />
          <span>로그인 · 회원가입</span>
        </button>
      </div>

      <form
        v-else
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] p-5 sm:p-6 space-y-5"
        @submit.prevent="handleSaveProfile"
      >
        <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div class="space-y-1">
            <label
              for="prof-name"
              class="block text-xs font-bold text-[#171717] dark:text-[#EDEDEA]"
            >
              이름
            </label>
            <input
              id="prof-name"
              v-model="profileForm.name"
              type="text"
              maxlength="30"
              class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm text-[#171717] dark:text-[#EDEDEA] focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none"
            />
          </div>

          <div class="space-y-1">
            <label
              for="prof-nickname"
              class="block text-xs font-bold text-[#171717] dark:text-[#EDEDEA]"
            >
              닉네임 (댓글 표시 이름)
            </label>
            <input
              id="prof-nickname"
              v-model="profileForm.nickname"
              type="text"
              maxlength="20"
              class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm text-[#171717] dark:text-[#EDEDEA] focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none"
            />
          </div>

          <div class="space-y-1">
            <label
              for="prof-email"
              class="block text-xs font-bold text-[#171717] dark:text-[#EDEDEA]"
            >
              이메일 계정 (변경 불가)
            </label>
            <input
              id="prof-email"
              :value="user.email"
              type="email"
              disabled
              class="w-full rounded-md border border-[#E8E5DC] dark:border-[#2A2926] bg-[#F2F0E9] dark:bg-[#171614] px-3 py-2 text-sm font-mono-num text-[#6E6C64] dark:text-[#8E8C84] cursor-not-allowed"
            />
          </div>

          <div class="space-y-1">
            <label
              for="prof-phone"
              class="block text-xs font-bold text-[#171717] dark:text-[#EDEDEA]"
            >
              휴대폰 번호 (선택)
            </label>
            <input
              id="prof-phone"
              v-model="profileForm.phone"
              type="tel"
              maxlength="20"
              placeholder="010-XXXX-XXXX"
              class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm font-mono-num text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none"
            />
          </div>

          <div v-if="demo" class="space-y-1">
            <label
              for="prof-age"
              class="block text-xs font-bold text-[#171717] dark:text-[#EDEDEA]"
            >
              연령대
            </label>
            <select
              id="prof-age"
              v-model="profileForm.ageGroup"
              class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none"
            >
              <option value="UNSPECIFIED">선택 안 함</option>
              <option v-for="(label, key) in ageLabels" :key="key" :value="key">{{ label }}</option>
            </select>
          </div>

          <div class="space-y-1">
            <label
              for="prof-gender"
              class="block text-xs font-bold text-[#171717] dark:text-[#EDEDEA]"
            >
              성별
            </label>
            <select
              id="prof-gender"
              v-model="profileForm.gender"
              class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none"
            >
              <option value="UNSPECIFIED">선택 안 함</option>
              <option value="FEMALE">여성</option>
              <option value="MALE">남성</option>
            </select>
          </div>
        </div>

        <div class="space-y-1">
          <div class="flex items-center justify-between">
            <label
              for="prof-bio"
              class="block text-xs font-bold text-[#171717] dark:text-[#EDEDEA]"
            >
              한 줄 소개
            </label>
            <span class="font-mono-num text-[11px] text-[#7A7870] dark:text-[#8E8C84]">
              {{ profileForm.bio.length }}/80
            </span>
          </div>
          <input
            id="prof-bio"
            v-model="profileForm.bio"
            type="text"
            maxlength="80"
            placeholder="관심 있는 정책이나 분야를 짧게 적어보세요"
            class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none"
          />
        </div>

        <!-- Preferred News Categories -->
        <div class="space-y-2 pt-3 border-t border-[#E8E5DC] dark:border-[#2A2926]">
          <p class="text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
            관심 뉴스 분야
          </p>
          <div class="flex flex-wrap gap-2">
            <button
              v-for="cat in INTEREST_OPTIONS"
              :key="cat.key"
              type="button"
              :class="[
                'px-3 py-1.5 rounded-md border text-xs font-semibold transition-colors whitespace-nowrap',
                profileForm.preferredCategories.includes(cat.key)
                  ? 'border-[#D9381E] bg-[#D9381E]/10 text-[#D9381E]'
                  : 'border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] text-[#575650] dark:text-[#A4A29A]',
              ]"
              @click="toggleInterestCategory(cat.key)"
            >
              {{ cat.label }}
            </button>
          </div>
        </div>

        <!-- Notification Preferences -->
        <div class="space-y-2.5 pt-3 border-t border-[#E8E5DC] dark:border-[#2A2926]">
          <p class="text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
            알림 수신 설정
          </p>
          <label class="flex items-center gap-2.5 text-xs text-[#2E2D2A] dark:text-[#D7D5CE] cursor-pointer">
            <input
              v-model="profileForm.noticePushOptIn"
              type="checkbox"
              class="rounded accent-[#D9381E]"
            />
            <span>조간(07:00) · 석간(18:00) 신규 4컷 발행 및 주요 공지 알림 받기</span>
          </label>
          <label class="flex items-center gap-2.5 text-xs text-[#2E2D2A] dark:text-[#D7D5CE] cursor-pointer">
            <input
              v-model="profileForm.marketingEmailOptIn"
              type="checkbox"
              class="rounded accent-[#D9381E]"
            />
            <span>주간 인기 4컷 브리핑 이메일 수신 동의 (선택)</span>
          </label>
        </div>

        <div class="pt-3 border-t border-[#E8E5DC] dark:border-[#2A2926] flex flex-wrap items-center justify-between gap-3">
          <div>
            <p v-if="profileError" class="text-xs font-semibold text-[#D9381E]">
              {{ profileError }}
            </p>
            <p
              v-else-if="profileSaved"
              class="text-xs font-semibold text-[#1F6E43] dark:text-[#5AB37D] flex items-center gap-1"
            >
              <Check :stroke-width="1.75" class="w-3.5 h-3.5" />
              <span>개인정보가 저장되었습니다.</span>
            </p>
          </div>

          <button
            type="submit"
            :disabled="isSavingProfile"
            class="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold hover:opacity-90 disabled:opacity-50 whitespace-nowrap"
          >
            <Loader2 v-if="isSavingProfile" :stroke-width="1.75" class="w-3.5 h-3.5 animate-spin" />
            <span>개인정보 저장</span>
          </button>
        </div>
      </form>
    </section>

    <!-- ===================================== -->
    <!-- TAB 2: 읽기 환경 (READING SETTINGS)    -->
    <!-- ===================================== -->
    <section v-else-if="activeTab === 'reading'">
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] p-5 sm:p-6 space-y-6"
      >
        <div class="space-y-2">
          <label class="block text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
            기본 선호 화풍
          </label>
          <p class="text-sm text-[var(--secondary)]">준비된 화풍이 있는 기사에 자동으로 적용돼요. 다른 기사는 원본으로 열려요.</p>
          <div class="grid grid-cols-2 sm:grid-cols-4 gap-2">
            <button
              v-for="preset in CHARACTER_STYLES"
              :key="preset.key"
              type="button"
              :class="[
                'rounded-md p-3 border text-left transition-colors',
                settings.preferredStyle === preset.key
                  ? 'border-[#D9381E] bg-[#D9381E]/5'
                  : 'border-[#E2DFD6] dark:border-[#2E2D29] bg-[#FAF9F6] dark:bg-[#201F1C]',
              ]"
              @click="emit('updateSettings', { preferredStyle: preset.key })"
            >
              <p class="text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
                {{ preset.displayName }}
              </p>
              <p class="text-[11px] text-[#6E6C64] dark:text-[#8E8C84] mt-0.5 line-clamp-1">
                {{ preset.subtitle }}
              </p>
            </button>
          </div>
        </div>

        <div
          class="grid grid-cols-1 sm:grid-cols-3 gap-4 pt-4 border-t border-[#E8E5DC] dark:border-[#2A2926]"
        >
          <div class="space-y-1.5">
            <p class="text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
              컷 자동 넘김 속도
            </p>
            <div class="flex gap-1.5">
              <button
                v-for="sec in [2.5, 3.5, 5.0]"
                :key="sec"
                type="button"
                :class="[
                  'flex-1 py-2 rounded-md text-xs font-mono-num font-bold border transition-colors',
                  settings.autoPlaySeconds === sec
                    ? 'border-[#171717] bg-[#171717] text-[#F6F5F0] dark:border-[#EDEDEA] dark:bg-[#EDEDEA] dark:text-[#141413]'
                    : 'border-[#DDD9CE] dark:border-[#32312C] text-[#575650] dark:text-[#A4A29A]',
                ]"
                @click="emit('updateSettings', { autoPlaySeconds: sec })"
              >
                {{ sec }}초
              </button>
            </div>
          </div>

          <div class="space-y-1.5">
            <p class="text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
              기본 보기 방식
            </p>
            <div class="flex gap-1.5">
              <button
                v-for="mode in VIEW_MODES"
                :key="mode.id"
                type="button"
                :class="[
                  'flex-1 py-2 rounded-md text-xs font-bold border transition-colors',
                  settings.defaultViewMode === mode.id
                    ? 'border-[#171717] bg-[#171717] text-[#F6F5F0] dark:border-[#EDEDEA] dark:bg-[#EDEDEA] dark:text-[#141413]'
                    : 'border-[#DDD9CE] dark:border-[#32312C] text-[#575650] dark:text-[#A4A29A]',
                ]"
                @click="emit('updateSettings', { defaultViewMode: mode.id })"
              >
                {{ mode.label }}
              </button>
            </div>
          </div>

          <div class="space-y-1.5">
            <p class="text-xs font-bold text-[#171717] dark:text-[#EDEDEA]">
              화면 밝기
            </p>
            <button
              type="button"
              class="w-full py-2 px-3 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] text-xs font-bold text-[#171717] dark:text-[#EDEDEA] flex items-center justify-center gap-2 hover:border-[#171717] transition-colors"
              @click="emit('toggleTheme')"
            >
              <template v-if="isDark">
                <Moon :stroke-width="1.75" class="w-3.5 h-3.5" />
                <span>야간 모드</span>
              </template>
              <template v-else>
                <Sun :stroke-width="1.75" class="w-3.5 h-3.5" />
                <span>라이트 모드</span>
              </template>
            </button>
          </div>
        </div>
        <div class="flex flex-wrap items-center justify-between gap-3 border-t border-[var(--line)] pt-4">
          <span class="text-sm font-semibold">대사 위치</span>
          <div class="flex gap-2">
            <button v-for="inside in [true, false]" :key="String(inside)" type="button"
              class="rounded-xl px-4 py-2 text-sm font-semibold bg-[var(--soft)] aria-pressed:bg-[var(--tint)] aria-pressed:text-[var(--blue)]"
              :aria-pressed="(settings.bubbles !== false) === inside" @click="emit('updateSettings', { bubbles: inside })">
              {{ inside ? '그림 안 말풍선' : '그림 아래' }}
            </button>
          </div>
        </div>
      </div>
    </section>

    <!-- ===================================== -->
    <!-- TAB 3: 내 활동 (MY ACTIVITY)           -->
    <!-- ===================================== -->
    <section v-else-if="activeTab === 'activity'" class="space-y-5">
      <!-- Saved & Liked Articles -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
      >
        <div class="px-5 py-3.5 border-b border-[#E8E5DC] dark:border-[#2A2926] flex items-center justify-between">
          <h2 class="font-editorial text-sm font-bold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-1.5">
            <Bookmark :stroke-width="1.75" class="w-4 h-4 text-[#D9381E]" />
            <span>저장한 4컷 기사</span>
          </h2>
          <span v-if="bookmarkStatus === 'ready'" class="font-mono-num text-xs text-[#6E6C64] dark:text-[#8E8C84]">
            {{ bookmarkedToons.length }}편
          </span>
        </div>
        <p v-if="bookmarkStatus === 'loading'" role="status" class="p-6 text-center text-xs">저장함을 불러오는 중입니다.</p>
        <div v-else-if="bookmarkStatus === 'error'" role="alert" class="p-6 text-center text-xs">
          저장함을 불러오지 못했습니다.
          <button type="button" class="underline" @click="emit('retryBookmarks')">다시 시도</button>
        </div>
        <div
          v-else-if="bookmarkedToons.length === 0"
          class="p-6 text-center text-xs text-[#6E6C64] dark:text-[#8E8C84]"
        >
          아직 저장한 기사가 없습니다.
        </div>
        <div v-else class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926]">
          <button
            v-for="toon in bookmarkedToons"
            :key="toon.id"
            type="button"
            class="w-full text-left px-5 py-3.5 hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors flex items-center justify-between gap-3"
            @click="emit('openToonInReels', toon.id)"
          >
            <div class="min-w-0">
              <p class="text-[11px] text-[#6E6C64] dark:text-[#8E8C84]">
                {{ toon.categoryLabel }} · {{ toon.sourceName }}
              </p>
              <p class="font-editorial text-sm font-bold text-[#171717] dark:text-[#EDEDEA] truncate mt-0.5">
                {{ toon.title }}
              </p>
            </div>
            <span class="text-xs font-semibold text-[#D9381E] shrink-0">보기</span>
          </button>
        </div>
      </div>

      <!-- Liked Articles -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
      >
        <div class="px-5 py-3.5 border-b border-[#E8E5DC] dark:border-[#2A2926] flex items-center justify-between">
          <h2 class="font-editorial text-sm font-bold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-1.5">
            <Heart :stroke-width="1.75" class="w-4 h-4 text-[#D9381E]" />
            <span>현재 피드에서 좋아요한 기사</span>
          </h2>
          <span class="font-mono-num text-xs text-[#6E6C64] dark:text-[#8E8C84]">
            {{ likedToons.length }}편
          </span>
        </div>
        <div
          v-if="likedToons.length === 0"
          class="p-6 text-center text-xs text-[#6E6C64] dark:text-[#8E8C84]"
        >
          현재 피드에서 좋아요를 누른 기사가 여기에 모입니다.
        </div>
        <div v-else class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926]">
          <button
            v-for="toon in likedToons"
            :key="toon.id"
            type="button"
            class="w-full text-left px-5 py-3.5 hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors flex items-center justify-between gap-3"
            @click="emit('openToonInReels', toon.id)"
          >
            <div class="min-w-0">
              <p class="text-[11px] text-[#6E6C64] dark:text-[#8E8C84]">
                {{ toon.categoryLabel }} · {{ toon.sourceName }}
              </p>
              <p class="font-editorial text-sm font-bold text-[#171717] dark:text-[#EDEDEA] truncate mt-0.5">
                {{ toon.title }}
              </p>
            </div>
            <span class="text-xs font-semibold text-[#D9381E] shrink-0">보기</span>
          </button>
        </div>
      </div>

      <!-- My Comments -->
      <div
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
      >
        <div class="px-5 py-3.5 border-b border-[#E8E5DC] dark:border-[#2A2926] flex items-center justify-between">
          <h2 class="font-editorial text-sm font-bold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-1.5">
            <MessageSquare :stroke-width="1.75" class="w-4 h-4 text-[#D9381E]" />
            <span>작성한 댓글</span>
          </h2>
          <span class="font-mono-num text-xs text-[#6E6C64] dark:text-[#8E8C84]">
            {{ myComments.length }}건
          </span>
        </div>
        <div
          v-if="myComments.length === 0"
          class="p-6 text-center text-xs text-[#6E6C64] dark:text-[#8E8C84]"
        >
          작성한 댓글이 없습니다.
        </div>
        <div v-else class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926]">
          <button
            v-for="item in myComments"
            :key="item.id"
            type="button"
            class="w-full text-left px-5 py-3.5 hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors space-y-1"
            @click="emit('openToonInReels', item.toonId)"
          >
            <div class="flex items-center justify-between gap-2 text-[11px] text-[#6E6C64] dark:text-[#8E8C84]">
              <span class="font-semibold truncate">{{ item.toonTitle }}</span>
              <span class="shrink-0">{{ item.createdAt }}</span>
            </div>
            <p class="text-[13px] text-[#171717] dark:text-[#EDEDEA]">
              {{ item.content }}
            </p>
          </button>
        </div>
      </div>
    </section>

    <!-- ===================================== -->
    <!-- TAB 4: 비밀번호 · 계정 (SECURITY)      -->
    <!-- ===================================== -->
    <section v-else-if="activeTab === 'security'" class="space-y-5">
      <div
        v-if="!user"
        class="rounded-lg border border-dashed border-[#D5D2C8] dark:border-[#363530] bg-[#FFFFFF] dark:bg-[#1C1B19] p-10 text-center space-y-3"
      >
        <p class="font-editorial text-base font-bold text-[#171717] dark:text-[#EDEDEA]">
          비밀번호 변경 및 계정 관리는 로그인 후 이용할 수 있습니다
        </p>
        <button
          type="button"
          class="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold"
          @click="emit('openUserLogin')"
        >
          <LogIn :stroke-width="1.75" class="w-3.5 h-3.5" />
          <span>로그인 · 회원가입</span>
        </button>
      </div>

      <template v-else>
        <!-- Password Change -->
        <form
          class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] p-5 sm:p-6 space-y-4"
          @submit.prevent="handleChangePassword"
        >
          <div class="pb-3 border-b border-[#E8E5DC] dark:border-[#2A2926]">
            <h2 class="font-editorial text-[15px] font-bold text-[#171717] dark:text-[#EDEDEA]">
              비밀번호 변경
            </h2>
            <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84] mt-0.5">
              보안을 위해 8자 이상의 안전한 비밀번호를 사용해 주세요.
            </p>
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div class="space-y-1">
              <label for="pw-cur" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
                현재 비밀번호
              </label>
              <input
                id="pw-cur"
                v-model="currentPassword"
                type="password"
                autocomplete="current-password"
                class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
            <div class="space-y-1">
              <label for="pw-new" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
                새 비밀번호 (8자 이상)
              </label>
              <input
                id="pw-new"
                v-model="newPassword"
                type="password"
                autocomplete="new-password"
                class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
            <div class="space-y-1">
              <label for="pw-conf" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
                새 비밀번호 확인
              </label>
              <input
                id="pw-conf"
                v-model="confirmNewPassword"
                type="password"
                autocomplete="new-password"
                class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
          </div>

          <div class="flex flex-wrap items-center justify-between gap-3 pt-1">
            <div>
              <p v-if="passwordError" class="text-xs font-semibold text-[#D9381E]">
                {{ passwordError }}
              </p>
              <p v-else-if="passwordSuccess" class="text-xs font-semibold text-[#1F6E43] dark:text-[#5AB37D]">
                {{ passwordSuccess }}
              </p>
            </div>
            <button
              type="submit"
              :disabled="isUpdatingPassword"
              class="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold hover:opacity-90 disabled:opacity-50 whitespace-nowrap"
            >
              <Loader2 v-if="isUpdatingPassword" :stroke-width="1.75" class="w-3.5 h-3.5 animate-spin" />
              <span>비밀번호 변경</span>
            </button>
          </div>
        </form>

        <!-- Account Deletion -->
        <div
          class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] p-5 sm:p-6 space-y-4"
        >
          <div class="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 class="font-editorial text-[15px] font-bold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-1.5">
                <ShieldAlert :stroke-width="1.75" class="w-4 h-4 text-[#D9381E]" />
                <span>회원 탈퇴</span>
              </h2>
              <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84] mt-0.5">
                탈퇴하면 내 프로필과 댓글, 좋아요, 저장 내역이 삭제됩니다. 되돌릴 수 없습니다.
              </p>
            </div>
            <button
              v-if="!deleteConfirmOpen"
              type="button"
              class="px-3.5 py-2 rounded-md border border-[#D9381E] text-[#D9381E] text-xs font-bold hover:bg-[#D9381E] hover:text-white transition-colors whitespace-nowrap"
              @click="deleteConfirmOpen = true"
            >
              회원 탈퇴 진행
            </button>
          </div>

          <form
            v-if="deleteConfirmOpen"
            class="pt-4 border-t border-[#E8E5DC] dark:border-[#2A2926] space-y-3"
            @submit.prevent="handleDeleteAccount"
          >
            <p class="text-xs font-semibold text-[#D9381E]">
              탈퇴 확인을 위해 현재 비밀번호를 입력해 주세요.
            </p>
            <div class="flex flex-col sm:flex-row gap-2">
              <input
                v-model="deletePassword"
                type="password"
                autocomplete="current-password"
                placeholder="현재 비밀번호 입력"
                class="flex-1 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#22211E] px-3 py-2 text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#D9381E]"
              />
              <div class="flex items-center gap-2">
                <button
                  type="button"
                  class="px-3.5 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
                  @click="
                    deleteConfirmOpen = false;
                    deletePassword = '';
                    deleteError = '';
                  "
                >
                  취소
                </button>
                <button
                  type="submit"
                  :disabled="isDeletingAccount"
                  class="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[#D9381E] text-white text-xs font-bold hover:opacity-90 disabled:opacity-50 whitespace-nowrap"
                >
                  <Loader2 v-if="isDeletingAccount" :stroke-width="1.75" class="w-3.5 h-3.5 animate-spin" />
                  <span>계정 영구 삭제</span>
                </button>
              </div>
            </div>
            <p v-if="deleteError" class="text-xs font-semibold text-[#D9381E]">
              {{ deleteError }}
            </p>
          </form>
        </div>
      </template>
    </section>
  </div>
</template>
