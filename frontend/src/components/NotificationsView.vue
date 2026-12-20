<script setup>
import { Bell } from "lucide-vue-next";

defineProps({
  status: { type: String, required: true },
  enabled: Boolean,
  notifications: { type: Array, required: true },
});

const emit = defineEmits(["retry", "login", "markAllRead", "clickNotification"]);
</script>

<template>
  <div class="max-w-3xl mx-auto px-4 sm:px-6 py-6 pb-24 lg:pb-12 space-y-5">
    <div
      class="flex items-end justify-between pb-3 border-b-2 border-[#171717] dark:border-[#EDEDEA]"
    >
      <div>
        <h1
          class="font-editorial text-xl sm:text-2xl font-extrabold text-[#171717] dark:text-[#EDEDEA] flex items-center gap-2"
        >
          <Bell :stroke-width="1.75" class="w-5 h-5" />
          <span>알림</span>
        </h1>
        <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84] mt-1">
          한국 시간 오전 7시와 오후 6시에 새 뉴스툰을 모아 알려드립니다. 서비스 공지도 여기에서 확인하세요.
        </p>
      </div>
      <button
        type="button"
        class="px-3 py-1.5 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717] transition-colors"
        :disabled="status !== 'ready' || !notifications.some(n => !n.read)"
        @click="emit('markAllRead')"
      >
        모두 읽음
      </button>
    </div>

    <div v-if="status === 'guest'" class="space-x-2">
      <span>로그인하면 내 알림을 확인할 수 있습니다.</span>
      <button class="underline" @click="emit('login')">독자 로그인</button>
    </div>
    <div v-else-if="status === 'error'" role="alert">
      알림을 확인하지 못했습니다.
      <button class="underline" @click="emit('retry')">다시 시도</button>
    </div>
    <p v-else-if="status === 'loading' && !notifications.length" role="status">알림을 확인하고 있습니다.</p>
    <p v-else-if="!enabled">마이페이지에서 알림 수신을 켜면 새 소식을 볼 수 있습니다.</p>
    <p v-else-if="!notifications.length">아직 새 소식이 없습니다.</p>
    <div v-else
      class="divide-y divide-[#E5E2D9] dark:divide-[#2A2926] border-b border-[#E5E2D9] dark:border-[#2A2926]"
    >
      <button
        v-for="n in notifications"
        :key="n.id"
        :disabled="status !== 'ready'"
        type="button"
        :class="[
          'w-full text-left py-4 px-3 transition-colors flex items-start justify-between gap-3',
          n.read
            ? 'hover:bg-[#FAF9F6] dark:hover:bg-[#201F1C]'
            : 'bg-[#FFFFFF] dark:bg-[#1E1D1A]',
        ]"
        @click="emit('clickNotification', n)"
      >
        <div class="space-y-1">
          <p class="text-[14px] font-bold text-[#171717] dark:text-[#EDEDEA]">
            {{ n.title }}
          </p>
          <p class="text-[13px] text-[#575650] dark:text-[#A4A29A]">{{ n.body }}</p>
          <p class="text-[11.5px] text-[#8E8C84]">{{ n.timeAgo }}</p>
        </div>
        <span v-if="!n.read" class="text-[11px] font-bold text-[#D9381E] shrink-0">
          새 소식
        </span>
      </button>
    </div>
  </div>
</template>
