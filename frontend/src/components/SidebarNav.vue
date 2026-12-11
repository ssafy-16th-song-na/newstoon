<script setup>
import {
  Bell,
  Bookmark,
  BookOpen,
  Clapperboard,
  LogIn,
  LogOut,
  Megaphone,
  Moon,
  Shield,
  ShieldCheck,
  Sun,
  User,
} from "lucide-vue-next";
import NewsToonLogo from "./NewsToonLogo.vue";

defineProps({
  activeSection: { type: String, required: true },
  bookmarksCount: { type: Number, required: true },
  unreadNotifications: { type: Number, required: true },
  noticesCount: { type: Number, default: 0 },
  failedBatchesCount: { type: Number, default: 0 },
  isAdminAuthenticated: { type: Boolean, default: false },
  adminEmail: { type: String, default: null },
  currentUser: { type: Object, default: null },
  isDark: { type: Boolean, required: true },
});

const emit = defineEmits([
  "selectSection",
  "toggleTheme",
  "openSettings",
  "openAuthModal",
  "userLogout",
  "adminLogout",
]);

const PRIMARY_NAV = [
  { id: "reels", label: "4컷 릴스", icon: Clapperboard },
  { id: "home", label: "오늘의 지면", icon: BookOpen },
  { id: "notices", label: "공지사항", icon: Megaphone },
  { id: "bookmarks", label: "저장함", icon: Bookmark },
  { id: "notifications", label: "알림", icon: Bell },
];
</script>

<template>
  <aside
    class="hidden lg:flex flex-col w-[228px] shrink-0 h-screen sticky top-0 border-r border-[#E2DFD6] dark:border-[#2A2926] bg-[#FFFFFF] dark:bg-[#1A1917] select-none"
  >
    <!-- Masthead -->
    <div class="h-14 px-5 flex items-center border-b border-[#E2DFD6] dark:border-[#2A2926]">
      <button
        type="button"
        class="focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#D9381E] rounded-md"
        aria-label="뉴스툰 4컷 릴스로 이동"
        @click="emit('selectSection', 'reels')"
      >
        <NewsToonLogo />
      </button>
    </div>

    <!-- Primary Reader Flow Navigation -->
    <nav class="flex-1 px-3 py-4 space-y-1 overflow-y-auto scrollbar-thin" aria-label="주 메뉴">
      <button
        v-for="item in PRIMARY_NAV"
        :key="item.id"
        type="button"
        :class="[
          'w-full flex items-center justify-between px-3 py-2.5 rounded-md text-[14px] transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#D9381E]',
          activeSection === item.id || (item.id === 'reels' && activeSection === 'chat')
            ? 'bg-[#EFECE4] dark:bg-[#262522] text-[#171717] dark:text-[#EDEDEA] font-bold'
            : 'text-[#575650] dark:text-[#A4A29A] hover:bg-[#F6F5F0] dark:hover:bg-[#22211E] hover:text-[#171717] dark:hover:text-[#EDEDEA] font-medium',
        ]"
        @click="emit('selectSection', item.id)"
      >
        <span class="flex items-center gap-3 whitespace-nowrap">
          <component
            :is="item.icon"
            :stroke-width="1.75"
            :class="[
              'w-[17px] h-[17px] shrink-0',
              activeSection === item.id || (item.id === 'reels' && activeSection === 'chat')
                ? 'text-[#D9381E]'
                : 'text-[#7A7870] dark:text-[#8E8C84]',
            ]"
          />
          <span>{{ item.label }}</span>
        </span>

        <span
          v-if="item.id === 'notices' && noticesCount > 0"
          class="font-mono-num text-[11.5px] text-[#7A7870] dark:text-[#8E8C84]"
        >
          {{ noticesCount }}
        </span>
        <span
          v-if="item.id === 'bookmarks' && bookmarksCount > 0"
          class="font-mono-num text-[11.5px] text-[#7A7870] dark:text-[#8E8C84]"
        >
          {{ bookmarksCount }}
        </span>
        <span
          v-if="item.id === 'notifications' && unreadNotifications > 0"
          class="font-mono-num text-[11.5px] font-bold text-[#D9381E]"
        >
          {{ unreadNotifications }}
        </span>
      </button>
    </nav>

    <!-- Bottom Source Credits & Utility Controls -->
    <div class="px-4 py-4 border-t border-[#E2DFD6] dark:border-[#2A2926] space-y-3">
      <div class="space-y-1.5 text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] leading-snug">
        <div class="flex items-center gap-1.5 text-[#1F6E43] dark:text-[#5AB37D] font-semibold">
          <ShieldCheck :stroke-width="1.75" class="w-3.5 h-3.5 shrink-0" />
          <span>공공누리 제1유형 · 출처 검증</span>
        </div>
        <p>국내 보도자료 · The Guardian 원문 연계</p>
      </div>

      <div class="pt-2.5 border-t border-[#E2DFD6] dark:border-[#2A2926] space-y-1">
        <button
          type="button"
          :class="[
            'w-full flex items-center justify-between px-2.5 py-2 rounded-md text-[13px] transition-colors',
            activeSection === 'profile'
              ? 'bg-[#EFECE4] dark:bg-[#262522] text-[#171717] dark:text-[#EDEDEA] font-bold'
              : 'text-[#575650] dark:text-[#A4A29A] hover:bg-[#F6F5F0] dark:hover:bg-[#22211E] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
          ]"
          @click="emit('openSettings')"
        >
          <span class="flex items-center gap-2.5 min-w-0">
            <User
              :stroke-width="1.75"
              :class="[
                'w-4 h-4 shrink-0',
                activeSection === 'profile' ? 'text-[#D9381E]' : '',
              ]"
            />
            <span class="truncate">
              {{ currentUser ? `${currentUser.nickname} (마이페이지)` : "마이페이지 · 설정" }}
            </span>
          </span>
        </button>

        <button
          v-if="!currentUser && !isAdminAuthenticated"
          type="button"
          class="w-full flex items-center gap-2.5 px-2.5 py-2 rounded-md text-[13px] font-semibold text-[#171717] dark:text-[#EDEDEA] bg-[#F6F5F0] dark:bg-[#23221F] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926] transition-colors"
          @click="emit('openAuthModal', 'reader')"
        >
          <LogIn :stroke-width="1.75" class="w-4 h-4 text-[#D9381E] shrink-0" />
          <span>로그인 · 회원가입</span>
        </button>

        <button
          v-else-if="currentUser && !isAdminAuthenticated"
          type="button"
          class="w-full flex items-center gap-2.5 px-2.5 py-2 rounded-md text-[13px] text-[#575650] dark:text-[#A4A29A] hover:bg-[#F6F5F0] dark:hover:bg-[#22211E] hover:text-[#D9381E] transition-colors"
          @click="emit('userLogout')"
        >
          <LogOut :stroke-width="1.75" class="w-4 h-4 shrink-0" />
          <span class="truncate">로그아웃</span>
        </button>

        <button
          type="button"
          class="w-full flex items-center justify-between px-2.5 py-2 rounded-md text-[13px] text-[#575650] dark:text-[#A4A29A] hover:bg-[#F6F5F0] dark:hover:bg-[#22211E] hover:text-[#171717] dark:hover:text-[#EDEDEA] transition-colors"
          @click="emit('toggleTheme')"
        >
          <span class="flex items-center gap-2.5 whitespace-nowrap">
            <Sun v-if="isDark" :stroke-width="1.75" class="w-4 h-4" />
            <Moon v-else :stroke-width="1.75" class="w-4 h-4" />
            <span>{{ isDark ? "라이트 모드로 전환" : "야간 읽기 모드" }}</span>
          </span>
        </button>

        <!-- Admin Console link visible ONLY when authenticated as admin -->
        <template v-if="isAdminAuthenticated">
          <button
            type="button"
            :class="[
              'w-full flex items-center justify-between px-2.5 py-2 rounded-md text-[13px] transition-colors',
              activeSection === 'admin'
                ? 'bg-[#EFECE4] dark:bg-[#262522] text-[#171717] dark:text-[#EDEDEA] font-bold'
                : 'text-[#575650] dark:text-[#A4A29A] hover:bg-[#F6F5F0] dark:hover:bg-[#22211E] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="emit('selectSection', 'admin')"
          >
            <span class="flex items-center gap-2.5 whitespace-nowrap">
              <Shield
                :stroke-width="1.75"
                :class="[
                  'w-4 h-4 shrink-0',
                  activeSection === 'admin' ? 'text-[#D9381E]' : '',
                ]"
              />
              <span>관리자 콘솔</span>
            </span>
            <span
              v-if="failedBatchesCount > 0"
              class="font-mono-num text-[11px] font-bold text-[#D9381E]"
            >
              {{ failedBatchesCount }}
            </span>
          </button>

          <button
            type="button"
            class="w-full flex items-center gap-2.5 px-2.5 py-2 rounded-md text-[13px] text-[#575650] dark:text-[#A4A29A] hover:bg-[#F6F5F0] dark:hover:bg-[#22211E] hover:text-[#D9381E] transition-colors"
            @click="emit('adminLogout')"
          >
            <LogOut :stroke-width="1.75" class="w-4 h-4 shrink-0" />
            <span class="truncate">관리자 로그아웃</span>
          </button>
        </template>
      </div>
    </div>
  </aside>
</template>
