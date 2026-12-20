<script setup>
import { ref } from "vue";
import { signupProblem, validReaderSession } from "../readerSession.js";
import { adminApi } from "../admin/api.js";
import { KeyRound, Loader2, Lock, Mail, Shield, User, UserPlus, X } from "lucide-vue-next";

const props = defineProps({
  open: { type: Boolean, required: true },
  initialRole: { type: String, default: "reader" }, // "reader" | "admin"
});

const emit = defineEmits(["close", "userAuthenticated", "adminAuthenticated"]);

// Unified role toggle: "reader" | "admin"
const authRole = ref(props.initialRole === "admin" ? "admin" : "reader");

const demo = import.meta.env.NEWSTOON_DEMO === true;
// Reader sub-mode: "login" | "register"
const readerMode = ref("login");
const readerEmail = ref("");
const readerPassword = ref("");
const readerConfirmPassword = ref("");
const readerName = ref("");
const readerNickname = ref("");
const readerAgeGroup = ref("UNSPECIFIED");
const readerGender = ref("UNSPECIFIED");

// Admin auth state
const adminEmail = ref("");
const adminPassword = ref("");

// Shared submission & error state
const isSubmitting = ref(false);
const errorMessage = ref("");

function switchRole(role) {
  if (isSubmitting.value) return;
  authRole.value = role;
  errorMessage.value = "";
}

function switchReaderMode(mode) {
  if (isSubmitting.value) return;
  readerMode.value = mode;
  errorMessage.value = "";
}

async function handleReaderSubmit() {
  if (isSubmitting.value) return;
  errorMessage.value = "";
  const trimmedEmail = readerEmail.value.trim();
  const trimmedPassword = readerPassword.value.trim();

  if (!trimmedEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
    errorMessage.value = "올바른 이메일 주소를 입력해 주세요.";
    return;
  }

  if (readerMode.value === "register") {
    if (!demo) {
      errorMessage.value = signupProblem(readerNickname.value, readerPassword.value, readerConfirmPassword.value);
      if (errorMessage.value) return;
    }
    if (demo && readerName.value.trim().length < 2) {
      errorMessage.value = "이름은 2자 이상 입력해 주세요.";
      return;
    }
    if (trimmedPassword.length < 8) {
      errorMessage.value = "비밀번호는 8자 이상으로 설정해 주세요.";
      return;
    }
    if (readerPassword.value !== readerConfirmPassword.value) {
      errorMessage.value = "비밀번호 확인이 일치하지 않습니다.";
      return;
    }
  } else if (!trimmedPassword) {
    errorMessage.value = "비밀번호를 입력해 주세요.";
    return;
  }

  isSubmitting.value = true;
  try {
    const register = readerMode.value === "register";
    const credentials = { email: trimmedEmail, password: demo ? trimmedPassword : readerPassword.value };
    const nickname = readerNickname.value.trim();
    async function submit(endpoint, body) {
      const res = await fetch(endpoint, {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body), signal: AbortSignal.timeout(15000), redirect: "error",
      });
      const data = await res.json();
      if (res.ok) return data;
      errorMessage.value = data.message || data.error || "요청을 처리하지 못했습니다.";
      return null;
    }

    let data;
    if (demo) {
      data = register
        ? await submit("/api/user/auth/register", {
            ...credentials, name: readerName.value.trim(), nickname: nickname || readerName.value.trim(),
            ageGroup: readerAgeGroup.value, gender: readerGender.value,
          })
        : await submit("/api/user/auth/login", credentials);
    } else {
      if (register) {
        if (!await submit("/api/auth/signup", { ...credentials, nickname })) return;
        readerMode.value = "login";
      }
      data = await submit("/api/auth/login", credentials);
    }
    if (!data) return;
    if (!demo && !validReaderSession(data)) {
      errorMessage.value = "로그인 정보를 확인할 수 없습니다. 다시 시도해 주세요.";
      return;
    }
    readerPassword.value = "";
    readerConfirmPassword.value = "";
    emit("userAuthenticated", {
      token: demo ? data.token : data.accessToken, user: data.user, isNewAccount: register, expiresIn: data.expiresIn,
    });
  } catch {
    errorMessage.value = "서버와 연결되지 않았습니다. 잠시 후 다시 시도해 주세요.";
  } finally {
    isSubmitting.value = false;
  }
}

async function handleAdminSubmit() {
  if (isSubmitting.value) return;
  isSubmitting.value = true;
  errorMessage.value = "";
  try {
    const data = await adminApi("/api/admin/auth/login", {
      email: adminEmail.value.trim(), password: adminPassword.value,
    });
    emit("adminAuthenticated", data);
  } catch (error) {
    errorMessage.value = error.message;
  } finally {
    adminPassword.value = "";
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
              관리자 로그인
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

        <form class="p-5 space-y-3.5" novalidate @submit.prevent="handleReaderSubmit">
          <p v-if="demo" class="text-xs">예시 전용 계정입니다. 실제 기사 저장은 일반 실행에서 이용해 주세요.</p>
          <div v-if="readerMode === 'register'" :class="demo ? 'grid grid-cols-2 gap-2.5' : ''">
            <div v-if="demo" class="space-y-1">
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
                :required="!demo"
                minlength="2"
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

            <div v-if="demo" class="grid grid-cols-2 gap-2.5">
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
      <!-- ADMIN LOGIN -->
      <!-- ========================================= -->
      <template v-else>
        <form class="p-5 space-y-4" @submit.prevent="handleAdminSubmit">
          <p class="text-xs text-[#575650] dark:text-[#A4A29A] leading-relaxed">
            관리자 권한이 있는 뉴스툰 계정으로 로그인해 주세요.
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
              type="email" required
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
              관리자 비밀번호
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
                autocomplete="current-password" required placeholder="관리자 비밀번호 입력"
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
              <span>관리자 로그인</span>
            </button>
          </div>
        </form>
      </template>
    </div>
  </div>
</template>
