<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import { fetchMyReportDetail } from '../features/reports/api/reportApi';
import type { ReportReceipt } from '../features/reports/types';
import {
  REPORT_DEFAULT_NOTICES,
  REPORT_STATUS_BADGE,
  formatReportDateTime,
  getReportReasonLabel,
  isValidPositiveReportId,
  loadReportReceipt,
  resolveMyReportError,
  type ReportLoadErrorState,
} from '../features/reports/utils/reportState';
import { buildLoginRedirectPath } from '../features/trade/utils/tradeDetailState';

const route = useRoute();
const router = useRouter();

const reportId = computed(() => String(route.query.reportId ?? '').trim());
const sourceQuery = computed(() =>
  String(route.query.source ?? '').trim() === 'conversation' ? 'conversation' : 'trade',
);
const conversationIdQuery = computed(() => String(route.query.conversationId ?? '').trim());
const tradeIdQuery = computed(() => String(route.query.tradeId ?? '').trim());

const loading = ref(true);
const loadError = ref<ReportLoadErrorState | null>(null);
const receipt = ref<ReportReceipt | null>(null);

let abortController: AbortController | null = null;
let loadToken = 0;

async function loadReceipt() {
  abortController?.abort();
  const controller = new AbortController();
  abortController = controller;
  const token = ++loadToken;

  loading.value = true;
  loadError.value = null;
  receipt.value = null;

  const id = reportId.value;
  if (!isValidPositiveReportId(id)) {
    loading.value = false;
    loadError.value = {
      kind: 'not_found',
      title: '접수 정보를 찾을 수 없어요',
      description: '내 신고 목록에서 접수된 내역을 확인해 주세요.',
    };
    return;
  }

  const cached = loadReportReceipt(id);
  if (cached) {
    receipt.value = cached;
    loading.value = false;
    return;
  }

  try {
    const detail = await fetchMyReportDetail(id, controller.signal);
    if (token !== loadToken || controller.signal.aborted) {
      return;
    }
    receipt.value = {
      id: detail.id,
      created_at: detail.created_at,
      reason_code: detail.reason_code,
      source: detail.conversation_id ? 'conversation' : sourceQuery.value,
      trade_post_id:
        detail.target?.id ??
        (isValidPositiveReportId(tradeIdQuery.value) ? tradeIdQuery.value : null),
      conversation_id:
        detail.conversation_id ??
        (isValidPositiveReportId(conversationIdQuery.value) ? conversationIdQuery.value : null),
      target_title: detail.target?.title ?? null,
      counterparty_nickname: null,
    };
  } catch (error) {
    if (token !== loadToken || controller.signal.aborted) {
      return;
    }
    loadError.value = resolveMyReportError(error, 'detail');
  } finally {
    if (token === loadToken && !controller.signal.aborted) {
      loading.value = false;
    }
  }
}

watch(
  reportId,
  () => {
    void loadReceipt();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  abortController?.abort();
});

const returnAction = computed<{ label: string; to: string } | null>(() => {
  if (!receipt.value) {
    return null;
  }
  const convId = receipt.value.conversation_id ?? conversationIdQuery.value;
  if (receipt.value.source === 'conversation' && isValidPositiveReportId(convId)) {
    return {
      label: '쪽지로 돌아가기',
      to: `/messages/${encodeURIComponent(convId)}`,
    };
  }
  const postId = receipt.value.trade_post_id ?? tradeIdQuery.value;
  if (isValidPositiveReportId(postId)) {
    return {
      label: '게시글로 돌아가기',
      to: `/trades/${encodeURIComponent(postId)}`,
    };
  }
  return null;
});

function handleErrorAction() {
  if (loadError.value?.kind === 'unauthenticated') {
    void router.push(buildLoginRedirectPath(route.fullPath));
    return;
  }
  if (loadError.value?.kind === 'forbidden') {
    void router.push('/');
    return;
  }
  if (loadError.value?.kind === 'not_found') {
    void router.push('/my/reports');
    return;
  }
  void loadReceipt();
}
</script>

<template>
  <section class="wm-report-complete" data-testid="report-complete-view">
    <UiStateView
      v-if="loading"
      state="loading"
      title="접수 내역을 확인하고 있어요"
      description="잠시만 기다려 주세요."
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.kind === 'forbidden' ? 'forbidden' : 'error'"
      :title="loadError.title"
      :description="loadError.description"
      :action-label="
        loadError.kind === 'unauthenticated'
          ? '로그인하기'
          : loadError.kind === 'forbidden'
            ? '홈으로 이동'
            : loadError.kind === 'not_found'
              ? '내 신고 목록으로'
              : '다시 시도'
      "
      @action="handleErrorAction"
    />

    <template v-else-if="receipt">
      <header class="wm-report-complete__hero">
        <span class="wm-report-complete__brand">꼬물장터</span>
        <UiBadge
          :label="REPORT_STATUS_BADGE.label"
          :tone="REPORT_STATUS_BADGE.tone"
          :variant="REPORT_STATUS_BADGE.variant"
          size="small"
          data-testid="report-complete-status-badge"
        />
        <h1 class="wm-report-complete__title">신고가 접수됐어요</h1>
      </header>

      <section class="wm-report-complete__card" aria-label="접수 안내">
        <h2 class="wm-report-complete__card-title">접수 안내</h2>
        <dl class="wm-report-complete__meta">
          <div class="wm-report-complete__meta-row">
            <dt>신고 번호</dt>
            <dd data-testid="report-complete-id">#{{ receipt.id }}</dd>
          </div>
          <div class="wm-report-complete__meta-row">
            <dt>접수 상태</dt>
            <dd>{{ REPORT_STATUS_BADGE.label }}</dd>
          </div>
          <div class="wm-report-complete__meta-row">
            <dt>접수 시각</dt>
            <dd data-testid="report-complete-created-at">
              {{ formatReportDateTime(receipt.created_at) }}
            </dd>
          </div>
          <div v-if="receipt.target_title" class="wm-report-complete__meta-row">
            <dt>대상 게시글</dt>
            <dd>{{ receipt.target_title }}</dd>
          </div>
          <div v-if="receipt.counterparty_nickname" class="wm-report-complete__meta-row">
            <dt>대상 상대</dt>
            <dd>{{ receipt.counterparty_nickname }}</dd>
          </div>
          <div v-if="receipt.reason_code" class="wm-report-complete__meta-row">
            <dt>신고 사유</dt>
            <dd>{{ getReportReasonLabel(receipt.reason_code) }}</dd>
          </div>
        </dl>

        <ul class="wm-report-complete__notices">
          <li v-for="notice in REPORT_DEFAULT_NOTICES" :key="notice">{{ notice }}</li>
        </ul>
      </section>

      <div class="wm-report-complete__secondary-actions">
        <UiButton
          type="button"
          variant="outlined"
          size="large"
          full-width
          data-testid="report-complete-detail-button"
          @click="router.push(`/my/reports/${encodeURIComponent(receipt.id)}`)"
        >
          내 신고 상세 보기
        </UiButton>
        <UiButton
          v-if="returnAction"
          type="button"
          variant="text"
          size="large"
          full-width
          data-testid="report-complete-return-button"
          @click="router.push(returnAction.to)"
        >
          {{ returnAction.label }}
        </UiButton>
      </div>

      <UiStickyActionBar aria-label="접수 완료 이동">
        <UiButton
          type="button"
          tone="brand"
          size="large"
          full-width
          data-testid="report-complete-mypage-button"
          @click="router.push('/my')"
        >
          마이페이지로
        </UiButton>
      </UiStickyActionBar>
    </template>
  </section>
</template>

<style scoped>
.wm-report-complete {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
  padding-bottom: var(--wm-space-8);
}

.wm-report-complete__hero {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-2);
  padding-top: var(--wm-space-3);
}

.wm-report-complete__brand {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-sub);
}

.wm-report-complete__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-report-complete__card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-report-complete__card-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-sub);
}

.wm-report-complete__meta {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-report-complete__meta-row {
  display: flex;
  justify-content: space-between;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-report-complete__meta-row dt {
  color: var(--wm-color-sub);
  flex-shrink: 0;
}

.wm-report-complete__meta-row dd {
  margin: 0;
  color: var(--wm-color-ink);
  font-weight: 600;
  text-align: right;
  overflow-wrap: anywhere;
}

.wm-report-complete__notices {
  margin: 0;
  padding-left: var(--wm-space-4);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-report-complete__secondary-actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}
</style>
