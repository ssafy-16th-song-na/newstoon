<script setup>
defineProps({
  compact: {
    type: Boolean,
    default: false,
  },
});
</script>

<template>
  <div class="flex items-center gap-2.5 shrink-0">
    <!-- Minimal ink newspaper masthead stamp -->
    <div
      class="w-7 h-7 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] flex items-center justify-center font-editorial font-extrabold text-[15px] leading-none shrink-0"
    >
      뉴
    </div>
    <div class="flex items-baseline gap-1.5 whitespace-nowrap">
      <span
        :class="[
          'font-editorial font-extrabold tracking-tight text-[#171717] dark:text-[#EDEDEA]',
          compact ? 'text-[17px]' : 'text-[19px]',
        ]"
      >
        뉴스툰
      </span>
      <span
        class="font-mono-num text-[11px] font-semibold tracking-wider text-[#7A7870] dark:text-[#8E8C84]"
      >
        NEWSTOON
      </span>
    </div>
  </div>
</template>
