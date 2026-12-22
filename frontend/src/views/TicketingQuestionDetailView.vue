<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  UiBadge,
  UiButton,
  UiDialog,
  UiStateView,
  UiStickyActionBar,
  UiTextArea,
  UiTextField,
} from '../components/ui';
import { fetchSaleDetail } from '../features/ticketing/api/saleDetailApi';
import {
  deleteProductQuestion,
  fetchProductQuestionDetail,
  updateProductQuestion,
} from '../features/ticketing/api/saleQnaApi';
import SaleQnaProductCard from '../features/ticketing/components/SaleQnaProductCard.vue';
import {
  clearQuestionDraft,
  editQuestionDraftKey,
  loadQuestionDraft,
  saveQuestionDraft,
} from '../features/ticketing/store/qnaDraftStore';
import type { ProductQuestion, SaleDetail } from '../features/ticketing/types';
import { formatDateYmd } from '../features/ticketing/utils/formatters';
import {
  getQuestionAnswerStatusBadge,
  mapQuestionFieldErrors,
  QUESTION_BODY_MAX_LENGTH,
  QUESTION_TITLE_MAX_LENGTH,
  validateQuestionInput,
  type QuestionFormErrors,
} from '../features/ticketing/utils/qnaValidation';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();

const routeSaleId = computed(() => String(route.params.id ?? ''));
const questionId = computed(() => String(route.params.questionId ?? ''));
const editDraftKey = computed(() => editQuestionDraftKey(questionId.value));

const question = ref<ProductQuestion | null>(null);
const sale = ref<SaleDetail | null>(null);
const loading = ref(true);
const pageError = ref<{
  kind: 'auth' | 'not_found' | 'error';
  title: string;
  description: string;
} | null>(null);

const isEditing = ref(false);
const editTitle = ref('');
const editBody = ref('');
const restoredEditDraft = ref(false);
const editFieldErrors = ref<QuestionFormErrors>({});
const actionBanner = ref<{
  tone: 'info' | 'error';
  message: string;
  requireLogin?: boolean;
} | null>(null);
const saving = ref(false);

const deleteDialogOpen = ref(false);
const deleting = ref(false);

let loadAbort: AbortController | null = null;
let mutationAbort: AbortController | null = null;

const resolvedSaleId = computed(() => question.value?.sale_id || routeSaleId.value);
const qnaListPath = computed(
  () => `/ticketing/${encodeURIComponent(resolvedSaleId.value)}?tab=qna`,
);

const statusBadge = computed(() =>
  question.value ? getQuestionAnswerStatusBadge(question.value.answer_status) : null,
);

const sellerAnswerHeading = computed(() => {
  const sellerName = sale.value?.seller.display_name;
  return sellerName ? `${sellerName}의 답변` : '판매업체의 답변';
});

function restoreEditDraftIfEligible(loadedQuestion: ProductQuestion) {
  const draft = loadQuestionDraft(editDraftKey.value);
  if (!draft) {
    return;
  }
  if (!loadedQuestion.can_edit) {
    clearQuestionDraft(editDraftKey.value);
    return;
  }
  isEditing.value = true;
  editTitle.value = draft.title;
  editBody.value = draft.body;
  restoredEditDraft.value = true;
}

async function loadQuestionDetail(silent = false) {
  if (!questionId.value) {
    loading.value = false;
    pageError.value = {
      kind: 'not_found',
      title: '문의를 찾을 수 없어요',
      description: '삭제되었거나 접근할 수 없는 문의예요.',
    };
    return;
  }

  loadAbort?.abort();
  loadAbort = new AbortController();
  const signal = loadAbort.signal;

  if (!silent) {
    loading.value = true;
    pageError.value = null;
  }

  try {
    const [questionResult, saleResult] = await Promise.allSettled([
      fetchProductQuestionDetail(questionId.value, signal),
      routeSaleId.value ? fetchSaleDetail(routeSaleId.value, signal) : Promise.resolve(null),
    ]);

    if (saleResult.status === 'fulfilled' && saleResult.value) {
      sale.value = saleResult.value;
    }

    if (questionResult.status === 'rejected') {
      throw questionResult.reason;
    }

    question.value = questionResult.value;
    pageError.value = null;

    if (!silent) {
      restoreEditDraftIfEligible(questionResult.value);
    }
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    if (!silent) {
      question.value = null;
    }
    if (isApiError(error) && error.isUnauthorized) {
      pageError.value = {
        kind: 'auth',
        title: '내 문의를 확인하려면 로그인해 주세요',
        description: '상품 문의는 작성자 본인과 해당 판매업체만 확인할 수 있어요.',
      };
      return;
    }
    if (
      isApiError(error) &&
      (error.status === 404 || error.status === 403 || error.code === 'RESOURCE_NOT_FOUND')
    ) {
      pageError.value = {
        kind: 'not_found',
        title: '문의를 찾을 수 없어요',
        description: '삭제되었거나 접근할 수 없는 문의예요.',
      };
      return;
    }
    pageError.value = {
      kind: 'error',
      title: '문의 정보를 불러오지 못했어요',
      description:
        isApiError(error) && error.message
          ? error.message
          : '연결 상태를 확인한 뒤 다시 시도해 주세요.',
    };
  } finally {
    loading.value = false;
  }
}

function startEdit() {
  if (!question.value || !question.value.can_edit) {
    return;
  }
  actionBanner.value = null;
  editFieldErrors.value = {};
  restoredEditDraft.value = false;
  editTitle.value = question.value.title;
  editBody.value = question.value.body;
  isEditing.value = true;
}

function cancelEdit() {
  if (saving.value) {
    return;
  }
  isEditing.value = false;
  editFieldErrors.value = {};
  restoredEditDraft.value = false;
  actionBanner.value = null;
  clearQuestionDraft(editDraftKey.value);
}

function goToLogin() {
  if (isEditing.value && (editTitle.value.length > 0 || editBody.value.length > 0)) {
    saveQuestionDraft(editDraftKey.value, editTitle.value, editBody.value);
  }
  void router.push(`/login?redirect=${encodeURIComponent(route.fullPath)}`);
}

function goToQnaList() {
  void router.push(qnaListPath.value);
}

async function handleSaveEdit() {
  if (saving.value || !question.value) {
    return;
  }

  actionBanner.value = null;
  const validation = validateQuestionInput(editTitle.value, editBody.value);
  editFieldErrors.value = validation.errors;
  if (!validation.valid) {
    return;
  }

  saving.value = true;
  mutationAbort?.abort();
  mutationAbort = new AbortController();

  try {
    const updated = await updateProductQuestion(
      question.value.id,
      {
        title: validation.trimmedTitle,
        body: validation.trimmedBody,
      },
      mutationAbort.signal,
    );

    question.value = updated;
    isEditing.value = false;
    restoredEditDraft.value = false;
    clearQuestionDraft(editDraftKey.value);
    actionBanner.value = {
      tone: 'info',
      message: '문의를 수정했어요.',
    };
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }

    if (isApiError(error) && error.isUnauthorized) {
      saveQuestionDraft(editDraftKey.value, editTitle.value, editBody.value);
      actionBanner.value = {
        tone: 'error',
        message:
          '로그인이 만료되었어요. 입력한 수정 내용은 보관되며, 다시 로그인하면 이어서 저장할 수 있어요.',
        requireLogin: true,
      };
      return;
    }

    if (
      isApiError(error) &&
      (error.status === 409 ||
        error.code === 'QUESTION_ALREADY_ANSWERED' ||
        error.code === 'STATE_CONFLICT')
    ) {
      isEditing.value = false;
      restoredEditDraft.value = false;
      clearQuestionDraft(editDraftKey.value);
      actionBanner.value = {
        tone: 'error',
        message: '판매업체 답변이 등록되어 문의를 수정할 수 없어요. 최신 상태를 불러왔어요.',
      };
      await loadQuestionDetail(true);
      return;
    }

    if (isApiError(error) && error.status === 400) {
      const mapped = mapQuestionFieldErrors(error.fields);
      if (mapped.title || mapped.body) {
        editFieldErrors.value = mapped;
      }
      actionBanner.value = {
        tone: 'error',
        message: error.message || '입력한 문의 제목과 내용을 다시 확인해 주세요.',
      };
      return;
    }

    if (isApiError(error) && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
      clearQuestionDraft(editDraftKey.value);
      isEditing.value = false;
      question.value = null;
      pageError.value = {
        kind: 'not_found',
        title: '문의를 찾을 수 없어요',
        description: '이미 삭제되었거나 접근할 수 없는 문의예요.',
      };
      return;
    }

    saveQuestionDraft(editDraftKey.value, editTitle.value, editBody.value);
    actionBanner.value = {
      tone: 'error',
      message:
        isApiError(error) && error.message
          ? error.message
          : '문의를 수정하지 못했어요. 입력 내용은 유지되니 잠시 후 다시 시도해 주세요.',
    };
  } finally {
    saving.value = false;
  }
}

function openDeleteDialog() {
  if (!question.value || !question.value.can_delete || deleting.value) {
    return;
  }
  deleteDialogOpen.value = true;
}

async function confirmDelete() {
  if (!question.value || deleting.value) {
    return;
  }

  deleting.value = true;
  actionBanner.value = null;
  mutationAbort?.abort();
  mutationAbort = new AbortController();

  try {
    await deleteProductQuestion(question.value.id, mutationAbort.signal);
    clearQuestionDraft(editDraftKey.value);
    deleteDialogOpen.value = false;
    await router.replace(
      `/ticketing/${encodeURIComponent(resolvedSaleId.value)}?tab=qna&qnaNotice=deleted`,
    );
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    deleteDialogOpen.value = false;

    if (isApiError(error) && error.isUnauthorized) {
      actionBanner.value = {
        tone: 'error',
        message: '로그인이 만료되었어요. 다시 로그인한 뒤 삭제해 주세요.',
        requireLogin: true,
      };
      return;
    }

    if (isApiError(error) && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
      clearQuestionDraft(editDraftKey.value);
      question.value = null;
      pageError.value = {
        kind: 'not_found',
        title: '문의를 찾을 수 없어요',
        description: '이미 삭제되었거나 접근할 수 없는 문의예요.',
      };
      return;
    }

    actionBanner.value = {
      tone: 'error',
      message:
        isApiError(error) && error.message
          ? error.message
          : '문의를 삭제하지 못했어요. 잠시 후 다시 시도해 주세요.',
    };
  } finally {
    deleting.value = false;
  }
}

watch([editTitle, editBody], ([nextTitle, nextBody]) => {
  if (editFieldErrors.value.title && nextTitle.trim().length > 0) {
    editFieldErrors.value = { ...editFieldErrors.value, title: undefined };
  }
  if (editFieldErrors.value.body && nextBody.trim().length > 0) {
    editFieldErrors.value = { ...editFieldErrors.value, body: undefined };
  }
  if (!isEditing.value || !questionId.value) {
    return;
  }
  saveQuestionDraft(editDraftKey.value, nextTitle, nextBody);
});

watch(
  questionId,
  () => {
    isEditing.value = false;
    restoredEditDraft.value = false;
    actionBanner.value = null;
    editFieldErrors.value = {};
    deleteDialogOpen.value = false;
    void loadQuestionDetail();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  loadAbort?.abort();
  mutationAbort?.abort();
});
</script>

<template>
  <div class="wm-qna-detail" data-testid="question-detail-view">
    <UiStateView
      v-if="loading"
      state="loading"
      title="문의 상세를 불러오는 중"
      description="내가 작성한 문의와 답변을 확인하고 있어요."
      :skeleton-count="2"
    />

    <UiStateView
      v-else-if="pageError"
      :state="pageError.kind === 'error' ? 'error' : 'empty'"
      :title="pageError.title"
      :description="pageError.description"
      :action-label="
        pageError.kind === 'auth'
          ? '로그인하기'
          : pageError.kind === 'not_found'
            ? '상품 Q&A로 돌아가기'
            : '다시 시도'
      "
      :data-testid="`question-detail-${pageError.kind}`"
      @action="
        pageError.kind === 'auth'
          ? goToLogin()
          : pageError.kind === 'not_found'
            ? goToQnaList()
            : loadQuestionDetail()
      "
    />

    <template v-else-if="question">
      <SaleQnaProductCard v-if="sale" :sale="sale" />

      <div
        v-if="actionBanner"
        class="wm-qna-banner"
        :class="actionBanner.tone === 'error' ? 'wm-qna-banner--error' : 'wm-qna-banner--info'"
        :role="actionBanner.tone === 'error' ? 'alert' : 'status'"
        data-testid="question-action-banner"
      >
        <p class="wm-qna-banner__text">{{ actionBanner.message }}</p>
        <div v-if="actionBanner.requireLogin" class="wm-qna-banner__actions">
          <UiButton
            variant="solid"
            tone="brand"
            size="small"
            data-testid="question-detail-relogin-button"
            @click="goToLogin"
          >
            다시 로그인하기
          </UiButton>
        </div>
      </div>

      <!-- 상태 배지 -->
      <div class="wm-qna-detail__status">
        <UiBadge
          v-if="statusBadge"
          :label="statusBadge.label"
          :tone="statusBadge.tone"
          :variant="statusBadge.variant"
          size="medium"
          data-testid="question-status-badge"
        />
      </div>

      <!-- 인라인 수정 모드 -->
      <section v-if="isEditing" class="wm-qna-edit-section" data-testid="question-edit-form">
        <div
          v-if="restoredEditDraft"
          class="wm-qna-banner wm-qna-banner--info"
          role="status"
          data-testid="question-edit-draft-restored"
        >
          <p class="wm-qna-banner__text">이전에 수정하던 내용을 불러왔어요.</p>
        </div>

        <form class="wm-qna-form" novalidate @submit.prevent="handleSaveEdit">
          <UiTextField
            v-model="editTitle"
            name="edit-title"
            label="문의 제목"
            placeholder="문의 제목을 입력해 주세요."
            :required="true"
            :maxlength="QUESTION_TITLE_MAX_LENGTH"
            :error="editFieldErrors.title"
            :disabled="saving"
            clearable
            data-testid="question-edit-title-field"
          />

          <UiTextArea
            v-model="editBody"
            name="edit-body"
            label="문의 내용"
            placeholder="문의 내용을 입력해 주세요."
            :required="true"
            :rows="6"
            :maxlength="QUESTION_BODY_MAX_LENGTH"
            :show-count="true"
            :error="editFieldErrors.body"
            :disabled="saving"
            data-testid="question-edit-body-field"
          />

          <div class="wm-qna-edit-actions">
            <UiButton
              variant="outlined"
              tone="neutral"
              full-width
              :disabled="saving"
              data-testid="question-edit-cancel-button"
              @click="cancelEdit"
            >
              취소
            </UiButton>
            <UiButton
              type="submit"
              variant="solid"
              tone="brand"
              full-width
              :loading="saving"
              loading-label="저장 중"
              data-testid="question-edit-save-button"
            >
              수정 저장
            </UiButton>
          </div>
        </form>
      </section>

      <!-- 읽기 모드 (B01QP / B01QA) -->
      <template v-else>
        <section class="wm-qna-question" aria-labelledby="question-detail-title">
          <h1
            id="question-detail-title"
            class="wm-qna-question__title"
            data-testid="question-title"
          >
            {{ question.title }}
          </h1>
          <div class="wm-qna-question__meta">
            <span>{{ formatDateYmd(question.created_at) }}</span>
            <span>내가 작성한 문의</span>
          </div>

          <div class="wm-qna-block">
            <h2 class="wm-qna-block__title">문의 내용</h2>
            <p class="wm-qna-block__body" data-testid="question-body">{{ question.body }}</p>
          </div>
        </section>

        <!-- 답변 완료 (B01QA) -->
        <section
          v-if="question.answer_status === 'ANSWERED' && question.current_answer"
          class="wm-qna-answer"
          aria-labelledby="question-answer-heading"
          data-testid="question-answer-section"
        >
          <div class="wm-qna-answer__header">
            <h2 id="question-answer-heading" class="wm-qna-block__title">
              {{ sellerAnswerHeading }}
            </h2>
            <span class="wm-qna-answer__date">
              {{ formatDateYmd(question.current_answer.updated_at) }}
            </span>
          </div>
          <p class="wm-qna-block__body" data-testid="question-answer-body">
            {{ question.current_answer.body }}
          </p>
        </section>

        <!-- 답변 대기 (B01QP) -->
        <section
          v-else
          class="wm-qna-waiting"
          aria-labelledby="question-waiting-heading"
          data-testid="question-waiting-section"
        >
          <h2 id="question-waiting-heading" class="wm-qna-block__title">답변을 기다리고 있어요</h2>
          <p class="wm-qna-block__desc">판매업체가 답변하면 여기서 확인할 수 있어요.</p>
        </section>

        <!-- 수정 / 삭제 액션 -->
        <section class="wm-qna-manage" aria-label="문의 관리">
          <p
            v-if="!question.can_edit"
            class="wm-qna-manage__notice"
            data-testid="question-edit-restricted-notice"
          >
            답변이 등록된 문의는 수정할 수 없어요.
          </p>

          <div class="wm-qna-manage__actions">
            <UiButton
              v-if="question.can_edit"
              variant="text"
              tone="neutral"
              size="medium"
              data-testid="question-edit-button"
              @click="startEdit"
            >
              문의 수정
            </UiButton>
            <UiButton
              v-if="question.can_delete"
              variant="text"
              tone="danger"
              size="medium"
              data-testid="question-delete-button"
              @click="openDeleteDialog"
            >
              문의 삭제
            </UiButton>
          </div>
        </section>
      </template>

      <!-- 삭제 확인 다이얼로그 -->
      <UiDialog
        v-model:open="deleteDialogOpen"
        title="문의를 삭제할까요?"
        description="삭제한 문의와 연결된 답변 원문은 복구할 수 없어요."
        confirm-label="삭제하기"
        cancel-label="취소"
        confirm-tone="danger"
        :loading="deleting"
        loading-label="삭제 중"
        data-testid="question-delete-dialog"
        @confirm="confirmDelete"
      />

      <!-- 하단 고정 CTA -->
      <UiStickyActionBar aria-label="상품 Q&A 이동">
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="question-back-to-qna-button"
          @click="goToQnaList"
        >
          상품 Q&amp;A로 돌아가기
        </UiButton>
      </UiStickyActionBar>
    </template>
  </div>
</template>

<style scoped>
.wm-qna-detail {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-qna-detail__status {
  display: flex;
  align-items: center;
}

.wm-qna-banner {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-md);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-qna-banner--info {
  border: 1px solid var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
}

.wm-qna-banner--error {
  border: 1px solid var(--wm-color-error);
  background-color: #fff5f5;
}

.wm-qna-banner__text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  font-weight: 600;
  word-break: keep-all;
}

.wm-qna-banner__actions {
  display: flex;
  gap: var(--wm-space-2);
}

.wm-qna-question {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-qna-question__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-qna-question__meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-qna-block {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding-top: var(--wm-space-3);
}

.wm-qna-block__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-qna-block__body {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-sub);
  white-space: pre-wrap;
  word-break: break-word;
}

.wm-qna-block__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-qna-answer,
.wm-qna-waiting {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding-top: var(--wm-space-4);
  border-top: 1px solid var(--wm-color-line);
}

.wm-qna-answer__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-qna-answer__date {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-muted);
}

.wm-qna-manage {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--wm-space-2);
  padding-top: var(--wm-space-3);
}

.wm-qna-manage__notice {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-muted);
  text-align: center;
}

.wm-qna-manage__actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--wm-space-3);
}

.wm-qna-edit-section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-qna-form {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-qna-edit-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--wm-space-2);
}
</style>
