<script setup>
import { computed, onUnmounted, ref, watch } from "vue";
import {
  Bookmark,
  Check,
  KeyRound,
  Loader2,
  LogOut,
  SlidersHorizontal,
  User,
} from "lucide-vue-next";
import ReaderState from "./ReaderState.vue";
import { demo } from "../readerDemo.js";
import ReadingSettings from "./profile/ReadingSettings.vue";
import ProfileActivity from "./profile/ProfileActivity.vue";
import AccountSecurity from "./profile/AccountSecurity.vue";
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

const tabs = [
  { id: "profile", label: "개인정보 수정", icon: User },
  { id: "reading", label: "읽기 환경", icon: SlidersHorizontal },
  { id: "activity", label: "내 활동", icon: Bookmark },
  { id: "security", label: "비밀번호 · 계정", icon: KeyRound },
];
const accountBusy = ref(false);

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

async function request(path, method = "GET", body) {
  const headers = { Authorization: "Bearer " + props.userToken };
  if (body) headers["Content-Type"] = "application/json";
  const res = await fetch((demo ? "/api/user/" : "/api/users/me/") + path, {
    method, headers, body: JSON.stringify(body),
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
    const res = await request("profile", "PATCH", changes);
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

</script>

<template>
  <div class="reader-page profile">
    <header class="reader-heading">
      <div>
        <h1>마이페이지</h1>
        <p>뉴스툰을 내 취향에 맞게 설정해 보세요.</p>
      </div>
      <button v-if="user" class="reader-chip" @click="emit('userLogout')">
        <LogOut :size="16" /> 로그아웃
      </button>
    </header>

    <div v-if="user" class="reader-sheet overflow-hidden">
      <div
        class="p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-[var(--line)]"
      >
        <div class="flex items-center gap-4 min-w-0">
          <div
            class="w-12 h-12 rounded-xl bg-[#216fe4] text-white font-extrabold text-base flex items-center justify-center shrink-0"
          >
            {{ userInitials }}
          </div>
          <div class="min-w-0 space-y-0.5">
            <div class="flex items-center gap-2 flex-wrap">
              <p class="text-base font-bold text-[var(--ink)]">
                {{ user.name || user.nickname }}
              </p>
              <span v-if="user.name" class="text-sm text-[var(--secondary)]">
                ({{ user.nickname }})
              </span>
              <span class="text-[11px] font-semibold text-emerald-700 dark:text-emerald-300">
                일반 독자
              </span>
            </div>
            <p class="tabular-nums text-sm text-[var(--secondary)] truncate">
              {{ user.email }}<span v-if="user.joinedAt"> · 가입일 {{ user.joinedAt }}</span>
            </p>
            <p v-if="user.bio" class="text-sm text-[var(--secondary)] pt-0.5">
              {{ user.bio }}
            </p>
          </div>
        </div>
        <div v-if="demo" class="text-sm text-[var(--secondary)] shrink-0 space-y-0.5 sm:text-right">
          <p>
            연령대
            <strong class="text-[var(--ink)]">
              {{ ageLabels[user.ageGroup] || "미선택" }}
            </strong>
          </p>
          <p>
            성별
            <strong class="text-[var(--ink)]">
              {{ GENDER_LABELS[user.gender] || "미선택" }}
            </strong>
          </p>
        </div>
      </div>

      <form
        v-if="!demo"
        class="flex flex-col gap-3 border-b border-[var(--line)] px-5 py-4 sm:flex-row sm:items-center sm:justify-between"
        @submit.prevent="profileAge.save"
      >
        <div class="space-y-1">
          <label for="reader-age" class="text-sm font-bold text-[var(--ink)]">
            연령대 <span class="text-sm font-normal text-[var(--secondary)]">(선택)</span>
          </label>
          <p id="age-hint" class="text-sm leading-5 text-[var(--secondary)]">
            기사별 독자 통계에 사용합니다. ‘선택 안 함’으로 저장하면 연령대가 삭제됩니다.
          </p>
          <p v-if="age.status === 'loadError'" role="alert" class="text-sm text-[var(--danger)]">
            연령대를 불러오지 못했습니다.
          </p>
          <p v-else-if="age.status === 'saveError'" role="alert" class="text-sm text-[var(--danger)]">
            저장 결과를 확인하지 못했습니다. 다시 시도해 주세요.
          </p>
          <p v-else-if="age.status === 'saved'" role="status" class="text-sm font-semibold text-emerald-700 dark:text-emerald-300">
            {{ age.saved === null ? "연령대 선택을 해제했습니다." : "연령대를 저장했습니다." }}
          </p>
        </div>
        <div class="flex shrink-0 items-center gap-2">
          <select
            id="reader-age"
            :value="agePlaceholder ? '' : age.draft ?? ''"
            aria-describedby="age-hint"
            :disabled="!!agePlaceholder || age.status === 'saving'"
            class="min-w-32 flex-1 rounded-xl border border-[var(--line)] bg-[var(--soft)] px-3 py-2 text-sm text-[var(--ink)] disabled:opacity-60"
            @change="profileAge.select($event.target.value || null)"
          >
            <option value="">{{ agePlaceholder ?? "선택 안 함" }}</option>
            <option v-for="(label, key) in ageLabels" :key="key" :value="key">{{ label }}</option>
          </select>
          <button
            v-if="age.status === 'loadError'"
            type="button"
            class="rounded-xl border border-current px-4 py-2 text-sm font-semibold"
            @click="profileAge.reload"
          >다시 불러오기</button>
          <button
            v-else
            type="submit"
            :disabled="!profileAge.canSave()"
            class="rounded-xl bg-[#216fe4] px-4 py-2 text-sm font-semibold text-white hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-40"
          >
            {{ age.status === "saving" ? "저장 중…" : age.status === "saveError" ? "다시 저장" : "저장" }}
          </button>
        </div>
      </form>

      <div
        class="grid grid-cols-3 divide-x divide-[var(--line)]"
      >
        <button
          type="button"
          class="py-4 px-2 sm:px-4 text-center hover:bg-[var(--soft)] transition-colors"
          @click="activeTab = 'activity'"
        >
          <p class="text-sm text-[var(--secondary)]">좋아요</p>
          <p class="tabular-nums text-xl font-extrabold text-[var(--ink)] mt-1">
            {{ likedToons.length }}
          </p>
        </button>
        <button
          type="button"
          class="py-4 px-2 sm:px-4 text-center hover:bg-[var(--soft)] transition-colors"
          @click="activeTab = 'activity'"
        >
          <p class="text-sm text-[var(--secondary)]">저장한 기사</p>
          <p class="tabular-nums text-xl font-extrabold text-[var(--ink)] mt-1">
            {{ bookmarkedToons.length }}
          </p>
        </button>
        <button
          type="button"
          class="py-4 px-2 sm:px-4 text-center hover:bg-[var(--soft)] transition-colors"
          @click="activeTab = 'activity'"
        >
          <p class="text-sm text-[var(--secondary)]">작성한 댓글</p>
          <p class="tabular-nums text-xl font-extrabold text-[var(--ink)] mt-1">
            {{ myComments.length }}
          </p>
        </button>
      </div>
    </div>

    <nav class="settings-tabs" aria-label="마이페이지 메뉴">
      <button v-for="tab in tabs" :key="tab.id" :disabled="accountBusy" :aria-pressed="activeTab === tab.id" @click="activeTab = tab.id">
        <component :is="tab.icon" :size="18" />
        <span>{{ tab.label }}</span>
      </button>
    </nav>
    <ReaderState v-if="loading" busy title="회원 정보를 불러오고 있어요" />
    <ReaderState v-else-if="failed" error title="회원 정보를 불러오지 못했어요" action="다시 시도" @action="loadProfile" />
    <ReaderState v-else-if="!user && activeTab !== 'reading'" :icon="User" title="로그인이 필요해요"
      description="로그인하면 내 정보와 계정을 관리하고 저장한 기사와 활동 내역을 볼 수 있어요."
      action="로그인 · 회원가입" @action="emit('openUserLogin')" />
    <section v-else-if="activeTab === 'profile'">
      <form
        class="reader-sheet p-5 sm:p-6 space-y-5"
        @submit.prevent="handleSaveProfile"
      >
        <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div class="space-y-1">
            <label
              for="prof-name"
              class="block text-sm font-bold text-[var(--ink)]"
            >
              이름
            </label>
            <input
              id="prof-name"
              v-model="profileForm.name"
              type="text"
              maxlength="30"
              class="field"
            />
          </div>

          <div class="space-y-1">
            <label
              for="prof-nickname"
              class="block text-sm font-bold text-[var(--ink)]"
            >
              닉네임 (댓글 표시 이름)
            </label>
            <input
              id="prof-nickname"
              v-model="profileForm.nickname"
              type="text"
              maxlength="20"
              class="field"
            />
          </div>

          <div class="space-y-1">
            <label
              for="prof-email"
              class="block text-sm font-bold text-[var(--ink)]"
            >
              이메일 계정 (변경 불가)
            </label>
            <input
              id="prof-email"
              :value="user.email"
              type="email"
              disabled
              class="field tabular-nums cursor-not-allowed"
            />
          </div>

          <div class="space-y-1">
            <label
              for="prof-phone"
              class="block text-sm font-bold text-[var(--ink)]"
            >
              휴대폰 번호 (선택)
            </label>
            <input
              id="prof-phone"
              v-model="profileForm.phone"
              type="tel"
              maxlength="20"
              placeholder="010-XXXX-XXXX"
              class="field tabular-nums placeholder:text-[var(--muted)]"
            />
          </div>

          <div v-if="demo" class="space-y-1">
            <label
              for="prof-age"
              class="block text-sm font-bold text-[var(--ink)]"
            >
              연령대
            </label>
            <select
              id="prof-age"
              v-model="profileForm.ageGroup"
              class="field"
            >
              <option value="UNSPECIFIED">선택 안 함</option>
              <option v-for="(label, key) in ageLabels" :key="key" :value="key">{{ label }}</option>
            </select>
          </div>

          <div class="space-y-1">
            <label
              for="prof-gender"
              class="block text-sm font-bold text-[var(--ink)]"
            >
              성별
            </label>
            <select
              id="prof-gender"
              v-model="profileForm.gender"
              class="field"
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
              class="block text-sm font-bold text-[var(--ink)]"
            >
              한 줄 소개
            </label>
            <span class="tabular-nums text-[11px] text-[var(--muted)]">
              {{ profileForm.bio.length }}/80
            </span>
          </div>
          <input
            id="prof-bio"
            v-model="profileForm.bio"
            type="text"
            maxlength="80"
            placeholder="관심 있는 정책이나 분야를 짧게 적어보세요"
            class="field placeholder:text-[var(--muted)]"
          />
        </div>

        <!-- Preferred News Categories -->
        <div class="space-y-2 pt-3 border-t border-[var(--line)]">
          <p class="text-sm font-bold text-[var(--ink)]">
            관심 뉴스 분야
          </p>
          <div class="flex flex-wrap gap-2">
            <button
              v-for="cat in INTEREST_OPTIONS"
              :key="cat.key"
              type="button"
              :class="[
                'px-3 py-1.5 rounded-xl border text-sm font-semibold transition-colors whitespace-nowrap',
                profileForm.preferredCategories.includes(cat.key)
                  ? 'border-[var(--blue)] bg-[var(--tint)] text-[var(--blue)]'
                  : 'border-[var(--line)] bg-[var(--soft)] text-[var(--secondary)]',
              ]"
              @click="toggleInterestCategory(cat.key)"
            >
              {{ cat.label }}
            </button>
          </div>
        </div>

        <!-- Notification Preferences -->
        <div class="space-y-2.5 pt-3 border-t border-[var(--line)]">
          <p class="text-sm font-bold text-[var(--ink)]">
            알림 수신 설정
          </p>
          <label class="flex items-center gap-2.5 text-sm text-[var(--secondary)] cursor-pointer">
            <input
              v-model="profileForm.noticePushOptIn"
              type="checkbox"
              class="rounded accent-[var(--blue)]"
            />
            <span>조간(07:00) · 석간(18:00) 신규 4컷 발행 및 주요 공지 알림 받기</span>
          </label>
          <label class="flex items-center gap-2.5 text-sm text-[var(--secondary)] cursor-pointer">
            <input
              v-model="profileForm.marketingEmailOptIn"
              type="checkbox"
              class="rounded accent-[var(--blue)]"
            />
            <span>주간 인기 4컷 브리핑 이메일 수신 동의 (선택)</span>
          </label>
        </div>

        <div class="pt-3 border-t border-[var(--line)] flex flex-wrap items-center justify-between gap-3">
          <div>
            <p v-if="profileError" class="text-sm font-semibold text-[var(--danger)]">
              {{ profileError }}
            </p>
            <p
              v-else-if="profileSaved"
              class="text-sm font-semibold text-emerald-700 dark:text-emerald-300 flex items-center gap-1"
            >
              <Check :stroke-width="1.75" class="w-3.5 h-3.5" />
              <span>개인정보가 저장되었습니다.</span>
            </p>
          </div>

          <button
            type="submit"
            :disabled="isSavingProfile"
            class="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#216fe4] text-white text-sm font-bold hover:opacity-90 disabled:opacity-50 whitespace-nowrap"
          >
            <Loader2 v-if="isSavingProfile" :stroke-width="1.75" class="w-3.5 h-3.5 animate-spin" />
            <span>개인정보 저장</span>
          </button>
        </div>
      </form>
    </section>

    <ReadingSettings v-else-if="activeTab === 'reading'" :settings="settings" :is-dark="isDark"
      @update-settings="emit('updateSettings', $event)" @toggle-theme="emit('toggleTheme')" />

    <ProfileActivity v-else-if="activeTab === 'activity'" :bookmark-status="bookmarkStatus"
      :bookmarked-toons="bookmarkedToons" :liked-toons="likedToons" :my-comments="myComments"
      @retry-bookmarks="emit('retryBookmarks')" @open-toon-in-reels="emit('openToonInReels', $event)" />

    <AccountSecurity v-else-if="activeTab === 'security'" :request="request" @busy="accountBusy = $event"
      @password-changed="emit('passwordChanged')" @user-account-deleted="emit('userAccountDeleted')"
      @show-toast="emit('showToast', $event)" />
  </div>
</template>

<style scoped>
.settings-tabs { display: grid; grid-template-columns: repeat(4, 1fr); gap: 4px; background: var(--paper); border-radius: 18px; padding: 5px; box-shadow: var(--shadow); }
.settings-tabs button { display: flex; align-items: center; justify-content: center; gap: 7px; font-weight: 630; font-size: 15px; padding: 12px 0; border-radius: 14px; color: var(--secondary); }
.settings-tabs button:hover { background: var(--soft); }
.settings-tabs button[aria-pressed=true] { color: var(--blue); background: var(--tint); }
.profile :deep(.field) { width: 100%; font-size: 15px; padding: 12px 14px; border-radius: 13px; background: var(--soft); color: var(--ink); }
.profile :deep(:is(input, select):focus-visible) { outline: 2px solid var(--blue); outline-offset: 1px; }
.field:disabled { color: var(--muted); }
.profile :deep(button[type=submit]) { min-height: 42px; }
@media (max-width: 600px) {
  .settings-tabs button { font-size: clamp(12px, 3.2vw, 14px); flex-direction: column; gap: 5px; letter-spacing: -.04em; padding-block: 10px; }
  .profile :deep(.field) { font-size: 16px; }
}
</style>
