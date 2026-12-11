<script setup>
import { ref, watch } from "vue";

const props = defineProps({
  src: { type: String, required: true },
  alt: { type: String, required: true },
  imgClass: { type: String, default: "" },
  filterStyle: { type: String, default: "" },
});

const failed = ref(false);

watch(
  () => props.src,
  () => {
    failed.value = false;
  }
);
</script>

<template>
  <div
    v-if="failed"
    class="w-full h-full bg-[#EFECE4] dark:bg-[#23221F] flex flex-col items-center justify-center p-6 text-center"
  >
    <p class="font-editorial text-sm font-bold text-[#171717] dark:text-[#EDEDEA]">
      {{ alt }}
    </p>
    <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84] mt-1">
      이미지를 불러오지 못했습니다. 대본으로 내용을 확인하실 수 있습니다.
    </p>
  </div>
  <img
    v-else
    :src="src"
    :alt="alt"
    referrerpolicy="no-referrer"
    :style="filterStyle && filterStyle !== 'none' ? { filter: filterStyle } : undefined"
    :class="imgClass"
    @error="failed = true"
  />
</template>
