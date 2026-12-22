<script setup>
import { Moon, Sun } from "lucide-vue-next";
import { playbackSpeeds } from "../../reelNavigation.js";
import { styleChoices } from "../../variants.js";

defineProps({
  settings: { type: Object, required: true },
  isDark: { type: Boolean, required: true },
});
const emit = defineEmits(["updateSettings", "toggleTheme"]);

const VIEW_MODES = [
  { id: "reels", label: "한 컷씩" },
  { id: "grid", label: "4컷 판" },
];
</script>

<template>
  <section>
    <div
      class="reader-sheet p-5 sm:p-6 space-y-6"
    >
      <div class="space-y-2">
        <label class="block text-sm font-bold text-[var(--ink)]">
          기본 선호 화풍
        </label>
        <p class="text-sm text-[var(--secondary)]">준비된 화풍이 있는 기사에 자동으로 적용돼요. 다른 기사는 원본으로 열려요.</p>
        <div class="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-2">
          <button
            v-for="preset in styleChoices"
            :aria-pressed="settings.preferredStyle === preset.key"
            :key="preset.key"
            type="button"
            :class="[
              'rounded-xl p-3 border text-left transition-colors',
              settings.preferredStyle === preset.key
                ? 'border-[var(--blue)] bg-[var(--tint)]'
                : 'border-[var(--line)] bg-[var(--soft)]',
            ]"
            @click="emit('updateSettings', { preferredStyle: preset.key })"
          >
            <p class="text-sm font-bold text-[var(--ink)]">
              {{ preset.displayName }}
            </p>
            <p class="text-[11px] text-[var(--secondary)] mt-0.5 line-clamp-1">
              {{ preset.subtitle }}
            </p>
          </button>
        </div>
      </div>

      <div
        class="grid grid-cols-1 sm:grid-cols-3 gap-4 pt-4 border-t border-[var(--line)]"
      >
        <div class="space-y-1.5">
          <p class="text-sm font-bold text-[var(--ink)]">
            컷 자동 넘김 속도
          </p>
          <div class="flex gap-1.5">
            <button
              v-for="sec in playbackSpeeds"
              :key="sec" :aria-pressed="settings.autoPlaySeconds === sec"
              type="button"
              :class="[
                'flex-1 py-2 rounded-xl text-sm tabular-nums font-bold border transition-colors',
                settings.autoPlaySeconds === sec
                  ? 'border-[var(--blue)] bg-[var(--tint)] text-[var(--blue)]'
                  : 'border-[var(--line)] text-[var(--secondary)]',
              ]"
              @click="emit('updateSettings', { autoPlaySeconds: sec })"
            >
              {{ sec }}초
            </button>
          </div>
        </div>

        <div class="space-y-1.5">
          <p class="text-sm font-bold text-[var(--ink)]">
            기본 보기 방식
          </p>
          <div class="flex gap-1.5">
            <button
              v-for="mode in VIEW_MODES"
              :key="mode.id" :aria-pressed="settings.defaultViewMode === mode.id"
              type="button"
              :class="[
                'flex-1 py-2 rounded-xl text-sm font-bold border transition-colors',
                settings.defaultViewMode === mode.id
                  ? 'border-[var(--blue)] bg-[var(--tint)] text-[var(--blue)]'
                  : 'border-[var(--line)] text-[var(--secondary)]',
              ]"
              @click="emit('updateSettings', { defaultViewMode: mode.id })"
            >
              {{ mode.label }}
            </button>
          </div>
        </div>

        <div class="space-y-1.5">
          <p class="text-sm font-bold text-[var(--ink)]">
            화면 밝기
          </p>
          <button
            type="button"
            class="w-full py-2 px-3 rounded-xl border border-[var(--line)] bg-[var(--soft)] text-sm font-bold text-[var(--ink)] flex items-center justify-center gap-2 hover:border-[var(--blue)] transition-colors"
            @click="emit('toggleTheme')"
          >
            <template v-if="isDark">
              <Moon :stroke-width="1.75" class="w-3.5 h-3.5" />
              <span>야간 모드</span>
            </template>
            <template v-else>
              <Sun :stroke-width="1.75" class="w-3.5 h-3.5" />
              <span>라이트 모드</span>
            </template>
          </button>
        </div>
      </div>
      <div class="flex flex-wrap items-center justify-between gap-3 border-t border-[var(--line)] pt-4">
        <span class="text-sm font-semibold">대사 위치</span>
        <div class="flex gap-2">
          <button v-for="inside in [true, false]" :key="String(inside)" type="button"
            class="rounded-xl px-4 py-2 text-sm font-semibold bg-[var(--soft)] aria-pressed:bg-[var(--tint)] aria-pressed:text-[var(--blue)]"
            :aria-pressed="(settings.bubbles !== false) === inside" @click="emit('updateSettings', { bubbles: inside })">
            {{ inside ? '그림 안 말풍선' : '그림 아래' }}
          </button>
        </div>
      </div>
    </div>
  </section>
</template>
