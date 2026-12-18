<script setup>
import { computed } from "vue";
import {
  ArrowUpRight,
  Bookmark,
  Globe,
  Heart,
  MessageSquare,
  Play,
} from "lucide-vue-next";

const props = defineProps({
  notices: { type: Array, default: () => [] },
  toons: { type: Array, required: true },
  showExampleKeywords: Boolean,
  likedIds: { type: Array, required: true },
  bookmarkedIds: { type: Array, required: true },
});

const emit = defineEmits([
  "openNotice",
  "openToonInReels",
  "toggleBookmark",
  "resetFilters",
  "quickSearch",
]);

const featured = computed(() => props.toons[0]);
const others = computed(() => props.toons.slice(1));
const globalToon = computed(
  () => others.value.find((t) => t.category === "GLOBAL")
);
const domesticList = computed(() =>
  others.value.filter((t) => t.id !== globalToon.value?.id)
);
</script>

<template>
  <div class="max-w-5xl mx-auto px-4 sm:px-6 py-6 pb-24 lg:pb-12 space-y-8">
    <!-- Masthead Date Line -->
    <div class="flex items-baseline justify-between border-b-2 border-[#171717] dark:border-[#EDEDEA] pb-2.5">
      <div class="flex items-baseline gap-2.5">
        <h1 class="font-editorial text-xl sm:text-2xl font-extrabold text-[#171717] dark:text-[#EDEDEA]">
          오늘의 지면
        </h1>
        <span class="text-xs text-[#6E6C64] dark:text-[#8E8C84]">
          국내 정책 보도자료 · 해외 외신 4컷 편성
        </span>
      </div>
      <span class="font-mono-num text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
        2026.12.10
      </span>
    </div>

    <section v-if="notices.length" aria-label="홈 공지" class="border-b border-[#DDD9CE] dark:border-[#32312C] pb-2 -mt-4">
      <div class="flex justify-between items-center">
        <h2 class="text-sm font-bold">공지사항</h2>
        <button type="button" class="text-xs py-1 underline" @click="emit('openNotice', null)">전체 공지</button>
      </div>
      <button
        v-for="notice in notices" :key="notice.id" type="button"
        class="flex items-center gap-3 w-full py-2 text-left text-sm hover:text-[#D9381E]"
        @click="emit('openNotice', notice.id)"
      >
        <span class="shrink-0 text-xs text-[#D9381E] font-bold">{{ notice.categoryLabel }}</span>
        <span class="truncate flex-1">{{ notice.title }}</span>
        <time class="shrink-0 text-xs font-mono-num" :datetime="notice.createdAt">{{ notice.createdAt.slice(0, 10) }}</time>
      </button>
    </section>
    <!-- Empty Search Result State -->
    <div v-if="toons.length === 0" class="max-w-xl mx-auto px-5 py-20 text-center space-y-4">
      <div class="space-y-1.5">
        <p class="font-editorial text-lg font-bold text-[#171717] dark:text-[#EDEDEA]">
          찾으시는 조건의 기사가 아직 없습니다
        </p>
        <p class="text-sm text-[#6E6C64] dark:text-[#8E8C84]">
          검색어를 바꾸거나 전체 지면으로 돌아가 보세요.
        </p>
      </div>
      <div v-if="showExampleKeywords" class="flex flex-wrap items-center justify-center gap-2 pt-1">
        <button
          v-for="kw in ['청년주택', '기후협약', 'AI반도체', 'K패스']"
          :key="kw"
          type="button"
          class="px-3 py-1.5 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] hover:border-[#D9381E] transition-colors"
          @click="emit('quickSearch', kw)"
        >
          #{{ kw }}
        </button>
      </div>
      <div>
        <button
          type="button"
          class="px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold"
          @click="emit('resetFilters')"
        >
          전체 지면으로 돌아가기
        </button>
      </div>
    </div>

    <!-- ASYMMETRIC LEAD ISSUE -->
    <section
      v-if="featured"
      class="grid grid-cols-1 lg:grid-cols-12 gap-6 items-stretch pb-8 border-b border-[#DDD9CE] dark:border-[#2A2926]"
    >
      <!-- Left 7 Columns: 4-Cut Print Comic Strip -->
      <div class="lg:col-span-7 grid grid-cols-2 gap-2">
        <button
          v-for="cut in featured.cuts"
          :key="cut.cutOrder"
          type="button"
          class="group relative aspect-[4/3] rounded-md overflow-hidden border border-[#171717]/80 dark:border-[#3A3934] text-left bg-[#EFECE4] dark:bg-[#23221F]"
          @click="emit('openToonInReels', featured.id, false)"
        >
          <img
            :src="cut.imageUrl"
            :alt="cut.sceneBanner"
            referrerpolicy="no-referrer"
            :class="[
              'w-full h-full object-cover',
              cut.imagePosition || 'object-center',
            ]"
          />
          <span
            class="absolute top-2 left-2 px-1.5 py-0.5 rounded bg-[#171717] text-[#F6F5F0] font-mono-num text-[10px] font-bold"
          >
            0{{ cut.cutOrder }}
          </span>
          <div
            class="absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/85 via-black/55 to-transparent px-2.5 pb-2 pt-6"
          >
            <p class="text-[11.5px] font-semibold text-white line-clamp-2 leading-snug">
              {{ cut.primaryDialogue }}
            </p>
          </div>
        </button>
      </div>

      <!-- Right 5 Columns: Broadsheet Lead Column -->
      <div class="lg:col-span-5 flex flex-col justify-between gap-4">
        <div class="space-y-3">
          <div class="flex items-center gap-2 text-xs text-[#6E6C64] dark:text-[#8E8C84]">
            <span class="font-bold text-[#D9381E]">머리기사 · {{ featured.categoryLabel }}</span>
            <span aria-hidden="true">·</span>
            <span>{{ featured.sourceName }}</span>
          </div>
          <h2
            class="font-editorial text-xl sm:text-2xl font-extrabold leading-snug text-[#171717] dark:text-[#EDEDEA] text-balance"
          >
            {{ featured.title }}
          </h2>
          <p class="text-[13.5px] text-[#464540] dark:text-[#B5B3AB] leading-relaxed">
            {{ featured.subtitle }}
          </p>
          <ul class="space-y-1.5 pt-1 text-[13px] text-[#2E2D2A] dark:text-[#D7D5CE]">
            <li
              v-for="(pt, i) in featured.aiSummaryPoints"
              :key="pt"
              class="flex items-start gap-2"
            >
              <span class="font-mono-num text-[11px] font-bold text-[#D9381E] mt-0.5">
                0{{ i + 1 }}
              </span>
              <span class="leading-snug">{{ pt }}</span>
            </li>
          </ul>
        </div>

        <div class="flex items-center gap-2 pt-2">
          <button
            type="button"
            class="flex-1 inline-flex items-center justify-center gap-1.5 px-4 py-2.5 rounded-md bg-[#171717] dark:bg-[#EDEDEA] hover:bg-[#D9381E] dark:hover:bg-[#D9381E] dark:hover:text-white text-[#F6F5F0] dark:text-[#141413] text-xs font-bold transition-colors whitespace-nowrap"
            @click="emit('openToonInReels', featured.id, false)"
          >
            <Play :stroke-width="1.75" class="w-3.5 h-3.5 fill-current" />
            <span>릴스로 바로 보기</span>
          </button>
          <button
            type="button"
            class="px-4 py-2.5 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-[#171717] dark:text-[#EDEDEA] hover:border-[#171717] dark:hover:border-[#8E8C84] text-xs font-semibold transition-colors whitespace-nowrap"
            @click="emit('openToonInReels', featured.id, true)"
          >
            AI 기사질문
          </button>
        </div>
      </div>
    </section>

    <!-- ASYMMETRIC LOWER SECTION -->
    <section v-if="featured" class="grid grid-cols-1 lg:grid-cols-12 gap-8">
      <!-- Left 8 Columns: Hairline-divided Newspaper List -->
      <div class="lg:col-span-8 space-y-2">
        <div
          class="flex items-center justify-between pb-2 border-b border-[#DDD9CE] dark:border-[#2A2926]"
        >
          <h2 class="text-sm font-bold text-[#171717] dark:text-[#EDEDEA]">
            주요 정책 · 경제 · IT 브리핑
          </h2>
          <span class="font-mono-num text-xs text-[#7A7870] dark:text-[#8E8C84]">
            {{ domesticList.length }}건
          </span>
        </div>

        <div class="divide-y divide-[#E5E2D9] dark:divide-[#2A2926]">
          <article
            v-for="toon in domesticList"
            :key="toon.id"
            class="py-4 flex items-start justify-between gap-4 group"
          >
            <div class="flex-1 min-w-0 space-y-1.5">
              <div class="flex items-center gap-2 text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84]">
                <span class="font-bold text-[#D9381E]">{{ toon.categoryLabel }}</span>
                <span aria-hidden="true">·</span>
                <span>{{ toon.sourceName }}</span>
                <span aria-hidden="true">·</span>
                <span class="font-mono-num">{{ toon.publishedAt }}</span>
              </div>

              <button
                type="button"
                class="text-left block"
                @click="emit('openToonInReels', toon.id)"
              >
                <h3
                  class="font-editorial text-[16px] font-bold text-[#171717] dark:text-[#EDEDEA] group-hover:text-[#D9381E] transition-colors leading-snug"
                >
                  {{ toon.title }}
                </h3>
              </button>

              <p class="text-[13px] text-[#575650] dark:text-[#A4A29A] line-clamp-2 leading-relaxed">
                {{ toon.subtitle }}
              </p>

              <div class="flex items-center gap-4 pt-1 text-[11.5px] text-[#7A7870] dark:text-[#8E8C84]">
                <span class="font-mono-num inline-flex items-center gap-1">
                  <Heart
                    :stroke-width="1.75"
                    :class="['w-3.5 h-3.5', likedIds.includes(toon.id) ? 'text-[#D9381E] fill-current' : '']"
                  />
                  {{ (toon.likesCount + (likedIds.includes(toon.id) ? 1 : 0)).toLocaleString() }}
                </span>
                <span class="font-mono-num inline-flex items-center gap-1">
                  <MessageSquare :stroke-width="1.75" class="w-3.5 h-3.5" />
                  {{ toon.commentsCount }}
                </span>
                <button
                  type="button"
                  :class="[
                    'inline-flex items-center gap-1 font-medium transition-colors',
                    bookmarkedIds.includes(toon.id)
                      ? 'text-[#171717] dark:text-[#EDEDEA] font-bold'
                      : 'hover:text-[#171717] dark:hover:text-[#EDEDEA]',
                  ]"
                  @click="emit('toggleBookmark', toon.id)"
                >
                  <Bookmark
                    :stroke-width="1.75"
                    :class="['w-3.5 h-3.5', bookmarkedIds.includes(toon.id) ? 'fill-current' : '']"
                  />
                  <span>{{ bookmarkedIds.includes(toon.id) ? "저장됨" : "저장" }}</span>
                </button>
              </div>
            </div>

            <button
              type="button"
              class="w-28 sm:w-32 aspect-[4/3] rounded-md overflow-hidden border border-[#DDD9CE] dark:border-[#32312C] shrink-0 bg-[#EFECE4] dark:bg-[#23221F]"
              @click="emit('openToonInReels', toon.id)"
            >
              <img
                :src="toon.cuts[0].imageUrl"
                :alt="toon.title"
                referrerpolicy="no-referrer"
                class="w-full h-full object-cover"
              />
            </button>
          </article>
        </div>
      </div>

      <!-- Right 4 Columns: Foreign Desk Spotlight -->
      <aside
        class="lg:col-span-4 space-y-6 lg:border-l lg:border-[#E5E2D9] dark:lg:border-[#2A2926] lg:pl-6"
      >
        <div v-if="globalToon" class="space-y-3">
          <div
            class="flex items-center gap-1.5 text-xs font-bold text-[#171717] dark:text-[#EDEDEA] pb-2 border-b border-[#DDD9CE] dark:border-[#2A2926]"
          >
            <Globe :stroke-width="1.75" class="w-4 h-4 text-[#D9381E]" />
            <span>해외 외신 데스크 · {{ globalToon.sourceName }}</span>
          </div>

          <button
            type="button"
            class="block w-full aspect-[4/3] rounded-md overflow-hidden border border-[#DDD9CE] dark:border-[#32312C]"
            @click="emit('openToonInReels', globalToon.id)"
          >
            <img
              :src="globalToon.cuts[0].imageUrl"
              :alt="globalToon.title"
              referrerpolicy="no-referrer"
              class="w-full h-full object-cover"
            />
          </button>

          <div class="space-y-1.5">
            <button
              type="button"
              class="text-left block"
              @click="emit('openToonInReels', globalToon.id)"
            >
              <h3
                class="font-editorial text-[15.5px] font-bold text-[#171717] dark:text-[#EDEDEA] hover:text-[#D9381E] leading-snug transition-colors"
              >
                {{ globalToon.title }}
              </h3>
            </button>
            <p class="text-[12.5px] text-[#575650] dark:text-[#A4A29A] leading-relaxed">
              {{ globalToon.subtitle }}
            </p>
            <button
              type="button"
              class="inline-flex items-center gap-1 text-xs font-bold text-[#D9381E] pt-1 hover:underline"
              @click="emit('openToonInReels', globalToon.id)"
            >
              <span>4컷 번역 만화로 읽기</span>
              <ArrowUpRight :stroke-width="1.75" class="w-3.5 h-3.5" />
            </button>
          </div>
        </div>
      </aside>
    </section>
  </div>
</template>
