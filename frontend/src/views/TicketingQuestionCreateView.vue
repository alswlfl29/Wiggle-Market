<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  UiButton,
  UiStateView,
  UiStickyActionBar,
  UiTextArea,
  UiTextField,
} from '../components/ui';
import { fetchSaleDetail } from '../features/ticketing/api/saleDetailApi';
import { createProductQuestion } from '../features/ticketing/api/saleQnaApi';
import SaleQnaProductCard from '../features/ticketing/components/SaleQnaProductCard.vue';
import {
  clearQuestionDraft,
  createQuestionDraftKey,
  loadQuestionDraft,
  saveQuestionDraft,
} from '../features/ticketing/store/qnaDraftStore';
import type { SaleDetail } from '../features/ticketing/types';
import {
  isUncertainSubmitError,
  mapQuestionFieldErrors,
  QUESTION_BODY_MAX_LENGTH,
  QUESTION_TITLE_MAX_LENGTH,
  validateQuestionInput,
  type QuestionFormErrors,
} from '../features/ticketing/utils/qnaValidation';
import { useUnsavedChangesGuard } from '../lib/navigation';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();

const saleId = computed(() => String(route.params.id ?? ''));
const draftKey = computed(() => createQuestionDraftKey(saleId.value));
const qnaListPath = computed(() => `/ticketing/${encodeURIComponent(saleId.value)}?tab=qna`);

const sale = ref<SaleDetail | null>(null);
const loading = ref(true);
const loadError = ref<{ type: 'empty' | 'error'; title: string; description: string } | null>(null);

const title = ref('');
const body = ref('');
const restoredFromDraft = ref(false);
const fieldErrors = ref<QuestionFormErrors>({});
const submitError = ref<string | null>(null);
const authExpiredOnSubmit = ref(false);
const uncertainSubmit = ref(false);
const submitting = ref(false);

let saleAbort: AbortController | null = null;
let submitAbort: AbortController | null = null;

const isGuestViewer = computed(() => Boolean(sale.value && !sale.value.viewer));
const isNonMemberRole = computed(() =>
  Boolean(sale.value?.viewer?.role && sale.value.viewer.role !== 'MEMBER'),
);
const isFormDirty = computed(
  () =>
    !loading.value &&
    !loadError.value &&
    !isGuestViewer.value &&
    !isNonMemberRole.value &&
    (title.value.trim().length > 0 || body.value.trim().length > 0),
);

const { allowNextNavigation } = useUnsavedChangesGuard(isFormDirty, {
  shouldBypass: (to) => to.path === '/login',
});

function restoreDraftIfPresent() {
  if (!saleId.value) {
    return;
  }
  const draft = loadQuestionDraft(draftKey.value);
  if (draft && (draft.title.length > 0 || draft.body.length > 0)) {
    title.value = draft.title;
    body.value = draft.body;
    restoredFromDraft.value = true;
  } else {
    title.value = '';
    body.value = '';
    restoredFromDraft.value = false;
  }
}

async function loadSale() {
  if (!saleId.value) {
    loading.value = false;
    loadError.value = {
      type: 'empty',
      title: '상품을 찾을 수 없어요',
      description: '올바른 상품 경로인지 확인해 주세요.',
    };
    return;
  }

  saleAbort?.abort();
  saleAbort = new AbortController();
  loading.value = true;
  loadError.value = null;

  try {
    sale.value = await fetchSaleDetail(saleId.value, saleAbort.signal);
    restoreDraftIfPresent();
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    sale.value = null;
    if (isApiError(error) && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
      loadError.value = {
        type: 'empty',
        title: '상품을 찾을 수 없어요',
        description: '삭제되었거나 존재하지 않는 상품이에요.',
      };
    } else {
      loadError.value = {
        type: 'error',
        title: '상품 정보를 불러오지 못했어요',
        description:
          isApiError(error) && error.message
            ? error.message
            : '연결 상태를 확인한 뒤 다시 시도해 주세요.',
      };
    }
  } finally {
    loading.value = false;
  }
}

function goToLogin() {
  if (title.value.length > 0 || body.value.length > 0) {
    saveQuestionDraft(draftKey.value, title.value, body.value);
  }
  allowNextNavigation();
  void router.push(`/login?redirect=${encodeURIComponent(route.fullPath)}`);
}

function goToQnaList() {
  allowNextNavigation();
  void router.push(qnaListPath.value);
}

async function handleSubmit() {
  if (submitting.value || !saleId.value) {
    return;
  }

  submitError.value = null;
  authExpiredOnSubmit.value = false;
  uncertainSubmit.value = false;

  const validation = validateQuestionInput(title.value, body.value);
  fieldErrors.value = validation.errors;
  if (!validation.valid) {
    return;
  }

  submitting.value = true;
  submitAbort?.abort();
  submitAbort = new AbortController();

  try {
    const created = await createProductQuestion(
      saleId.value,
      {
        title: validation.trimmedTitle,
        body: validation.trimmedBody,
      },
      submitAbort.signal,
    );

    clearQuestionDraft(draftKey.value);
    allowNextNavigation();
    await router.replace(
      `/ticketing/${encodeURIComponent(saleId.value)}/questions/${encodeURIComponent(created.id)}`,
    );
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }

    // 실패 시 입력값을 유지하고 임시 저장한다.
    saveQuestionDraft(draftKey.value, title.value, body.value);

    if (isApiError(error) && error.isUnauthorized) {
      authExpiredOnSubmit.value = true;
      submitError.value =
        '로그인이 만료되었어요. 입력한 내용은 보관되며, 다시 로그인하면 이어서 등록할 수 있어요.';
      return;
    }

    if (isApiError(error) && error.status === 403) {
      submitError.value = '일반 회원 계정에서만 상품 문의를 등록할 수 있어요.';
      return;
    }

    if (isApiError(error) && error.status === 400) {
      const mapped = mapQuestionFieldErrors(error.fields);
      if (mapped.title || mapped.body) {
        fieldErrors.value = mapped;
      }
      submitError.value = error.message || '입력한 문의 제목과 내용을 다시 확인해 주세요.';
      return;
    }

    if (isApiError(error) && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
      submitError.value = '상품을 찾을 수 없어 문의를 등록할 수 없어요.';
      return;
    }

    if (isApiError(error) && isUncertainSubmitError(error)) {
      uncertainSubmit.value = true;
      submitError.value =
        '요청 결과를 확인하지 못했어요. 이미 등록되었을 수 있으니 내 문의 목록을 먼저 확인해 주세요.';
      return;
    }

    submitError.value =
      isApiError(error) && error.message
        ? error.message
        : '문의를 등록하지 못했어요. 잠시 후 다시 시도해 주세요.';
  } finally {
    submitting.value = false;
  }
}

watch([title, body], ([nextTitle, nextBody]) => {
  if (fieldErrors.value.title && nextTitle.trim().length > 0) {
    fieldErrors.value = { ...fieldErrors.value, title: undefined };
  }
  if (fieldErrors.value.body && nextBody.trim().length > 0) {
    fieldErrors.value = { ...fieldErrors.value, body: undefined };
  }
  if (!saleId.value || loading.value || isGuestViewer.value) {
    return;
  }
  if (nextTitle.length > 0 || nextBody.length > 0) {
    saveQuestionDraft(draftKey.value, nextTitle, nextBody);
  } else {
    clearQuestionDraft(draftKey.value);
  }
});

watch(
  saleId,
  () => {
    submitError.value = null;
    authExpiredOnSubmit.value = false;
    uncertainSubmit.value = false;
    fieldErrors.value = {};
    void loadSale();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  saleAbort?.abort();
  submitAbort?.abort();
});
</script>

<template>
  <div class="wm-qna-create" data-testid="question-create-view">
    <UiStateView
      v-if="loading"
      state="loading"
      title="상품 정보를 불러오는 중"
      description="문의할 상품 정보를 확인하고 있어요."
      :skeleton-count="2"
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.type"
      :title="loadError.title"
      :description="loadError.description"
      :action-label="loadError.type === 'empty' ? '티켓팅 목록으로 이동' : '다시 시도'"
      @action="loadError.type === 'empty' ? router.push('/ticketing') : loadSale()"
    />

    <!-- 비회원 접근 차단 (B01QG) -->
    <section
      v-else-if="isGuestViewer"
      class="wm-qna-gate"
      aria-labelledby="qna-create-guest-heading"
      data-testid="question-create-guest"
    >
      <SaleQnaProductCard v-if="sale" :sale="sale" />
      <div class="wm-qna-gate__body">
        <h1 id="qna-create-guest-heading" class="wm-qna-gate__title">
          문의를 작성하려면 로그인해 주세요
        </h1>
        <p class="wm-qna-gate__desc">
          상품 문의는 비공개로 전달돼요. 로그인한 회원 본인과 해당 판매업체만 내용을 볼 수 있어요.
        </p>
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="question-create-login-button"
          @click="goToLogin"
        >
          로그인하고 문의하기
        </UiButton>
      </div>
    </section>

    <!-- 일반 회원 외 역할 차단 -->
    <UiStateView
      v-else-if="isNonMemberRole"
      state="empty"
      title="일반 회원만 문의할 수 있어요"
      description="상품 문의 작성은 일반 회원 계정에서만 이용할 수 있어요."
      action-label="상품 상세로 돌아가기"
      data-testid="question-create-role-blocked"
      @action="goToQnaList"
    />

    <!-- B01QW 문의 작성 폼 -->
    <template v-else-if="sale">
      <SaleQnaProductCard :sale="sale" />

      <div
        v-if="restoredFromDraft"
        class="wm-qna-info-banner"
        role="status"
        data-testid="question-draft-restored"
      >
        이전에 작성하던 내용을 불러왔어요. 내용을 확인한 뒤 등록해 주세요.
      </div>

      <div
        v-if="submitError"
        class="wm-qna-error-banner"
        role="alert"
        data-testid="question-submit-error"
      >
        <p class="wm-qna-error-banner__text">{{ submitError }}</p>
        <div v-if="authExpiredOnSubmit" class="wm-qna-error-banner__actions">
          <UiButton
            variant="solid"
            tone="brand"
            size="small"
            data-testid="question-relogin-button"
            @click="goToLogin"
          >
            다시 로그인하기
          </UiButton>
        </div>
        <div v-else-if="uncertainSubmit" class="wm-qna-error-banner__actions">
          <UiButton
            variant="solid"
            tone="brand"
            size="small"
            data-testid="question-check-list-button"
            @click="goToQnaList"
          >
            내 문의 목록 확인하기
          </UiButton>
          <UiButton
            variant="outlined"
            tone="neutral"
            size="small"
            :disabled="submitting"
            data-testid="question-retry-submit-button"
            @click="handleSubmit"
          >
            다시 등록 시도
          </UiButton>
        </div>
      </div>

      <form id="question-create-form" class="wm-qna-form" novalidate @submit.prevent="handleSubmit">
        <UiTextField
          v-model="title"
          name="title"
          label="문의 제목"
          placeholder="예) 보관함도 함께 들어 있나요?"
          :required="true"
          :maxlength="QUESTION_TITLE_MAX_LENGTH"
          :error="fieldErrors.title"
          :disabled="submitting"
          clearable
          data-testid="question-title-field"
        />

        <UiTextArea
          v-model="body"
          name="body"
          label="문의 내용"
          placeholder="상품에 대해 궁금한 점을 입력해 주세요."
          :required="true"
          :rows="6"
          :maxlength="QUESTION_BODY_MAX_LENGTH"
          :show-count="true"
          :error="fieldErrors.body"
          :disabled="submitting"
          data-testid="question-body-field"
        />
      </form>

      <section class="wm-qna-privacy-note" aria-label="비공개 문의 안내">
        <h2 class="wm-qna-privacy-note__title">비공개 문의</h2>
        <p class="wm-qna-privacy-note__desc">
          작성자와 해당 판매업체만 확인할 수 있어요. 연락처나 주소 등 개인정보는 입력하지 마세요.
        </p>
      </section>

      <UiStickyActionBar aria-label="상품 문의 등록">
        <UiButton
          type="button"
          variant="solid"
          tone="brand"
          size="large"
          full-width
          :loading="submitting"
          loading-label="등록 중"
          data-testid="question-submit-button"
          @click="handleSubmit"
        >
          문의 등록
        </UiButton>
      </UiStickyActionBar>
    </template>
  </div>
</template>

<style scoped>
.wm-qna-create {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-qna-gate {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-qna-gate__body {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-qna-gate__title {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-qna-gate__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-qna-info-banner {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-md);
  border: 1px solid var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-qna-error-banner {
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-error);
  background-color: #fff5f5;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-qna-error-banner__text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  font-weight: 600;
  word-break: keep-all;
}

.wm-qna-error-banner__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
}

.wm-qna-form {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-qna-privacy-note {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  padding-top: var(--wm-space-2);
}

.wm-qna-privacy-note__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-qna-privacy-note__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}
</style>
