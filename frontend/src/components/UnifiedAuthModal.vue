<script setup>
import { onMounted, ref, watch } from "vue";
import { KeyRound, Loader2, Lock, Mail, Shield, User, UserPlus, X } from "lucide-vue-next";

const props = defineProps({
  open: { type: Boolean, required: true },
  initialRole: { type: String, default: "reader" }, // "reader" | "admin"
});

const emit = defineEmits(["close", "userAuthenticated", "adminAuthenticated"]);

// Unified role toggle: "reader" | "admin"
const authRole = ref(props.initialRole === "admin" ? "admin" : "reader");

// Reader sub-mode: "login" | "register"
const readerMode = ref("login");
const readerEmail = ref("");
const readerPassword = ref("");
const readerConfirmPassword = ref("");
const readerName = ref("");
const readerNickname = ref("");
const readerAgeGroup = ref("20s");
const readerGender = ref("UNSPECIFIED");

// Admin auth state
const isCheckingAdmin = ref(false);
const adminStatusLoaded = ref(false);
const adminNeedsSetup = ref(false);
const adminRequiresSetupToken = ref(false);
const adminEmail = ref("admin@newstoon.kr");
const adminPassword = ref("");
const adminConfirmPassword = ref("");
const adminSetupToken = ref("");

// Shared submission & error state
const isSubmitting = ref(false);
const errorMessage = ref("");

async function fetchAdminAuthStatus() {
  isCheckingAdmin.value = true;
  errorMessage.value = "";
  try {
    const res = await fetch("/api/admin/auth/status");
    const data = await res.json();
    if (res.ok) {
      adminNeedsSetup.value = Boolean(data.needsSetup);
      adminRequiresSetupToken.value = Boolean(data.requiresSetupToken);
      adminStatusLoaded.value = true;
    }
  } catch {
    errorMessage.value = "관리자 인증 상태를 확인하지 못했습니다.";
  } finally {
    isCheckingAdmin.value = false;
  }
}

watch(authRole, (nextRole) => {
  errorMessage.value = "";
  if (nextRole === "admin" && !adminStatusLoaded.value) {
    fetchAdminAuthStatus();
  }
});

onMounted(() => {
  if (props.open && authRole.value === "admin") {
    fetchAdminAuthStatus();
  }
});

function switchRole(role) {
  authRole.value = role;
  errorMessage.value = "";
}

function switchReaderMode(mode) {
  readerMode.value = mode;
  errorMessage.value = "";
}

async function handleReaderSubmit() {
  errorMessage.value = "";
  const trimmedEmail = readerEmail.value.trim();
  const trimmedPassword = readerPassword.value.trim();

  if (!trimmedEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
    errorMessage.value = "올바른 이메일 주소를 입력해 주세요.";
    return;
  }

  if (readerMode.value === "register") {
    if (readerName.value.trim().length < 2) {
      errorMessage.value = "이름은 2자 이상 입력해 주세요.";
      return;
    }
    if (trimmedPassword.length < 8) {
      errorMessage.value = "비밀번호는 8자 이상으로 설정해 주세요.";
      return;
    }
    if (trimmedPassword !== readerConfirmPassword.value.trim()) {
      errorMessage.value = "비밀번호 확인이 일치하지 않습니다.";
      return;
    }
  } else if (!trimmedPassword) {
    errorMessage.value = "비밀번호를 입력해 주세요.";
    return;
  }

  isSubmitting.value = true;
  try {
    const endpoint =
      readerMode.value === "register"
        ? "/api/user/auth/register"
        : "/api/user/auth/login";
    const body =
      readerMode.value === "register"
        ? {
            email: trimmedEmail,
            password: trimmedPassword,
            name: readerName.value.trim(),
            nickname: readerNickname.value.trim() || readerName.value.trim(),
            ageGroup: readerAgeGroup.value,
            gender: readerGender.value,
          }
        : {
            email: trimmedEmail,
            password: trimmedPassword,
          };

    const res = await fetch(endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
    const data = await res.json();

    if (!res.ok) {
      errorMessage.value = data.error || "요청을 처리하지 못했습니다.";
      return;
    }

    readerPassword.value = "";
    readerConfirmPassword.value = "";
    emit("userAuthenticated", {
      token: data.token,
      user: data.user,
      isNewAccount: readerMode.value === "register",
    });
  } catch {
    errorMessage.value = "서버와 연결되지 않았습니다. 잠시 후 다시 시도해 주세요.";
  } finally {
    isSubmitting.value = false;
  }
}

async function handleAdminSubmit() {
  errorMessage.value = "";
  const trimmedPw = adminPassword.value.trim();
  const trimmedSetupToken = adminSetupToken.value.trim();

  if (adminNeedsSetup.value) {
    if (adminRequiresSetupToken.value && !trimmedSetupToken) {
      errorMessage.value = "관리자 초기 설정 사전 인증 토큰을 입력해 주세요.";
      return;
    }
    if (trimmedPw.length < 8) {
      errorMessage.value = "최초 관리자 비밀번호는 8자 이상으로 설정해 주세요.";
      return;
    }
    if (trimmedPw !== adminConfirmPassword.value.trim()) {
      errorMessage.value = "비밀번호 확인이 일치하지 않습니다.";
      return;
    }
  } else if (!trimmedPw) {
    errorMessage.value = "관리자 비밀번호를 입력해 주세요.";
    return;
  }

  isSubmitting.value = true;
  try {
    const endpoint = adminNeedsSetup.value
      ? "/api/admin/auth/setup"
      : "/api/admin/auth/login";
    const headers = { "Content-Type": "application/json" };
    if (adminNeedsSetup.value && adminRequiresSetupToken.value) {
      headers["X-Admin-Setup-Token"] = trimmedSetupToken;
    }
    const res = await fetch(endpoint, {
      method: "POST",
      headers,
      body: JSON.stringify({
        adminEmail: adminEmail.value.trim(),
        password: trimmedPw,
      }),
    });
    const data = await res.json();

    if (!res.ok) {
      if (data.needsSetup) {
        adminNeedsSetup.value = true;
      }
      if (typeof data.requiresSetupToken === "boolean") {
        adminRequiresSetupToken.value = data.requiresSetupToken;
      }
      errorMessage.value = data.error || "관리자 인증에 실패했습니다.";
      return;
    }

    adminPassword.value = "";
    adminConfirmPassword.value = "";
    adminSetupToken.value = "";
    emit("adminAuthenticated", {
      token: data.token,
      adminEmail: data.adminEmail,
      wasInitialSetup: adminNeedsSetup.value,
    });
  } catch {
    errorMessage.value = "서버와 연결되지 않았습니다. 잠시 후 다시 시도해 주세요.";
  } finally {
    isSubmitting.value = false;
  }
}
</script>

<template>
  <div
    v-if="open"
    class="fixed inset-0 z-50 flex items-center justify-center p-4"
    role="dialog"
    aria-modal="true"
    aria-labelledby="unified-auth-title"
  >
    <button
      type="button"
      class="absolute inset-0 bg-black/55"
      aria-label="로그인 창 닫기"
      @click="emit('close')"
    />

    <div
      class="relative z-10 w-full max-w-md rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] shadow-xl overflow-hidden"
    >
      <!-- Header -->
      <div
        class="px-5 py-4 border-b border-[#E8E5DC] dark:border-[#2A2926] flex items-center justify-between"
      >
        <div class="flex items-center gap-2">
          <Shield
            v-if="authRole === 'admin'"
            :stroke-width="1.75"
            class="w-4 h-4 text-[#D9381E]"
          />
          <UserPlus
            v-else-if="readerMode === 'register'"
            :stroke-width="1.75"
            class="w-4 h-4 text-[#D9381E]"
          />
          <User v-else :stroke-width="1.75" class="w-4 h-4 text-[#D9381E]" />
          <h2
            id="unified-auth-title"
            class="font-editorial text-base font-extrabold text-[#171717] dark:text-[#EDEDEA]"
          >
            <template v-if="authRole === 'admin'">
              {{ adminNeedsSetup ? "관리자 최초 비밀번호 설정" : "관리자 로그인" }}
            </template>
            <template v-else>
              {{ readerMode === "register" ? "독자 회원가입" : "뉴스툰 로그인" }}
            </template>
          </h2>
        </div>
        <button
          type="button"
          class="text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA] p-1"
          aria-label="닫기"
          @click="emit('close')"
        >
          <X :stroke-width="1.75" class="w-4 h-4" />
        </button>
      </div>

      <!-- Primary Role Toggle (독자 / 관리자) -->
      <div class="px-5 pt-4">
        <div
          class="grid grid-cols-2 gap-1 p-1 rounded-md bg-[#EFECE4] dark:bg-[#23221F] border border-[#E2DFD6] dark:border-[#2E2D29]"
          role="tablist"
          aria-label="로그인 유형 선택"
        >
          <button
            type="button"
            role="tab"
            :aria-selected="authRole === 'reader'"
            :class="[
              'py-2 rounded text-xs font-bold flex items-center justify-center gap-1.5 transition-colors whitespace-nowrap',
              authRole === 'reader'
                ? 'bg-[#FFFFFF] dark:bg-[#171614] text-[#171717] dark:text-[#EDEDEA] shadow-xs'
                : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="switchRole('reader')"
          >
            <User :stroke-width="1.75" class="w-3.5 h-3.5" />
            <span>독자 로그인</span>
          </button>

          <button
            type="button"
            role="tab"
            :aria-selected="authRole === 'admin'"
            :class="[
              'py-2 rounded text-xs font-bold flex items-center justify-center gap-1.5 transition-colors whitespace-nowrap',
              authRole === 'admin'
                ? 'bg-[#FFFFFF] dark:bg-[#171614] text-[#171717] dark:text-[#EDEDEA] shadow-xs'
                : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="switchRole('admin')"
          >
            <Shield :stroke-width="1.75" class="w-3.5 h-3.5" />
            <span>관리자 로그인</span>
          </button>
        </div>
      </div>

      <!-- ========================================= -->
      <!-- READER FORM (LOGIN / REGISTER)            -->
      <!-- ========================================= -->
      <template v-if="authRole === 'reader'">
        <div class="px-5 pt-3 border-b border-[#E8E5DC] dark:border-[#2A2926] flex items-center gap-5">
          <button
            type="button"
            :class="[
              'relative pb-2.5 text-xs font-bold transition-colors',
              readerMode === 'login'
                ? 'text-[#171717] dark:text-[#EDEDEA]'
                : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="switchReaderMode('login')"
          >
            <span>기존 계정 로그인</span>
            <span
              v-if="readerMode === 'login'"
              class="absolute bottom-0 left-0 right-0 h-[2px] bg-[#D9381E]"
              aria-hidden="true"
            />
          </button>
          <button
            type="button"
            :class="[
              'relative pb-2.5 text-xs font-bold transition-colors',
              readerMode === 'register'
                ? 'text-[#171717] dark:text-[#EDEDEA]'
                : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="switchReaderMode('register')"
          >
            <span>신규 회원가입</span>
            <span
              v-if="readerMode === 'register'"
              class="absolute bottom-0 left-0 right-0 h-[2px] bg-[#D9381E]"
              aria-hidden="true"
            />
          </button>
        </div>

        <form class="p-5 space-y-3.5" @submit.prevent="handleReaderSubmit">
          <div v-if="readerMode === 'register'" class="grid grid-cols-2 gap-2.5">
            <div class="space-y-1">
              <label
                for="u-name-input"
                class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
              >
                이름
              </label>
              <input
                id="u-name-input"
                v-model="readerName"
                type="text"
                maxlength="30"
                placeholder="홍길동"
                class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
            <div class="space-y-1">
              <label
                for="u-nickname-input"
                class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
              >
                닉네임
              </label>
              <input
                id="u-nickname-input"
                v-model="readerNickname"
                type="text"
                maxlength="20"
                placeholder="댓글 표시 이름"
                class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
          </div>

          <div class="space-y-1">
            <label
              for="u-email-input"
              class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
            >
              이메일
            </label>
            <div class="relative flex items-center">
              <Mail
                :stroke-width="1.75"
                class="w-4 h-4 text-[#8E8C84] absolute left-3 pointer-events-none"
              />
              <input
                id="u-email-input"
                v-model="readerEmail"
                type="email"
                autocomplete="email"
                placeholder="reader@example.com"
                class="w-full pl-9 pr-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
          </div>

          <div class="space-y-1">
            <label
              for="u-pw-input"
              class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
            >
              {{ readerMode === "register" ? "비밀번호 (8자 이상)" : "비밀번호" }}
            </label>
            <div class="relative flex items-center">
              <KeyRound
                :stroke-width="1.75"
                class="w-4 h-4 text-[#8E8C84] absolute left-3 pointer-events-none"
              />
              <input
                id="u-pw-input"
                v-model="readerPassword"
                type="password"
                :autocomplete="readerMode === 'register' ? 'new-password' : 'current-password'"
                :placeholder="readerMode === 'register' ? '8자 이상 입력' : '비밀번호 입력'"
                class="w-full pl-9 pr-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
          </div>

          <template v-if="readerMode === 'register'">
            <div class="space-y-1">
              <label
                for="u-pw-confirm"
                class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
              >
                비밀번호 확인
              </label>
              <input
                id="u-pw-confirm"
                v-model="readerConfirmPassword"
                type="password"
                autocomplete="new-password"
                placeholder="비밀번호 한 번 더 입력"
                class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>

            <div class="grid grid-cols-2 gap-2.5">
              <div class="space-y-1">
                <label
                  for="u-age-select"
                  class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
                >
                  연령대 (선택)
                </label>
                <select
                  id="u-age-select"
                  v-model="readerAgeGroup"
                  class="w-full px-2.5 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs font-medium text-[#171717] dark:text-[#EDEDEA] focus:outline-none"
                >
                  <option value="UNSPECIFIED">선택 안 함</option>
                  <option value="10s">10대</option>
                  <option value="20s">20대</option>
                  <option value="30s">30대</option>
                  <option value="40s">40대</option>
                  <option value="50p">50대 이상</option>
                </select>
              </div>
              <div class="space-y-1">
                <label
                  for="u-gender-select"
                  class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
                >
                  성별 (선택)
                </label>
                <select
                  id="u-gender-select"
                  v-model="readerGender"
                  class="w-full px-2.5 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs font-medium text-[#171717] dark:text-[#EDEDEA] focus:outline-none"
                >
                  <option value="UNSPECIFIED">선택 안 함</option>
                  <option value="FEMALE">여성</option>
                  <option value="MALE">남성</option>
                </select>
              </div>
            </div>
          </template>

          <p v-if="errorMessage" class="text-xs font-semibold text-[#D9381E]">
            {{ errorMessage }}
          </p>

          <div class="pt-1 flex items-center justify-end gap-2">
            <button
              type="button"
              class="px-3.5 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
              @click="emit('close')"
            >
              취소
            </button>
            <button
              type="submit"
              :disabled="isSubmitting"
              class="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold hover:opacity-90 disabled:opacity-50 whitespace-nowrap"
            >
              <Loader2 v-if="isSubmitting" :stroke-width="1.75" class="w-3.5 h-3.5 animate-spin" />
              <span>{{ readerMode === "register" ? "회원가입 완료" : "독자 로그인" }}</span>
            </button>
          </div>
        </form>
      </template>

      <!-- ========================================= -->
      <!-- ADMIN FORM (LOGIN / FIRST-RUN SETUP)      -->
      <!-- ========================================= -->
      <template v-else>
        <div
          v-if="isCheckingAdmin"
          class="p-8 flex flex-col items-center gap-2.5 text-xs text-[#6E6C64] dark:text-[#8E8C84]"
        >
          <Loader2 :stroke-width="1.75" class="w-5 h-5 animate-spin text-[#D9381E]" />
          <span>관리자 인증 상태를 확인하고 있습니다...</span>
        </div>

        <form v-else class="p-5 space-y-4" @submit.prevent="handleAdminSubmit">
          <p class="text-xs text-[#575650] dark:text-[#A4A29A] leading-relaxed">
            <template v-if="adminNeedsSetup">
              아직 관리자 비밀번호가 등록되지 않았습니다. 지금 사용할 비밀번호를 설정하면
              서버에 암호화되어 저장되며, 로그인 후 <strong>관리자 콘솔</strong> 메뉴가 표시됩니다.
            </template>
            <template v-else>
              관리자 인증을 완료한 세션에서만 <strong>관리자 콘솔</strong>(배치 현황 · 신문별 통계 · 공지 · 회원 관리)이 표시됩니다.
            </template>
          </p>

          <div class="space-y-1">
            <label
              for="a-email-input"
              class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
            >
              관리자 이메일
            </label>
            <input
              id="a-email-input"
              v-model="adminEmail"
              type="email"
              autocomplete="username"
              placeholder="admin@newstoon.kr"
              class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
            />
          </div>

          <div class="space-y-1">
            <label
              for="a-pw-input"
              class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
            >
              {{ adminNeedsSetup ? "새 관리자 비밀번호 (8자 이상)" : "관리자 비밀번호" }}
            </label>
            <div class="relative flex items-center">
              <KeyRound
                :stroke-width="1.75"
                class="w-4 h-4 text-[#8E8C84] absolute left-3 pointer-events-none"
              />
              <input
                id="a-pw-input"
                v-model="adminPassword"
                type="password"
                :autocomplete="adminNeedsSetup ? 'new-password' : 'current-password'"
                :placeholder="adminNeedsSetup ? '8자 이상 비밀번호 입력' : '관리자 비밀번호 입력'"
                class="w-full pl-9 pr-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
          </div>

          <div v-if="adminNeedsSetup" class="space-y-1">
            <label
              for="a-pw-confirm"
              class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
            >
              비밀번호 확인
            </label>
            <div class="relative flex items-center">
              <Lock
                :stroke-width="1.75"
                class="w-4 h-4 text-[#8E8C84] absolute left-3 pointer-events-none"
              />
              <input
                id="a-pw-confirm"
                v-model="adminConfirmPassword"
                type="password"
                autocomplete="new-password"
                placeholder="비밀번호를 한 번 더 입력"
                class="w-full pl-9 pr-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
          </div>

          <div v-if="adminNeedsSetup && adminRequiresSetupToken" class="space-y-1">
            <label
              for="a-setup-token"
              class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]"
            >
              초기 설정 사전 인증 토큰
            </label>
            <div class="relative flex items-center">
              <Shield
                :stroke-width="1.75"
                class="w-4 h-4 text-[#8E8C84] absolute left-3 pointer-events-none"
              />
              <input
                id="a-setup-token"
                v-model="adminSetupToken"
                type="password"
                autocomplete="off"
                placeholder="서버 ADMIN_SETUP_TOKEN 입력"
                class="w-full pl-9 pr-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
              />
            </div>
          </div>

          <p v-if="errorMessage" class="text-xs font-semibold text-[#D9381E]">
            {{ errorMessage }}
          </p>

          <div class="pt-1 flex items-center justify-end gap-2">
            <button
              type="button"
              class="px-3.5 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
              @click="emit('close')"
            >
              취소
            </button>
            <button
              type="submit"
              :disabled="isSubmitting"
              class="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[#D9381E] text-white text-xs font-bold hover:opacity-90 disabled:opacity-50 whitespace-nowrap"
            >
              <Loader2 v-if="isSubmitting" :stroke-width="1.75" class="w-3.5 h-3.5 animate-spin" />
              <span>{{ adminNeedsSetup ? "비밀번호 설정 후 로그인" : "관리자 로그인" }}</span>
            </button>
          </div>
        </form>
      </template>
    </div>
  </div>
</template>
