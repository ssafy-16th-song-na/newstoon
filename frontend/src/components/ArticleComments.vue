<script setup>
import { computed, ref, watch } from "vue";
import { Trash2 } from "lucide-vue-next";
import { checkComment } from "../comments.js";
import { INITIAL_COMMENTS } from "../data/mockToons.js";

const props = defineProps({
  toonId: { type: String, required: true },
  comments: { type: Object, required: true },
});

const thread = computed(() => props.comments.state.threads[props.toonId]);
const items = computed(() => thread.value?.items ?? INITIAL_COMMENTS[props.toonId] ?? []);
const signedIn = computed(() => props.comments.state.signedIn && !!thread.value);
const draft = computed(() => checkComment(thread.value?.draft ?? ""));
const confirming = ref(null);
watch(thread, () => { confirming.value = null; });

function remove(id) {
  confirming.value = null;
  props.comments.remove(props.toonId, id);
}
</script>

<template>
  <div class="flex flex-col space-y-4 text-[13px] text-[#575650] dark:text-[#B5B3AC]">
    <p v-if="!thread">예시 기사입니다. 공개 기사에서 댓글을 남길 수 있습니다.</p>
    <button
      v-else-if="!signedIn" type="button"
      class="rounded-md border border-[#DDD9CE] dark:border-[#32312C] py-2.5 font-bold hover:underline"
      @click="comments.login()"
    >
      로그인하고 댓글 남기기
    </button>
    <form v-else class="space-y-2" @submit.prevent="comments.submit(toonId)">
      <textarea
        v-model="thread.draft"
        aria-label="댓글 내용"
        rows="2"
        :disabled="thread.pending === 'POST'"
        placeholder="기사를 읽고 든 생각을 한 줄로 남겨보세요 (최대 300자)"
        class="w-full rounded-md border border-[#DDD9CE] dark:border-[#32312C] bg-[#FAF9F6] dark:bg-[#201F1C] px-3 py-2.5 text-[13px] text-[#171717] dark:text-[#EDEDEA] placeholder:text-[#8E8C84] focus:border-[#171717] dark:focus:border-[#8E8C84] focus:outline-none resize-none"
      />
      <div class="flex items-center justify-between">
        <span class="font-mono-num text-[11px] text-[#7A7870] dark:text-[#8E8C84]">
          {{ draft.length }} / 300자
        </span>
        <button
          type="submit"
          :disabled="!!draft.error || !!thread.pending"
          class="px-3.5 py-1.5 rounded-md bg-[#171717] dark:bg-[#EDEDEA] hover:bg-[#D9381E] dark:hover:bg-[#D9381E] dark:hover:text-white disabled:bg-[#DDD9CE] dark:disabled:bg-[#2E2D29] text-[#F6F5F0] dark:text-[#141413] text-[12px] font-bold transition-colors"
        >
          {{ thread.pending === 'POST' ? '등록 중…' : '댓글 남기기' }}
        </button>
      </div>
      <p v-if="thread.draft && draft.error" role="alert" class="text-xs text-[#BD3421] dark:text-orange-300">
        {{ draft.error }}
      </p>
    </form>

    <div
      v-if="thread" role="status"
      class="sticky top-0 bg-white dark:bg-[#1C1B19] py-1 empty:hidden"
    >
      <p v-if="thread.notice">{{ thread.notice }}</p>
      <p v-if="thread.pending === 'GET'">댓글을 불러오는 중입니다.</p>
      <p v-else-if="thread.pending === 'DELETE'">댓글을 삭제하는 중입니다.</p>
      <div v-else-if="thread.error" class="space-y-2">
        <p class="text-[#BD3421] dark:text-orange-300">{{ thread.error }}</p>
        <button type="button" class="font-bold underline" @click="comments.load(toonId, thread.retryPage)">
          목록 다시 불러오기
        </button>
      </div>
    </div>
    <div
      v-if="!items.length && (!thread || (thread.total === 0 && !thread.pending && !thread.error))"
      class="rounded-lg border border-dashed border-[#D5D2C8] dark:border-[#363530] p-8 text-center space-y-1"
    >
      <p class="text-[13.5px] font-bold text-[#171717] dark:text-[#EDEDEA]">
        아직 남겨진 댓글이 없습니다
      </p>
      <p v-if="thread" class="text-[12px] text-[#6E6C64] dark:text-[#8E8C84]">
        이 기사에 대한 첫 번째 의견을 적어보세요.
      </p>
    </div>
    <div v-else class="divide-y divide-[#E8E5DC] dark:divide-[#2A2926]">
      <div v-for="c in items" :key="c.id" class="py-3 space-y-1.5">
        <div class="flex items-center justify-between text-[12px]">
          <div class="flex items-center gap-2 min-w-0">
            <span class="font-bold text-[#171717] dark:text-[#EDEDEA] wrap-anywhere">{{ c.author }}</span>
            <span class="text-[#9A9890]" aria-hidden="true">·</span>
            <span class="text-[11.5px] text-[#7A7870] dark:text-[#8E8C84] shrink-0">
              {{ c.createdAt.replace("T", " ").slice(0, 16) }}
            </span>
          </div>
          <button
            v-if="signedIn && c.isMine"
            type="button"
            :disabled="!!thread.pending"
            class="text-[#8E8C84] hover:text-[#D9381E] transition-colors p-1"
            aria-label="내 댓글 삭제"
            @click="confirming = c.id"
          >
            <Trash2 :stroke-width="1.75" class="w-3.5 h-3.5" />
          </button>
        </div>
        <p class="text-[13px] text-[#2E2D2A] dark:text-[#D7D5CE] leading-relaxed whitespace-pre-wrap wrap-anywhere">{{ c.content }}</p>
        <div v-if="confirming === c.id && signedIn && c.isMine" class="flex gap-3 items-center text-xs">
          <span class="mr-auto">이 댓글을 삭제할까요?</span>
          <button type="button" @click="confirming = null">취소</button>
          <button type="button" class="font-bold text-[#BD3421] dark:text-orange-300"
            :disabled="!!thread.pending" @click="remove(c.id)">삭제 확인</button>
        </div>
      </div>
    </div>
    <button
      v-if="thread && thread.next !== null && !thread.error"
      type="button" class="py-2 font-bold hover:underline"
      :disabled="!!thread.pending" @click="comments.load(toonId, thread.next)"
    >
      댓글 더 보기
    </button>
  </div>
</template>
