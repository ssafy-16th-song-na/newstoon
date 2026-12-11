<script setup>
defineProps({
  bookmarkedToons: { type: Array, required: true },
});

const emit = defineEmits(["openToonInReels", "removeBookmark", "exploreReels"]);
</script>

<template>
  <div class="max-w-4xl mx-auto px-4 sm:px-6 py-6 pb-24 lg:pb-12 space-y-6">
    <div
      class="flex items-end justify-between pb-3 border-b-2 border-[#171717] dark:border-[#EDEDEA]"
    >
      <div>
        <h1 class="font-editorial text-xl sm:text-2xl font-extrabold text-[#171717] dark:text-[#EDEDEA]">
          저장함
        </h1>
        <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84] mt-1">
          나중에 다시 확인하려고 스크랩한 4컷 기사 목록입니다.
        </p>
      </div>
      <span class="font-mono-num text-xs font-bold text-[#575650] dark:text-[#A4A29A]">
        {{ bookmarkedToons.length }}편
      </span>
    </div>

    <div
      v-if="bookmarkedToons.length === 0"
      class="rounded-lg border border-dashed border-[#D5D2C8] dark:border-[#363530] bg-[#FFFFFF] dark:bg-[#1C1B19] p-12 text-center space-y-3"
    >
      <p class="font-editorial text-base font-bold text-[#171717] dark:text-[#EDEDEA]">
        저장해 둔 기사가 아직 없습니다
      </p>
      <p class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">
        4컷 릴스나 지면에서 '저장'을 누르면 이곳에 차곡차곡 모입니다.
      </p>
      <button
        type="button"
        class="px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold"
        @click="emit('exploreReels')"
      >
        4컷 릴스 보러 가기
      </button>
    </div>

    <div
      v-else
      class="divide-y divide-[#E5E2D9] dark:divide-[#2A2926] border-b border-[#E5E2D9] dark:border-[#2A2926]"
    >
      <article v-for="toon in bookmarkedToons" :key="toon.id" class="py-4 flex items-center gap-4">
        <button
          type="button"
          class="w-28 sm:w-36 aspect-[4/3] rounded-md overflow-hidden border border-[#DDD9CE] dark:border-[#32312C] shrink-0"
          @click="emit('openToonInReels', toon.id)"
        >
          <img
            :src="toon.cuts[0].imageUrl"
            :alt="toon.title"
            referrerpolicy="no-referrer"
            class="w-full h-full object-cover"
          />
        </button>
        <div class="flex-1 min-w-0 space-y-1.5">
          <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
            <span class="font-bold text-[#D9381E]">{{ toon.categoryLabel }}</span> ·
            {{ toon.sourceName }} · {{ toon.publishedAt }}
          </p>
          <button
            type="button"
            class="text-left block"
            @click="emit('openToonInReels', toon.id)"
          >
            <h2
              class="font-editorial text-[16px] font-bold text-[#171717] dark:text-[#EDEDEA] hover:text-[#D9381E] line-clamp-2 transition-colors"
            >
              {{ toon.title }}
            </h2>
          </button>
          <div class="flex items-center gap-4 pt-1 text-xs">
            <button
              type="button"
              class="font-bold text-[#171717] dark:text-[#EDEDEA] hover:text-[#D9381E]"
              @click="emit('openToonInReels', toon.id)"
            >
              다시 읽기 →
            </button>
            <button
              type="button"
              class="text-[#7A7870] hover:text-[#D9381E]"
              @click="emit('removeBookmark', toon.id)"
            >
              저장 해제
            </button>
          </div>
        </div>
      </article>
    </div>
  </div>
</template>
