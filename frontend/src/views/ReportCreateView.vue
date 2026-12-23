<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  UiBadge,
  UiButton,
  UiSelect,
  UiStateView,
  UiStickyActionBar,
  UiTextArea,
} from '../components/ui';
import { fetchMyProfile } from '../features/auth/api/authApi';
import { fetchConversationDetail } from '../features/messages/api/messageListApi';
import { createReport } from '../features/reports/api/reportApi';
import type {
  CreateReportRequest,
  ReportSourceMode,
  ReportTargetContext,
} from '../features/reports/types';
import {
  REPORT_BODY_MAX_LENGTH,
  REPORT_DEFAULT_NOTICES,
  REPORT_REASON_OPTIONS,
  isReportReasonCode,
  isValidPositiveReportId,
  resolveReportContextError,
  resolveReportSubmitError,
  saveReportReceipt,
  validateReportForm,
  type ReportLoadErrorState,
  type ReportSubmitErrorState,
} from '../features/reports/utils/reportState';
import { fetchTradeDetail } from '../features/trade/api/tradeDetailApi';
import { buildLoginRedirectPath } from '../features/trade/utils/tradeDetailState';
import { useUnsavedChangesGuard } from '../lib/navigation';

const route = useRoute();
const router = useRouter();

const sourceMode = computed<ReportSourceMode>(() =>
  route.name === 'message-report' ? 'conversation' : 'trade',
);
const targetParamId = computed(() =>
  sourceMode.value === 'conversation'
    ? String(route.params.conversationId ?? '').trim()
    : String(route.params.id ?? '').trim(),
);

const loading = ref(true);
const loadError = ref<ReportLoadErrorState | null>(null);
const context = ref<ReportTargetContext | null>(null);

const reasonCode = ref('');
const body = ref('');
const fieldErrors = ref<Partial<Record<'reason_code' | 'body', string>>>({});
const submitError = ref<ReportSubmitErrorState | null>(null);
const submitting = ref(false);

const reasonOptions = [...REPORT_REASON_OPTIONS];

const isFormDirty = computed(
  () =>
    !loading.value &&
    !loadError.value &&
    Boolean(context.value) &&
    (reasonCode.value.length > 0 || body.value.trim().length > 0),
);

const { allowNextNavigation } = useUnsavedChangesGuard(isFormDirty, {
  shouldBypass: (to) => to.path === '/login',
});

let loadAbortController: AbortController | null = null;
let loadToken = 0;

function clearFieldError(field: 'reason_code' | 'body') {
  if (fieldErrors.value[field]) {
    fieldErrors.value = {
      ...fieldErrors.value,
      [field]: undefined,
    };
  }
  if (submitError.value?.kind === 'validation') {
    submitError.value = null;
  }
}

watch(reasonCode, () => {
  clearFieldError('reason_code');
});

watch(body, () => {
  clearFieldError('body');
});

async function loadContext() {
  loadAbortController?.abort();
  const controller = new AbortController();
  loadAbortController = controller;
  const token = ++loadToken;

  loading.value = true;
  loadError.value = null;
  context.value = null;

  const id = targetParamId.value;
  if (!isValidPositiveReportId(id)) {
    loading.value = false;
    loadError.value = {
      kind: 'not_found',
      title:
        sourceMode.value === 'conversation'
          ? '신고할 대화를 찾을 수 없어요'
          : '신고할 게시글을 찾을 수 없어요',
      description: '올바른 게시글 또는 대화 경로로 다시 접근해 주세요.',
    };
    return;
  }

  try {
    const profile = await fetchMyProfile(controller.signal);
    if (token !== loadToken || controller.signal.aborted) {
      return;
    }

    if (profile.role !== 'MEMBER') {
      loadError.value = {
        kind: 'forbidden',
        title: '일반 회원 전용 기능이에요',
        description: '판매업체·관리자 계정에서는 개인 거래 신고를 접수할 수 없어요.',
      };
      return;
    }

    if (sourceMode.value === 'conversation') {
      const conversation = await fetchConversationDetail(id, controller.signal);
      if (token !== loadToken || controller.signal.aborted) {
        return;
      }
      context.value = {
        mode: 'conversation',
        tradePostId: conversation.post.id,
        conversationId: conversation.id,
        postTitle: conversation.post.deleted ? '삭제된 게시글' : conversation.post.title,
        postDeleted: Boolean(conversation.post.deleted),
        counterpartyNickname: conversation.other_member.nickname,
      };
      return;
    }

    const trade = await fetchTradeDetail(id, controller.signal);
    if (token !== loadToken || controller.signal.aborted) {
      return;
    }
    if (trade.viewer.is_author) {
      loadError.value = {
        kind: 'forbidden',
        title: '본인 게시글은 직접 신고할 수 없어요',
        description:
          '본인을 신고 대상으로 접수할 수 없어요. 대화 상대 신고는 쪽지 대화방에서 진행해 주세요.',
      };
      return;
    }
    context.value = {
      mode: 'trade',
      tradePostId: trade.id,
      conversationId: null,
      postTitle: trade.title,
      postDeleted: false,
      counterpartyNickname: trade.author.nickname,
    };
  } catch (error) {
    if (token !== loadToken || controller.signal.aborted) {
      return;
    }
    loadError.value = resolveReportContextError(error, sourceMode.value);
  } finally {
    if (token === loadToken && !controller.signal.aborted) {
      loading.value = false;
    }
  }
}

watch(
  [sourceMode, targetParamId],
  () => {
    void loadContext();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  loadAbortController?.abort();
});

function handleLoadErrorAction() {
  const err = loadError.value;
  if (!err) {
    return;
  }
  if (err.kind === 'unauthenticated') {
    void router.push(buildLoginRedirectPath(route.fullPath));
    return;
  }
  if (err.kind === 'forbidden') {
    if (sourceMode.value === 'trade' && isValidPositiveReportId(targetParamId.value)) {
      void router.push(`/trades/${encodeURIComponent(targetParamId.value)}`);
      return;
    }
    void router.push('/');
    return;
  }
  if (err.kind === 'not_found') {
    void router.push(sourceMode.value === 'conversation' ? '/messages' : '/trades');
    return;
  }
  void loadContext();
}

const loadErrorActionLabel = computed(() => {
  switch (loadError.value?.kind) {
    case 'unauthenticated':
      return '로그인하기';
    case 'forbidden':
      return sourceMode.value === 'trade' && isValidPositiveReportId(targetParamId.value)
        ? '게시글로 돌아가기'
        : '홈으로 이동';
    case 'not_found':
      return sourceMode.value === 'conversation' ? '쪽지 목록으로' : '나눔·중고 목록으로';
    default:
      return '다시 시도';
  }
});

async function handleSubmit() {
  if (submitting.value || !context.value) {
    return;
  }

  submitError.value = null;
  const validation = validateReportForm(reasonCode.value, body.value);
  fieldErrors.value = validation.errors;
  if (!validation.valid || !isReportReasonCode(reasonCode.value)) {
    return;
  }

  const payload: CreateReportRequest = {
    reason_code: reasonCode.value,
    body: body.value.trim(),
  };

  if (context.value.conversationId) {
    payload.conversation_id = context.value.conversationId;
    if (context.value.tradePostId) {
      payload.trade_post_id = context.value.tradePostId;
    }
  } else if (context.value.tradePostId) {
    payload.trade_post_id = context.value.tradePostId;
  }

  submitting.value = true;
  try {
    const created = await createReport(payload);
    saveReportReceipt({
      id: created.id,
      created_at: created.created_at,
      reason_code: payload.reason_code,
      source: context.value.mode,
      trade_post_id: context.value.tradePostId,
      conversation_id: context.value.conversationId,
      target_title: context.value.postTitle,
      counterparty_nickname: context.value.counterpartyNickname,
    });

    const query: Record<string, string> = {
      reportId: created.id,
      source: context.value.mode,
    };
    if (context.value.conversationId) {
      query.conversationId = context.value.conversationId;
    }
    if (context.value.tradePostId) {
      query.tradeId = context.value.tradePostId;
    }

    allowNextNavigation();
    await router.replace({
      name: 'report-complete',
      query,
    });
  } catch (error) {
    const resolved = resolveReportSubmitError(error);
    submitError.value = resolved;
    if (resolved.fieldErrors.reason_code || resolved.fieldErrors.body) {
      fieldErrors.value = {
        ...fieldErrors.value,
        ...resolved.fieldErrors,
      };
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <section class="wm-report-create" data-testid="report-create-view">
    <UiStateView
      v-if="loading"
      state="loading"
      title="신고 대상을 확인하고 있어요"
      description="게시글과 대화 정보를 불러오고 있어요."
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.kind === 'forbidden' ? 'forbidden' : 'error'"
      :title="loadError.title"
      :description="loadError.description"
      :action-label="loadErrorActionLabel"
      data-testid="report-context-error"
      @action="handleLoadErrorAction"
    />

    <template v-else-if="context">
      <div class="wm-report-create__target" data-testid="report-target-summary">
        <div class="wm-report-create__target-head">
          <h2 class="wm-report-create__section-title">신고 대상</h2>
          <UiBadge
            :label="context.mode === 'conversation' ? '쪽지 대화 신고' : '게시글 신고'"
            tone="neutral"
            variant="soft"
            size="small"
          />
        </div>
        <p class="wm-report-create__target-title">{{ context.postTitle }}</p>
        <p v-if="context.counterpartyNickname" class="wm-report-create__target-meta">
          {{ context.mode === 'conversation' ? '대화 상대' : '작성자' }}:
          <strong>{{ context.counterpartyNickname }}</strong>
        </p>
      </div>

      <form
        id="wm-report-create-form"
        class="wm-report-create__form"
        novalidate
        @submit.prevent="handleSubmit"
      >
        <UiSelect
          v-model="reasonCode"
          label="신고 사유"
          placeholder="신고 사유를 선택해 주세요"
          :options="reasonOptions"
          :error="fieldErrors.reason_code"
          :disabled="submitting"
          required
          data-testid="report-reason-select"
        />

        <UiTextArea
          v-model="body"
          label="상세 내용"
          placeholder="신고 내용을 구체적으로 알려주세요."
          :rows="5"
          :maxlength="REPORT_BODY_MAX_LENGTH"
          show-count
          :error="fieldErrors.body"
          :disabled="submitting"
          required
          data-testid="report-body-textarea"
        />

        <div
          v-if="submitError"
          class="wm-report-create__error"
          role="alert"
          data-testid="report-submit-error"
        >
          <p class="wm-report-create__error-message">{{ submitError.message }}</p>
          <div class="wm-report-create__error-actions">
            <UiButton
              v-if="submitError.kind === 'duplicate'"
              type="button"
              variant="outlined"
              size="small"
              data-testid="report-duplicate-my-reports-button"
              @click="router.push('/my/reports')"
            >
              내 신고 확인하기
            </UiButton>
            <UiButton
              v-else-if="submitError.kind === 'unauthenticated'"
              type="button"
              variant="outlined"
              size="small"
              @click="router.push(buildLoginRedirectPath(route.fullPath))"
            >
              로그인하기
            </UiButton>
          </div>
        </div>

        <section class="wm-report-create__notice" aria-label="신고 안내">
          <h3 class="wm-report-create__notice-title">신고 안내</h3>
          <ul class="wm-report-create__notice-list">
            <li v-for="notice in REPORT_DEFAULT_NOTICES" :key="notice">{{ notice }}</li>
            <li>사진 첨부는 지원하지 않아요. 발생한 상황을 상세 내용에 구체적으로 적어 주세요.</li>
          </ul>
        </section>
      </form>

      <UiStickyActionBar aria-label="신고 접수 작업">
        <UiButton
          type="submit"
          form="wm-report-create-form"
          tone="brand"
          size="large"
          full-width
          :loading="submitting"
          data-testid="report-submit-button"
        >
          신고 접수
        </UiButton>
      </UiStickyActionBar>
    </template>
  </section>
</template>

<style scoped>
.wm-report-create {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
  padding-bottom: var(--wm-space-8);
}

.wm-report-create__target {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  border: 1px solid var(--wm-color-line);
}

.wm-report-create__target-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-report-create__section-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-sub);
}

.wm-report-create__target-title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 600;
  color: var(--wm-color-ink);
  overflow-wrap: anywhere;
}

.wm-report-create__target-meta {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-report-create__form {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-report-create__error {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-error);
  background-color: var(--wm-color-soft);
}

.wm-report-create__error-message {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-error);
}

.wm-report-create__error-actions {
  display: flex;
  gap: var(--wm-space-2);
}

.wm-report-create__notice {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-gray);
}

.wm-report-create__notice-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-report-create__notice-list {
  margin: 0;
  padding-left: var(--wm-space-4);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}
</style>
