<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { RouterLink, useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiStateView } from '../components/ui';
import { fetchMyReportDetail } from '../features/reports/api/reportApi';
import type { MyReportItem } from '../features/reports/types';
import {
  REPORT_DEFAULT_NOTICES,
  REPORT_STATUS_BADGE,
  formatReportDateTime,
  getReportReasonLabel,
  isValidPositiveReportId,
  resolveMyReportError,
  type ReportLoadErrorState,
} from '../features/reports/utils/reportState';
import { buildLoginRedirectPath } from '../features/trade/utils/tradeDetailState';

const route = useRoute();
const router = useRouter();

const reportId = computed(() => String(route.params.reportId ?? '').trim());

const loading = ref(true);
const loadError = ref<ReportLoadErrorState | null>(null);
const report = ref<MyReportItem | null>(null);

let abortController: AbortController | null = null;
let loadToken = 0;

async function loadDetail() {
  abortController?.abort();
  const controller = new AbortController();
  abortController = controller;
  const token = ++loadToken;

  loading.value = true;
  loadError.value = null;
  report.value = null;

  const id = reportId.value;
  if (!isValidPositiveReportId(id)) {
    loading.value = false;
    loadError.value = {
      kind: 'not_found',
      title: '신고 내역을 찾을 수 없어요',
      description: '본인이 접수한 신고만 확인할 수 있어요.',
    };
    return;
  }

  try {
    const fetched = await fetchMyReportDetail(id, controller.signal);
    if (token !== loadToken || controller.signal.aborted) {
      return;
    }
    report.value = fetched;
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
    void loadDetail();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  abortController?.abort();
});

function handleErrorAction() {
  if (loadError.value?.kind === 'unauthenticated') {
    void router.push(buildLoginRedirectPath(route.fullPath));
    return;
  }
  if (loadError.value?.kind === 'forbidden') {
    void router.push('/my');
    return;
  }
  if (loadError.value?.kind === 'not_found') {
    void router.push('/my/reports');
    return;
  }
  void loadDetail();
}
</script>

<template>
  <section class="wm-my-report-detail" data-testid="my-report-detail-view">
    <UiStateView
      v-if="loading"
      state="loading"
      title="신고 상세를 불러오고 있어요"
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
            ? '마이페이지로'
            : loadError.kind === 'not_found'
              ? '내 신고 목록으로'
              : '다시 시도'
      "
      data-testid="my-report-detail-error"
      @action="handleErrorAction"
    />

    <template v-else-if="report">
      <div class="wm-my-report-detail__header">
        <div class="wm-my-report-detail__badges">
          <UiBadge
            :label="REPORT_STATUS_BADGE.label"
            :tone="REPORT_STATUS_BADGE.tone"
            :variant="REPORT_STATUS_BADGE.variant"
            size="small"
            data-testid="my-report-detail-status-badge"
          />
          <UiBadge
            :label="report.conversation_id ? '쪽지 대화 신고' : '게시글 신고'"
            tone="neutral"
            variant="soft"
            size="small"
          />
        </div>
        <span class="wm-my-report-detail__number" data-testid="my-report-detail-id">
          신고 #{{ report.id }}
        </span>
      </div>

      <section class="wm-my-report-detail__card" aria-label="신고 정보">
        <dl class="wm-my-report-detail__meta">
          <div class="wm-my-report-detail__meta-row">
            <dt>접수 상태</dt>
            <dd>{{ REPORT_STATUS_BADGE.label }}</dd>
          </div>
          <div class="wm-my-report-detail__meta-row">
            <dt>접수 시각</dt>
            <dd data-testid="my-report-detail-created-at">
              {{ formatReportDateTime(report.created_at) }}
            </dd>
          </div>
          <div class="wm-my-report-detail__meta-row">
            <dt>신고 사유</dt>
            <dd data-testid="my-report-detail-reason">
              {{ getReportReasonLabel(report.reason_code) }}
            </dd>
          </div>
          <div class="wm-my-report-detail__meta-row">
            <dt>신고 대상</dt>
            <dd>
              <RouterLink
                v-if="report.target"
                :to="`/trades/${encodeURIComponent(report.target.id)}`"
                class="wm-my-report-detail__link"
                data-testid="my-report-detail-post-link"
              >
                {{ report.target.title }}
              </RouterLink>
              <span v-else>대상 게시글 정보 없음</span>
            </dd>
          </div>
        </dl>
      </section>

      <section class="wm-my-report-detail__card" aria-label="신고 상세 내용">
        <h2 class="wm-my-report-detail__section-title">상세 내용</h2>
        <p class="wm-my-report-detail__body" data-testid="my-report-detail-body">
          {{ report.body }}
        </p>
      </section>

      <section class="wm-my-report-detail__notice" aria-label="기본 안내">
        <h2 class="wm-my-report-detail__section-title">기본 안내</h2>
        <ul class="wm-my-report-detail__notice-list">
          <li v-for="notice in REPORT_DEFAULT_NOTICES" :key="notice">{{ notice }}</li>
          <li>본인이 접수한 신고 내역만 조회할 수 있어요.</li>
        </ul>
      </section>

      <div class="wm-my-report-detail__actions">
        <UiButton
          v-if="report.conversation_id"
          type="button"
          variant="outlined"
          size="large"
          full-width
          data-testid="my-report-detail-conversation-button"
          @click="router.push(`/messages/${encodeURIComponent(report.conversation_id)}`)"
        >
          연결된 쪽지 대화 보기
        </UiButton>
        <UiButton
          type="button"
          variant="text"
          size="large"
          full-width
          @click="router.push('/my/reports')"
        >
          내 신고 목록으로
        </UiButton>
      </div>
    </template>
  </section>
</template>

<style scoped>
.wm-my-report-detail {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-my-report-detail__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-my-report-detail__badges {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
}

.wm-my-report-detail__number {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  font-weight: 600;
}

.wm-my-report-detail__card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}

.wm-my-report-detail__section-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-sub);
}

.wm-my-report-detail__meta {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-my-report-detail__meta-row {
  display: flex;
  justify-content: space-between;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-my-report-detail__meta-row dt {
  color: var(--wm-color-sub);
  flex-shrink: 0;
}

.wm-my-report-detail__meta-row dd {
  margin: 0;
  color: var(--wm-color-ink);
  font-weight: 600;
  text-align: right;
  overflow-wrap: anywhere;
}

.wm-my-report-detail__link {
  color: var(--wm-color-ink);
  text-decoration: underline;
  text-underline-offset: 2px;
}

.wm-my-report-detail__body {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-ink);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.wm-my-report-detail__notice {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-gray);
}

.wm-my-report-detail__notice-list {
  margin: 0;
  padding-left: var(--wm-space-4);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-my-report-detail__actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}
</style>
