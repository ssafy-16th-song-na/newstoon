<script setup>
import { Bell } from "lucide-vue-next";

defineProps({
  notifications: { type: Array, required: true },
});

const emit = defineEmits(["markAllRead", "clickNotification"]);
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
          오전 7시와 오후 6시에 새로 발행된 4컷 기사 소식입니다.
        </p>
      </div>
      <button
        type="button"
        class="px-3 py-1.5 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717] transition-colors"
        @click="emit('markAllRead')"
      >
        모두 읽음
      </button>
    </div>

    <div
      class="divide-y divide-[#E5E2D9] dark:divide-[#2A2926] border-b border-[#E5E2D9] dark:border-[#2A2926]"
    >
      <button
        v-for="n in notifications"
        :key="n.id"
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
