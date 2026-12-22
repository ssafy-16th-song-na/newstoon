<script setup>
import { computed, onMounted, ref } from "vue";
import { signupProblem, validReaderSession } from "../readerSession.js";
import { adminApi } from "../admin/api.js";
import { Eye, EyeOff, Loader2, ShieldCheck, User, UserPlus, X } from "lucide-vue-next";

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
const dialog = ref(null);
const title = ref(null);
const reveal = ref(false);
const admin = computed(() => authRole.value === "admin");
const joining = computed(() => !admin.value && readerMode.value === "register");
const heading = computed(() => admin.value ? "관리자 로그인" : joining.value ? "독자 회원가입" : "뉴스툰 로그인");
onMounted(() => {
  dialog.value?.showModal();
  title.value?.focus({ preventScroll: true });
});

const isSubmitting = ref(false);
function close() {
  if (!isSubmitting.value) emit("close");
}
const errorMessage = ref("");

function switchRole(role) {
  if (isSubmitting.value) return;
  authRole.value = role;
  reveal.value = false;
  errorMessage.value = "";
}

function switchReaderMode(mode) {
  if (isSubmitting.value) return;
  readerMode.value = mode;
  reveal.value = false;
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
  <dialog v-if="open" ref="dialog" aria-labelledby="unified-auth-title" class="auth scrollbar-thin"
    @cancel.prevent="close" @click.self="close">
    <div class="inner">
      <header>
        <span class="badge"><component :is="admin ? ShieldCheck : joining ? UserPlus : User" :size="23" /></span>
        <h2 id="unified-auth-title" ref="title" tabindex="-1">{{ heading }}</h2>
        <button type="button" class="round-action" aria-label="로그인 창 닫기" :disabled="isSubmitting" @click="close"><X /></button>
      </header>
      <div class="roles" role="group" aria-label="로그인 유형 선택">
        <button v-for="role in ['reader', 'admin']" :key="role" type="button" :aria-pressed="role === authRole"
          :disabled="isSubmitting" @click="switchRole(role)">{{ role === "reader" ? "독자" : "관리자" }}</button>
      </div>

      <form :key="authRole" :novalidate="!admin" :aria-busy="isSubmitting"
        @submit.prevent="admin ? handleAdminSubmit() : handleReaderSubmit()">
        <p v-if="admin">관리자 권한이 있는 뉴스툰 계정으로 로그인해 주세요.</p>
        <p v-else-if="demo">예시 전용 계정입니다. 실제 기사 저장은 일반 실행에서 이용해 주세요.</p>
        <template v-if="joining">
          <label v-if="demo">이름
            <input id="u-name-input" v-model="readerName" maxlength="30" autocomplete="name" placeholder="이름 입력" />
          </label>
          <label>닉네임
            <input id="u-nickname-input" v-model="readerNickname" maxlength="20" minlength="2" :required="!demo"
              autocomplete="nickname" placeholder="댓글에 표시할 이름" />
          </label>
        </template>
        <label>{{ admin ? "관리자 이메일" : "이메일" }}
          <input v-if="admin" id="a-email-input" v-model="adminEmail" type="email" autocomplete="username" required
            placeholder="admin@newstoon.kr" />
          <input v-else id="u-email-input" v-model="readerEmail" type="email" autocomplete="email" required
            placeholder="reader@example.com" />
        </label>
        <div>
          <label :for="admin ? 'a-pw-input' : 'u-pw-input'">{{ admin ? '관리자 비밀번호' : '비밀번호' }}</label>
          <div class="password">
            <input v-if="admin" id="a-pw-input" v-model="adminPassword" :type="reveal ? 'text' : 'password'"
              required autocomplete="current-password" placeholder="관리자 비밀번호 입력" />
            <input v-else id="u-pw-input" v-model="readerPassword" :type="reveal ? 'text' : 'password'"
              required :autocomplete="joining ? 'new-password' : 'current-password'" :placeholder="joining ? '8자 이상 입력' : '비밀번호 입력'" />
            <button type="button" class="round-action" :aria-label="reveal ? '비밀번호 숨기기' : '비밀번호 보기'"
              @click="reveal = !reveal"><component :is="reveal ? EyeOff : Eye" /></button>
          </div>
        </div>
        <template v-if="joining">
          <label>비밀번호 확인
            <input id="u-pw-confirm" v-model="readerConfirmPassword" type="password"
              autocomplete="new-password" placeholder="비밀번호 한 번 더 입력" />
          </label>
          <div v-if="demo" class="extra">
            <label>연령대 (선택)
              <select id="u-age-select" v-model="readerAgeGroup">
                <option value="UNSPECIFIED">선택 안 함</option>
                <option value="10s">10대</option><option value="20s">20대</option>
                <option value="30s">30대</option><option value="40s">40대</option>
                <option value="50p">50대 이상</option>
              </select>
            </label>
            <label>성별 (선택)
              <select id="u-gender-select" v-model="readerGender">
                <option value="UNSPECIFIED">선택 안 함</option>
                <option value="FEMALE">여성</option><option value="MALE">남성</option>
              </select>
            </label>
          </div>
        </template>
        <p v-if="errorMessage" role="alert">{{ errorMessage }}</p>
        <button type="submit" class="action-blue" :disabled="isSubmitting">
          <Loader2 v-if="isSubmitting" :size="18" class="animate-spin" />
          {{ admin ? "관리자 로그인" : joining ? "회원가입 완료" : "독자 로그인" }}
        </button>
        <button v-if="!admin" type="button" class="switch-mode" :disabled="isSubmitting"
          @click="switchReaderMode(joining ? 'login' : 'register')">{{ joining ? "기존 계정 로그인" : "신규 회원가입" }}</button>
      </form>
    </div>
  </dialog>
</template>

<style scoped>
.auth { margin: auto; width: min(calc(100% - 32px), 424px); max-height: calc(100dvh - 36px); padding: 0; border: 0;
  background: var(--paper); color: var(--ink); border-radius: 24px; box-shadow: 0 16px 65px #10244426; }
.auth::backdrop { background: #0c203972; backdrop-filter: blur(4px); }
.inner { padding: clamp(20px, 5vw, 30px); }
header { display: flex; align-items: center; gap: 12px; margin-bottom: 24px; }
header button { margin-right: -8px; }
h2 { outline: none; flex: 1; font-size: 22px; font-weight: 760; letter-spacing: -.04em; }
.badge { display: grid; place-items: center; width: 44px; height: 44px; border-radius: 15px; color: var(--blue); background: var(--tint); }
.roles, .extra { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; }
.roles { gap: 4px; padding: 4px; border-radius: 14px; background: var(--soft); }
.roles button { min-height: 40px; border-radius: 11px; font-size: 15px; font-weight: 650; color: var(--secondary); }
.roles [aria-pressed=true] { color: var(--blue); background: var(--paper); box-shadow: 0 1px 5px #10244414; }
form { display: grid; gap: 18px; margin-top: 20px; }
p { color: var(--secondary); font-size: 14px; line-height: 1.55; word-break: keep-all; }
[role=alert] { color: #cb323f; }
:global(.dark .auth [role=alert]) { color: #ff969f; }
label { display: block; font-size: 14px; color: var(--secondary); font-weight: 650; }
input, select { display: block; width: 100%; padding: 13px 14px; color: var(--ink); border-radius: 13px; background: var(--soft);
  font-size: 16px; font-weight: 450; margin-top: 7px; line-height: 1.45; border: 1px solid transparent; }
input:focus, select:focus { outline: 3px solid var(--tint); border-color: var(--blue); background: var(--paper); }
.password { position: relative; }
.password input { padding-right: 50px; }
.password button { position: absolute; top: 50%; right: 6px; transform: translateY(-50%); }
.action-blue { margin-top: 5px; min-height: 50px; }
.switch-mode { font-weight: 650; color: var(--blue); font-size: 14px; }
</style>
