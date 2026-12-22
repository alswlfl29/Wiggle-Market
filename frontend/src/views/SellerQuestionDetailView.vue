<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiDialog, UiStateView, UiTextArea } from '../components/ui';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import { fetchSellerSaleContext } from '../features/seller/api/sellerSaleApi';
import {
  deleteSellerAnswer,
  fetchSellerQuestion,
  isDeletedQuestion,
  saveSellerAnswer,
} from '../features/seller/api/sellerQuestionApi';
import SellerSaleCard from '../features/seller/components/SellerSaleCard.vue';
import { questionListReturnTo } from '../features/seller/utils/sellerQuestionQuery';
import { sellerListError } from '../features/seller/utils/sellerListError';
import { formatDateTimeShort } from '../features/ticketing/utils/formatters';
import { isApiError } from '../types/apiError';
const route = useRoute();
const router = useRouter();
const { currentMember } = useAuthSession();
const saleId = computed(() => String(route.params.saleId));
const questionId = computed(() => String(route.params.questionId));
const returnTo = computed(() => questionListReturnTo(route.query.return_to, saleId.value));
const question = ref<Awaited<ReturnType<typeof fetchSellerQuestion>> | null>(null);
const sale = ref<Awaited<ReturnType<typeof fetchSellerSaleContext>>['sale'] | null>(null);
const visibleQuestion = computed(() =>
  question.value && !isDeletedQuestion(question.value) ? question.value : null,
);
const loading = ref(true);
const error = ref<ReturnType<typeof sellerListError> | null>(null);
const body = ref('');
const fieldError = ref('');
const editing = ref(false);
const retainedDraft = ref(false);
const banner = ref('');
const busy = ref(false);
const deleteOpen = ref(false);
let loadAbort: AbortController | null = null;
let mutationAbort: AbortController | null = null;
async function load() {
  loadAbort?.abort();
  const controller = new AbortController();
  loadAbort = controller;
  loading.value = true;
  question.value = null;
  sale.value = null;
  error.value = null;
  try {
    const [detail, context] = await Promise.all([
      fetchSellerQuestion(saleId.value, questionId.value, controller.signal),
      fetchSellerSaleContext(saleId.value, 'questions', controller.signal),
    ]);
    if (controller.signal.aborted) return;
    question.value = detail;
    sale.value = context.sale;
    if (isDeletedQuestion(detail)) {
      body.value = '';
      retainedDraft.value = false;
      editing.value = false;
      deleteOpen.value = false;
    }
  } catch (cause) {
    if (controller.signal.aborted) return;
    error.value = sellerListError(cause);
    if (error.value.status === 403 || error.value.status === 404) {
      body.value = '';
      retainedDraft.value = false;
    }
  } finally {
    if (loadAbort === controller) {
      loading.value = false;
      loadAbort = null;
    }
  }
}
function goBack() {
  if (window.history.state?.back === returnTo.value) router.back();
  else void router.push(returnTo.value);
}
function login() {
  void router.push({ path: '/seller/login', query: { redirect: route.fullPath } });
}
function errorAction() {
  if (error.value?.status === 401) login();
  else if (error.value?.status === 403) void router.push('/');
  else if (error.value?.status === 404) goBack();
  else void load();
}
function startEdit() {
  if (busy.value) return;
  if (!retainedDraft.value) body.value = visibleQuestion.value?.current_answer?.body ?? '';
  editing.value = true;
  retainedDraft.value = false;
  fieldError.value = '';
  banner.value = '';
}
function cancelEdit() {
  if (busy.value) return;
  editing.value = false;
  retainedDraft.value = false;
  body.value = '';
  fieldError.value = '';
}
async function mutate(remove = false) {
  const current = visibleQuestion.value;
  if (!current || busy.value) return;
  const answerId = current.current_answer?.id ?? null;
  if (remove && !answerId) return;
  fieldError.value = '';
  banner.value = '';
  if (!remove && (!body.value.trim() || body.value.trim().length > 2000)) {
    fieldError.value = '답변은 1~2000자로 입력해 주세요.';
    return;
  }
  const controller = new AbortController();
  mutationAbort = controller;
  busy.value = true;
  try {
    if (remove) await deleteSellerAnswer(answerId!, controller.signal);
    else await saveSellerAnswer(current.id, answerId, body.value, controller.signal);
    if (controller.signal.aborted) return;
    deleteOpen.value = false;
    body.value = '';
    retainedDraft.value = false;
    editing.value = false;
    banner.value = remove ? '답변을 삭제했어요. 다시 답변할 수 있어요.' : '답변을 저장했어요.';
    await load();
  } catch (cause) {
    if (controller.signal.aborted) return;
    deleteOpen.value = false;
    if (isApiError(cause) && (cause.status === 403 || cause.status === 404)) {
      question.value = null;
      sale.value = null;
      body.value = '';
      editing.value = false;
      retainedDraft.value = false;
      error.value = sellerListError(cause);
      return;
    }
    if (isApiError(cause) && cause.code === 'QUESTION_DELETED') {
      question.value = null;
      body.value = '';
      retainedDraft.value = false;
      editing.value = false;
      banner.value = '질문이 삭제되어 답변할 수 없어요.';
      await load();
      return;
    }
    if (!remove) retainedDraft.value = true;
    if (isApiError(cause) && (cause.code === 'ANSWER_EXISTS' || cause.code === 'STATE_CONFLICT')) {
      editing.value = false;
      banner.value =
        '답변 상태가 바뀌었어요. 최신 상태를 확인해 주세요. 입력 내용은 아래에 유지했어요.';
      await load();
      return;
    }
    if (isApiError(cause) && cause.status === 400) {
      fieldError.value =
        cause.fields.find((field) => field.field === 'body')?.message ??
        '답변 내용을 확인해 주세요.';
    }
    banner.value =
      isApiError(cause) && cause.status === 401
        ? '로그인이 만료되었어요. 다시 로그인해 주세요.'
        : '요청을 완료하지 못했어요. 입력 내용은 유지되니 다시 시도해 주세요.';
  } finally {
    if (mutationAbort === controller) {
      busy.value = false;
      mutationAbort = null;
    }
  }
}
function reset() {
  mutationAbort?.abort();
  mutationAbort = null;
  busy.value = false;
  body.value = '';
  editing.value = false;
  retainedDraft.value = false;
  banner.value = '';
  fieldError.value = '';
  deleteOpen.value = false;
  void load();
}
watch(() => [saleId.value, questionId.value], reset, { immediate: true });
watch(currentMember, reset);
onBeforeUnmount(() => {
  loadAbort?.abort();
  mutationAbort?.abort();
});
</script>
<template>
  <section class="seller-question-detail">
    <h1>Q&A 답변</h1>
    <UiButton variant="text" size="small" @click="goBack">이 상품의 Q&A 목록</UiButton>
    <p v-if="banner" role="alert">{{ banner }}</p>
    <UiButton v-if="banner.includes('로그인')" variant="outlined" @click="login"
      >업체 로그인</UiButton
    >
    <UiStateView v-if="loading" state="loading" title="문의를 불러오는 중" />
    <UiStateView v-else-if="error" v-bind="error" @action="errorAction" />
    <template v-else-if="question">
      <SellerSaleCard v-if="sale" :sale="sale" />
      <UiStateView
        v-if="isDeletedQuestion(question)"
        state="empty"
        title="삭제된 문의예요"
        description="삭제된 문의와 답변 원문은 확인할 수 없어요."
        action-label="질문 목록으로"
        @action="goBack"
      />
      <template v-else-if="visibleQuestion">
        <UiBadge
          :label="visibleQuestion.answer_status === 'ANSWERED' ? '답변 완료' : '답변 대기'"
          :tone="visibleQuestion.answer_status === 'ANSWERED' ? 'positive' : 'neutral'"
        />
        <article>
          <h2>{{ visibleQuestion.title }}</h2>
          <p>
            {{ visibleQuestion.author.nickname }} ·
            {{ formatDateTimeShort(visibleQuestion.created_at) }}
          </p>
          <p class="seller-question-detail__body">{{ visibleQuestion.body }}</p>
        </article>
        <section v-if="visibleQuestion.current_answer && !editing" aria-label="현재 업체 답변">
          <h2>{{ sale?.seller.display_name }}의 답변</h2>
          <p class="seller-question-detail__body">{{ visibleQuestion.current_answer.body }}</p>
          <p>{{ formatDateTimeShort(visibleQuestion.current_answer.updated_at) }} 답변</p>
          <div class="seller-question-detail__actions">
            <UiButton variant="outlined" :disabled="busy" @click="startEdit">내 답변 수정</UiButton>
            <UiButton variant="text" tone="danger" :disabled="busy" @click="deleteOpen = true"
              >내 답변 삭제</UiButton
            >
          </div>
        </section>
        <form v-else @submit.prevent="mutate()">
          <UiTextArea
            v-model="body"
            label="업체 답변"
            required
            :maxlength="2000"
            show-count
            :rows="6"
            :disabled="busy"
            :error="fieldError"
          />
          <p>질문 작성자와 해당 판매업체만 확인할 수 있어요.</p>
          <div class="seller-question-detail__actions">
            <UiButton v-if="editing" variant="outlined" :disabled="busy" @click="cancelEdit"
              >수정 취소</UiButton
            >
            <UiButton type="submit" :loading="busy">{{
              editing ? '내 답변 수정 저장' : '답변 등록'
            }}</UiButton>
          </div>
        </form>
        <UiTextArea
          v-if="retainedDraft && visibleQuestion.current_answer && !editing"
          :model-value="body"
          label="저장하지 못한 답변"
          readonly
          :rows="4"
          hint="입력 내용을 확인한 뒤 내 답변 수정을 선택해 주세요."
        />
        <UiDialog
          v-model:open="deleteOpen"
          title="답변을 삭제할까요?"
          description="삭제 후 답변 대기 상태로 돌아가며 다시 답변할 수 있어요."
          confirm-label="삭제하기"
          cancel-label="취소"
          confirm-tone="danger"
          :loading="busy"
          @confirm="mutate(true)"
        />
      </template>
    </template>
  </section>
</template>
<style scoped>
.seller-question-detail,
article,
section[aria-label],
form {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: var(--wm-space-4);
}
h1,
h2,
p {
  margin: 0;
}
h1 {
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
}
h2 {
  font-size: var(--wm-text-body-size);
}
p {
  color: var(--wm-color-sub);
}
.seller-question-detail__body {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  color: var(--wm-color-ink);
}
.seller-question-detail__actions {
  display: flex;
  gap: var(--wm-space-2);
}
.seller-question-detail__actions > * {
  flex: 1;
}
</style>
