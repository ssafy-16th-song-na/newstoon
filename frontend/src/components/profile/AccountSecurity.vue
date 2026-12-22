<script setup>
import { ref } from "vue";
import { Loader2, ShieldAlert } from "lucide-vue-next";
import { demo } from "../../readerDemo.js";

const props = defineProps({ request: { type: Function, required: true } });
const emit = defineEmits(["passwordChanged", "userAccountDeleted", "showToast", "busy"]);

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

async function handleChangePassword() {
  if (isUpdatingPassword.value || isDeletingAccount.value) return;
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
  emit("busy", true);
  try {
    const res = await props.request("password", "POST", {
      currentPassword: currentPassword.value,
      newPassword: newPassword.value,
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
    emit("busy", false);
  }
}

async function handleDeleteAccount() {
  if (isUpdatingPassword.value || isDeletingAccount.value) return;
  deleteError.value = "";
  if (!deletePassword.value.trim()) {
    deleteError.value = "회원 탈퇴를 진행하려면 비밀번호를 입력해 주세요.";
    return;
  }

  isDeletingAccount.value = true;
  emit("busy", true);
  try {
    const res = await props.request("account", "DELETE", { password: deletePassword.value });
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
    emit("busy", false);
  }
}
</script>

<template>
  <section class="space-y-5">
    <!-- Password Change -->
    <form
      class="reader-sheet p-5 sm:p-6 space-y-4"
      @submit.prevent="handleChangePassword"
    >
      <div class="pb-3 border-b border-[var(--line)]">
        <h2 class="text-[15px] font-bold text-[var(--ink)]">
          비밀번호 변경
        </h2>
        <p class="text-sm text-[var(--secondary)] mt-0.5">
          보안을 위해 8자 이상의 안전한 비밀번호를 사용해 주세요.
        </p>
      </div>

      <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <div class="space-y-1">
          <label for="pw-cur" class="block text-sm font-semibold text-[var(--secondary)]">
            현재 비밀번호
          </label>
          <input
            id="pw-cur"
            v-model="currentPassword"
            type="password"
            autocomplete="current-password"
            class="field"
          />
        </div>
        <div class="space-y-1">
          <label for="pw-new" class="block text-sm font-semibold text-[var(--secondary)]">
            새 비밀번호 (8자 이상)
          </label>
          <input
            id="pw-new"
            v-model="newPassword"
            type="password"
            autocomplete="new-password"
            class="field"
          />
        </div>
        <div class="space-y-1">
          <label for="pw-conf" class="block text-sm font-semibold text-[var(--secondary)]">
            새 비밀번호 확인
          </label>
          <input
            id="pw-conf"
            v-model="confirmNewPassword"
            type="password"
            autocomplete="new-password"
            class="field"
          />
        </div>
      </div>

      <div class="flex flex-wrap items-center justify-between gap-3 pt-1">
        <div>
          <p v-if="passwordError" class="text-sm font-semibold text-[var(--danger)]">
            {{ passwordError }}
          </p>
          <p v-else-if="passwordSuccess" class="text-sm font-semibold text-emerald-700 dark:text-emerald-300">
            {{ passwordSuccess }}
          </p>
        </div>
        <button
          type="submit"
          :disabled="isUpdatingPassword || isDeletingAccount"
          class="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#216fe4] text-white text-sm font-bold hover:opacity-90 disabled:opacity-50 whitespace-nowrap"
        >
          <Loader2 v-if="isUpdatingPassword" :stroke-width="1.75" class="w-3.5 h-3.5 animate-spin" />
          <span>비밀번호 변경</span>
        </button>
      </div>
    </form>

    <!-- Account Deletion -->
    <div
      class="reader-sheet p-5 sm:p-6 space-y-4"
    >
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 class="text-[15px] font-bold text-[var(--ink)] flex items-center gap-1.5">
            <ShieldAlert :stroke-width="1.75" class="w-4 h-4 text-[var(--danger)]" />
            <span>회원 탈퇴</span>
          </h2>
          <p class="text-sm text-[var(--secondary)] mt-0.5">
            탈퇴하면 내 프로필과 댓글, 좋아요, 저장 내역이 삭제됩니다. 되돌릴 수 없습니다.
          </p>
        </div>
        <button
          v-if="!deleteConfirmOpen"
          type="button"
          class="px-3.5 py-2 rounded-xl border border-[var(--danger)] text-[var(--danger)] text-sm font-bold hover:bg-[#c43146] hover:text-white transition-colors whitespace-nowrap"
          @click="deleteConfirmOpen = true"
        >
          회원 탈퇴 진행
        </button>
      </div>

      <form
        v-if="deleteConfirmOpen"
        class="pt-4 border-t border-[var(--line)] space-y-3"
        @submit.prevent="handleDeleteAccount"
      >
        <p class="text-sm font-semibold text-[var(--danger)]">
          탈퇴 확인을 위해 현재 비밀번호를 입력해 주세요.
        </p>
        <div class="flex flex-col sm:flex-row gap-2">
          <input
            v-model="deletePassword"
            type="password"
            autocomplete="current-password"
            placeholder="현재 비밀번호 입력"
            class="field min-w-0 flex-1"
          />
          <div class="flex items-center gap-2">
            <button
              type="button"
              class="px-3.5 py-2 rounded-xl border border-[var(--line)] text-sm font-semibold text-[var(--secondary)]"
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
              :disabled="isUpdatingPassword || isDeletingAccount"
              class="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#c43146] text-white text-sm font-bold hover:opacity-90 disabled:opacity-50 whitespace-nowrap"
            >
              <Loader2 v-if="isDeletingAccount" :stroke-width="1.75" class="w-3.5 h-3.5 animate-spin" />
              <span>계정 영구 삭제</span>
            </button>
          </div>
        </div>
        <p v-if="deleteError" class="text-sm font-semibold text-[var(--danger)]">
          {{ deleteError }}
        </p>
      </form>
    </div>
  </section>
</template>
