<script setup>
import { computed, inject, onMounted, onUnmounted, ref, watch } from "vue";
import { Pencil, Pin, Plus, Search, Trash2, X } from "lucide-vue-next";
import { NOTICE_CATEGORIES } from "../data/adminData.js";
import { createNoticeManager } from "../admin/notices.js";
import { noticeChanged, useNoticeFilters } from "../notices.js";
import NoticePager from "./NoticePager.vue";

const emit = defineEmits(["unauthorized"]);
const { list, editor, create, edit, reset, save, togglePin, toggleStatus, remove, dispose } = createNoticeManager({
  changed: inject(noticeChanged),
  unauthorized: () => emit("unauthorized"),
});
const { state, load } = list;
const noticeForm = computed(() => editor.form);
const editableCategories = NOTICE_CATEGORIES.filter(c => c.key !== "ALL");
const formPanel = ref(null);

watch(noticeForm, form => {
  if (form) formPanel.value?.scrollIntoView({ block: "nearest" });
}, { flush: "post" });
watch(() => state.loading, () => { editor.deleting = null; });
useNoticeFilters(list, () => editor.busy);
onMounted(() => load());
onUnmounted(dispose);
</script>

<template>
  <section class="space-y-5">
    <div class="flex items-center justify-between">
      <span class="text-sm">공지사항 {{ state.total }}건</span>
      <button
        :disabled="editor.busy || !!editor.form"
        type="button"
        class="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-[#D9381E] text-[#FFFFFF] text-xs font-bold hover:opacity-90 disabled:opacity-40 transition-opacity whitespace-nowrap shrink-0"
        @click="create"
      >
        <Plus :stroke-width="1.75" class="w-3.5 h-3.5" />
        <span>새 공지 작성</span>
      </button>
    </div>
    <p v-if="editor.message" role="status" class="text-sm">{{ editor.message }}</p>
    <p v-if="editor.error && !editor.form" role="alert" class="text-sm text-[#D9381E]">{{ editor.error }}</p>
    <fieldset
      v-if="editor.form"
      ref="formPanel"
      :disabled="editor.busy"
      class="rounded-lg border border-[#171717] dark:border-[#6E6C64] bg-[#FFFFFF] dark:bg-[#1C1B19] p-5 space-y-4"
    >
      <div class="flex items-center justify-between pb-3 border-b border-[#E8E5DC] dark:border-[#2A2926]">
        <h2 class="font-editorial text-base font-bold text-[#171717] dark:text-[#EDEDEA]">
          {{ editor.original ? "공지사항 수정" : "새 공지사항 작성" }}
        </h2>
        <button
          type="button"
          class="text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
          aria-label="작성창 닫기"
          @click="reset"
        >
          <X :stroke-width="1.75" class="w-4 h-4" />
        </button>
      </div>

      <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <div class="space-y-1">
          <label for="notice-cat" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
            분류
          </label>
          <select
            id="notice-cat"
            v-model="noticeForm.category"
            class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          >
            <option v-for="cat in editableCategories" :key="cat.key" :value="cat.key">
              {{ cat.label }}
            </option>
          </select>
        </div>

        <div class="space-y-1">
          <label for="notice-status" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
            게시 상태
          </label>
          <select
            id="notice-status"
            v-model="noticeForm.status"
            class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          >
            <option value="PUBLISHED">게시 중 (사용자 화면 노출)</option>
            <option value="DRAFT">임시저장 (관리자만 열람)</option>
          </select>
        </div>

        <div class="space-y-1">
          <label for="notice-author" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
            작성 부서
          </label>
          <input
            id="notice-author"
            v-model="noticeForm.author"
            type="text"
            placeholder="예: 뉴스툰 운영팀"
            class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-xs text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          />
        </div>
      </div>

      <div class="space-y-1">
        <label for="notice-title" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
          제목
        </label>
        <input
          id="notice-title"
          v-model="noticeForm.title"
          type="text"
          placeholder="독자에게 안내할 공지 제목을 입력하세요"
          class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
        />
      </div>

      <div class="space-y-1">
        <label for="notice-content" class="block text-xs font-semibold text-[#575650] dark:text-[#A4A29A]">
          본문 내용
        </label>
        <textarea
          id="notice-content"
          v-model="noticeForm.content"
          rows="5"
          placeholder="공지 본문을 작성하세요. 게시 상태로 저장하면 사용자 공지사항 화면에 즉시 반영됩니다."
          class="w-full px-3 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#23221F] text-sm text-[#171717] dark:text-[#EDEDEA] leading-relaxed focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
        />
      </div>

      <div class="flex flex-wrap items-center justify-between gap-3 pt-1">
        <label class="inline-flex items-center gap-2 text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] cursor-pointer">
          <input
            v-model="noticeForm.isPinned"
            type="checkbox"
            class="rounded border-[#DDD9CE] dark:border-[#32312C] accent-[#D9381E]"
          />
          <span>상단 고정 (공개한 고정 공지 중 최신 1건을 배너에 표시)</span>
        </label>

        <div class="flex items-center gap-2">
          <span v-if="editor.error" role="alert" class="text-xs font-semibold text-[#D9381E]">
            {{ editor.error }}
          </span>
          <button
            type="button"
            class="px-3.5 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
            @click="reset"
          >
            취소
          </button>
          <button
            type="button"
            class="px-4 py-2 rounded-md bg-[#171717] dark:bg-[#EDEDEA] text-[#F6F5F0] dark:text-[#141413] text-xs font-bold hover:opacity-90"
            @click="save"
          >
            {{ editor.original ? "수정 저장" : "공지 등록" }}
          </button>
        </div>
      </div>
    </fieldset>

    <fieldset class="min-w-0 space-y-5" :disabled="editor.busy || !!editor.form">
      <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div
          class="flex items-center gap-1 p-1 rounded-md bg-[#EFECE4] dark:bg-[#23221F] border border-[#E2DFD6] dark:border-[#2E2D29]"
        >
          <button
            v-for="opt in [
              { key: 'ALL', label: '전체' },
              { key: 'PUBLISHED', label: '게시 중' },
              { key: 'DRAFT', label: '임시저장' },
            ]"
            :key="opt.key"
            type="button"
            :class="[
              'px-3 py-1.5 rounded text-xs font-semibold transition-colors whitespace-nowrap shrink-0',
              state.status === opt.key
                ? 'bg-[#FFFFFF] dark:bg-[#171614] text-[#171717] dark:text-[#EDEDEA] shadow-xs'
                : 'text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]',
            ]"
            @click="state.status = opt.key"
          >
            {{ opt.label }}
          </button>
        </div>

        <div class="relative flex items-center sm:w-64">
          <Search
            :stroke-width="1.75"
            class="w-3.5 h-3.5 text-[#8E8C84] absolute left-3 pointer-events-none"
          />
          <input
            v-model="state.q"
            type="text"
            placeholder="제목, 본문, 작성 부서 검색"
            class="w-full pl-8 pr-7 py-2 rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FFFFFF] dark:bg-[#1C1B19] text-xs text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:outline-none focus:border-[#171717] dark:focus:border-[#8E8C84]"
          />
          <button
            v-if="state.q"
            type="button"
            class="absolute right-2 text-[#8E8C84] hover:text-[#171717] dark:hover:text-[#EDEDEA]"
            aria-label="검색어 지우기"
            @click="state.q = ''"
          >
            <X :stroke-width="1.75" class="w-3.5 h-3.5" />
          </button>
        </div>
      </div>

      <p v-if="state.loading" role="status" class="text-sm">공지 목록을 불러오는 중입니다.</p>
      <p v-else-if="state.error" role="alert" class="text-sm">
        {{ state.error }}
        <button class="ml-2 underline" type="button" @click="load(state.page)">다시 시도</button>
      </p>
      <div v-else
        class="rounded-lg border border-[#DDD9CE] dark:border-[#2E2D29] bg-[#FFFFFF] dark:bg-[#1C1B19] overflow-hidden"
      >
        <div class="overflow-x-auto">
          <table class="w-full text-left border-collapse">
            <thead>
              <tr
                class="border-b border-[#E8E5DC] dark:border-[#2A2926] bg-[#FAF9F6] dark:bg-[#171614] text-[11.5px] font-semibold text-[#6E6C64] dark:text-[#8E8C84]"
              >
                <th class="py-3 px-4 whitespace-nowrap">분류</th>
                <th class="py-3 px-3">제목 / 작성 부서</th>
                <th class="py-3 px-3 whitespace-nowrap">게시 상태</th>
                <th class="py-3 px-3 text-right whitespace-nowrap">조회수</th>
                <th class="py-3 px-3 whitespace-nowrap">작성일</th>
                <th class="py-3 px-4 text-right whitespace-nowrap">관리</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926] text-[13px]">
              <tr
                v-for="notice in state.items"
                :key="notice.id"
                class="hover:bg-[#FAF9F6] dark:hover:bg-[#22211E] transition-colors"
              >
                <td class="py-3.5 px-4 text-xs font-semibold text-[#171717] dark:text-[#EDEDEA] whitespace-nowrap">
                  {{ notice.categoryLabel }}
                </td>
                <td class="py-3.5 px-3 min-w-[260px] max-w-md">
                  <div class="flex items-center gap-1.5">
                    <span
                      v-if="notice.isPinned"
                      class="inline-flex items-center gap-0.5 text-[11px] font-bold text-[#D9381E] shrink-0"
                    >
                      <Pin :stroke-width="1.75" class="w-3 h-3" />
                      <span>고정</span>
                    </span>
                    <span v-if="notice.isPinned" class="text-[#8E8C84]" aria-hidden="true">·</span>
                    <p class="font-bold text-[#171717] dark:text-[#EDEDEA] truncate">
                      {{ notice.title }}
                    </p>
                  </div>
                  <p class="text-[11.5px] text-[#6E6C64] dark:text-[#8E8C84] mt-0.5">
                    {{ notice.author }}
                  </p>
                </td>
                <td class="py-3.5 px-3 whitespace-nowrap">
                  <span
                    :class="[
                      'text-xs font-bold',
                      notice.status === 'PUBLISHED'
                        ? 'text-[#1F6E43] dark:text-[#5AB37D]'
                        : 'text-[#7A7870] dark:text-[#8E8C84]',
                    ]"
                  >
                    {{ notice.status === "PUBLISHED" ? "게시 중" : "임시저장" }}
                  </span>
                </td>
                <td class="py-3.5 px-3 text-right font-mono-num text-xs text-[#575650] dark:text-[#A4A29A] whitespace-nowrap">
                  {{ notice.views.toLocaleString() }}
                </td>
                <td class="py-3.5 px-3 font-mono-num text-xs text-[#575650] dark:text-[#A4A29A] whitespace-nowrap">
                  {{ notice.createdAt.slice(0, 10) }}
                </td>
                <td class="py-3.5 px-4 text-right whitespace-nowrap">
                  <div
                    v-if="editor.deleting === notice.id"
                    class="inline-flex items-center gap-1.5"
                  >
                    <span class="text-[11.5px] text-[#D9381E] font-semibold">삭제할까요?</span>
                    <button
                      type="button"
                      class="px-2 py-1 rounded bg-[#D9381E] text-white text-xs font-bold"
                      @click="remove(notice.id)"
                    >
                      삭제
                    </button>
                    <button
                      type="button"
                      class="px-2 py-1 rounded border border-[#DDD9CE] dark:border-[#32312C] text-xs text-[#575650] dark:text-[#A4A29A]"
                      @click="editor.deleting = null"
                    >
                      취소
                    </button>
                  </div>

                  <div v-else class="inline-flex items-center gap-1.5">
                    <button
                      type="button"
                      class="px-2 py-1 rounded text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926]"
                      @click="togglePin(notice)"
                    >
                      {{ notice.isPinned ? "고정 해제" : "상단 고정" }}
                    </button>
                    <button
                      type="button"
                      class="px-2 py-1 rounded text-xs font-semibold text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926]"
                      @click="toggleStatus(notice)"
                    >
                      {{ notice.status === "PUBLISHED" ? "숨김" : "게시" }}
                    </button>
                    <button
                      type="button"
                      class="p-1.5 rounded text-[#575650] dark:text-[#A4A29A] hover:text-[#171717] dark:hover:text-[#EDEDEA] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926]"
                      aria-label="공지 수정"
                      @click="edit(notice.id)"
                    >
                      <Pencil :stroke-width="1.75" class="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      class="p-1.5 rounded text-[#6E6C64] dark:text-[#8E8C84] hover:text-[#D9381E] hover:bg-[#EFECE4] dark:hover:bg-[#2A2926]"
                      aria-label="공지 삭제"
                      @click="editor.deleting = notice.id"
                    >
                      <Trash2 :stroke-width="1.75" class="w-3.5 h-3.5" />
                    </button>
                  </div>
                </td>
              </tr>

              <tr v-if="state.items.length === 0">
                <td colspan="6" class="py-10 text-center text-xs text-[#6E6C64] dark:text-[#8E8C84]">
                  조건에 맞는 공지사항이 없습니다.
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
      <NoticePager :state="state" @page="load" />
    </fieldset>
  </section>
</template>
