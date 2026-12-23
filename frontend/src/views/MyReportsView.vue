<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue';
import { RouterLink, useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiStateView } from '../components/ui';
import { fetchMyReports } from '../features/reports/api/reportApi';
import type { MyReportItem } from '../features/reports/types';
import {
  REPORT_DEFAULT_NOTICES,
  REPORT_STATUS_BADGE,
  formatReportDateTime,
  getReportReasonLabel,
  resolveMyReportError,
  type ReportLoadErrorState,
} from '../features/reports/utils/reportState';
import { buildLoginRedirectPath } from '../features/trade/utils/tradeDetailState';

const PAGE_SIZE = 20;

const route = useRoute();
const router = useRouter();

const items = ref<MyReportItem[]>([]);
const page = ref(1);
const hasNext = ref(false);
const loading = ref(true);
const loadingMore = ref(false);
const loadError = ref<ReportLoadErrorState | null>(null);
const loadMoreError = ref<string | null>(null);

let abortController: AbortController | null = null;
let loadToken = 0;

async function loadInitial() {
  abortController?.abort();
  const controller = new AbortController();
  abortController = controller;
  const token = ++loadToken;

  loading.value = true;
  loadError.value = null;
  loadMoreError.value = null;

  try {
    const result = await fetchMyReports({ page: 1, size: PAGE_SIZE }, controller.signal);
    if (token !== loadToken || controller.signal.aborted) {
      return;
    }
    items.value = result.items;
    page.value = result.page;
    hasNext.value = result.has_next;
  } catch (error) {
    if (token !== loadToken || controller.signal.aborted) {
      return;
    }
    loadError.value = resolveMyReportError(error, 'list');
  } finally {
    if (token === loadToken && !controller.signal.aborted) {
      loading.value = false;
    }
  }
}

async function loadMore() {
  if (loadingMore.value || !hasNext.value) {
    return;
  }

  loadingMore.value = true;
  loadMoreError.value = null;
  const nextPage = page.value + 1;

  try {
    const result = await fetchMyReports({ page: nextPage, size: PAGE_SIZE });
    const existingIds = new Set(items.value.map((item) => item.id));
    const merged = [...items.value];
    for (const item of result.items) {
      if (!existingIds.has(item.id)) {
        merged.push(item);
      }
    }
    items.value = merged;
    page.value = result.page;
    hasNext.value = result.has_next;
  } catch (error) {
    const resolved = resolveMyReportError(error, 'list');
    loadMoreError.value = resolved.description;
  } finally {
    loadingMore.value = false;
  }
}

function handleErrorAction() {
  if (loadError.value?.kind === 'unauthenticated') {
    void router.push(buildLoginRedirectPath(route.fullPath));
    return;
  }
  if (loadError.value?.kind === 'forbidden') {
    void router.push('/my');
    return;
  }
  void loadInitial();
}

onMounted(() => {
  void loadInitial();
});

onBeforeUnmount(() => {
  abortController?.abort();
});
</script>

<template>
  <section class="wm-my-reports" data-testid="my-reports-view">
    <UiStateView
      v-if="loading"
      state="loading"
      title="내 신고 내역을 불러오고 있어요"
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
            : '다시 시도'
      "
      data-testid="my-reports-error"
      @action="handleErrorAction"
    />

    <template v-else>
      <div class="wm-my-reports__notice" role="note">
        <p>본인이 접수한 개인 거래 신고 내역만 표시돼요.</p>
        <p>{{ REPORT_DEFAULT_NOTICES[0] }}</p>
      </div>

      <UiStateView
        v-if="items.length === 0"
        state="empty"
        title="접수한 신고가 없어요"
        description="개인 거래 게시글이나 쪽지 대화에서 신고를 접수하면 여기에서 확인할 수 있어요."
        action-label="마이페이지로"
        data-testid="my-reports-empty"
        @action="router.push('/my')"
      />

      <ul v-else class="wm-my-reports__list" aria-label="내 신고 목록">
        <li v-for="item in items" :key="item.id" class="wm-my-reports__list-item">
          <RouterLink
            :to="`/my/reports/${encodeURIComponent(item.id)}`"
            class="wm-my-reports__card"
            data-testid="my-report-item"
            :data-report-id="item.id"
          >
            <div class="wm-my-reports__card-top">
              <div class="wm-my-reports__badges">
                <UiBadge
                  :label="REPORT_STATUS_BADGE.label"
                  :tone="REPORT_STATUS_BADGE.tone"
                  :variant="REPORT_STATUS_BADGE.variant"
                  size="small"
                />
                <UiBadge
                  :label="item.conversation_id ? '쪽지 대화 신고' : '게시글 신고'"
                  tone="neutral"
                  variant="soft"
                  size="small"
                />
              </div>
              <time class="wm-my-reports__time" :datetime="item.created_at">
                {{ formatReportDateTime(item.created_at) }}
              </time>
            </div>

            <strong class="wm-my-reports__title">
              {{ item.target?.title ?? '대상 게시글 정보 없음' }}
            </strong>

            <p class="wm-my-reports__reason">사유: {{ getReportReasonLabel(item.reason_code) }}</p>

            <p class="wm-my-reports__body">{{ item.body }}</p>
          </RouterLink>
        </li>
      </ul>

      <p v-if="loadMoreError" class="wm-my-reports__more-error" role="alert">
        {{ loadMoreError }}
      </p>

      <UiButton
        v-if="hasNext"
        type="button"
        variant="outlined"
        size="large"
        full-width
        :loading="loadingMore"
        data-testid="my-reports-load-more"
        @click="loadMore"
      >
        더 보기
      </UiButton>
    </template>
  </section>
</template>

<style scoped>
.wm-my-reports {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-my-reports__notice {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-gray);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-my-reports__notice p {
  margin: 0;
}

.wm-my-reports__list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-my-reports__card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
  color: var(--wm-color-ink);
  text-decoration: none;
}

.wm-my-reports__card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-my-reports__badges {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
}

.wm-my-reports__time {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-my-reports__title {
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 600;
  color: var(--wm-color-ink);
  overflow-wrap: anywhere;
}

.wm-my-reports__reason {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-my-reports__body {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  overflow-wrap: anywhere;
}

.wm-my-reports__more-error {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-error);
}
</style>
