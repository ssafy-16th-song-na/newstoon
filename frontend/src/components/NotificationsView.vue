<script setup>
import ReaderState from "./ReaderState.vue";
import { Bell, BellOff } from "lucide-vue-next";

defineProps({
  status: { type: String, required: true },
  enabled: Boolean,
  notifications: { type: Array, required: true },
});

const emit = defineEmits(["retry", "login", "markAllRead", "openSettings", "clickNotification"]);
</script>

<template>
  <div class="reader-page">
    <header class="reader-heading">
      <div>
        <h1>알림</h1>
        <p>매일 오전 7시와 오후 6시(한국 시간)에 새 뉴스툰을 알려드려요.</p>
      </div>
      <button v-if="notifications.length" class="reader-chip"
        :disabled="status !== 'ready' || !notifications.some(n => !n.read)" @click="emit('markAllRead')">
        모두 읽음
      </button>
    </header>
    <ReaderState v-if="status === 'guest'" :icon="Bell" title="내 알림을 확인해 보세요"
      description="로그인하면 새 뉴스툰과 공지 소식을 볼 수 있어요." action="로그인 · 회원가입" @action="emit('login')" />
    <ReaderState v-else-if="status === 'error'" error title="알림을 불러오지 못했어요" action="다시 시도" @action="emit('retry')" />
    <ReaderState v-else-if="status === 'loading' && !notifications.length" busy title="알림을 확인하고 있어요" />
    <ReaderState v-else-if="!enabled" :icon="BellOff" title="알림이 꺼져 있어요" description="마이페이지에서 알림 수신을 켜보세요."
      action="마이페이지로 이동" @action="emit('openSettings')" />
    <ReaderState v-else-if="!notifications.length" :icon="Bell" title="아직 새 알림이 없어요" />
    <div v-else class="reader-sheet reader-list">
      <button v-for="n in notifications" :key="n.id" :disabled="status !== 'ready'" @click="emit('clickNotification', n)">
        <strong>{{ n.title }}</strong>
        <span v-if="!n.read" class="reader-count">새 소식</span>
        <span class="block text-[var(--secondary)] text-[15px] mt-1">{{ n.body }}</span>
        <span class="block text-[var(--muted)] text-[13px] mt-2">{{ n.timeAgo }}</span>
      </button>
    </div>
  </div>
</template>
