<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiDialog, UiStateView, UiStickyActionBar } from '../components/ui';
import { fetchMyProfile } from '../features/auth/api/authApi';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import { tradeListCache } from '../features/explore/state/exploreListCache';
import {
  fetchConversationDetail,
  fetchMyTradeConversations,
  fetchTradeDetail,
} from '../features/trade/api/tradeDetailApi';
import { deleteTradePost } from '../features/trade/api/tradeWriteApi';
import TradeImageGallery from '../features/trade/components/TradeImageGallery.vue';
import TradeReportSheet from '../features/trade/components/TradeReportSheet.vue';
import type { ConversationReservationScope, TradeDetail } from '../features/trade/types';
import {
  buildLoginRedirectPath,
  formatTradePrice,
  formatTradeRegion,
  formatTradeTimestamp,
  getTradeStatusBadge,
  getTradeTypeLabel,
  resolveTradeDetailAction,
  type ViewerRole,
} from '../features/trade/utils/tradeDetailState';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();
const { currentMember, setAuthenticatedMember } = useAuthSession();

const postId = computed(() => String(route.params.id ?? '').trim());

const trade = ref<TradeDetail | null>(null);
const loading = ref(true);
const deletedState = ref(false);
const errorState = ref<{ title: string; description: string } | null>(null);

const viewerRole = ref<ViewerRole>(currentMember.value?.role ?? 'GUEST');
const existingConversationId = ref<string | null>(null);
const reservationScope = ref<ConversationReservationScope | null>(null);

const reportSheetOpen = ref(false);
const deleteDialogOpen = ref(false);
const deleting = ref(false);
const deleteFeedback = ref<{ title: string; description: string } | null>(null);

let detailAbort: AbortController | null = null;
let sessionAbort: AbortController | null = null;
let conversationAbort: AbortController | null = null;
let requestToken = 0;

const statusBadge = computed(() => (trade.value ? getTradeStatusBadge(trade.value.status) : null));
const tradeTypeLabel = computed(() =>
  trade.value ? getTradeTypeLabel(trade.value.trade_type) : '',
);
const priceText = computed(() =>
  trade.value ? formatTradePrice(trade.value.trade_type, trade.value.price) : '',
);
const regionText = computed(() => (trade.value ? formatTradeRegion(trade.value.region) : ''));
const createdTimeText = computed(() =>
  trade.value ? formatTradeTimestamp(trade.value.created_at) : '',
);

const actionPlan = computed(() => {
  if (!trade.value) {
    return null;
  }
  return resolveTradeDetailAction({
    trade: trade.value,
    viewerRole: viewerRole.value,
    existingConversationId: existingConversationId.value,
    reservationScope: reservationScope.value,
  });
});

async function resolveViewerRole(
  detail: TradeDetail | null,
  token: number,
  signal: AbortSignal,
): Promise<ViewerRole> {
  if (detail?.viewer.is_author) {
    return 'MEMBER';
  }
  if (currentMember.value?.role) {
    return currentMember.value.role;
  }
  try {
    const profile = await fetchMyProfile(signal);
    if (token !== requestToken || signal.aborted) {
      return 'GUEST';
    }
    setAuthenticatedMember(profile);
    return profile.role;
  } catch {
    return 'GUEST';
  }
}

async function loadExistingConversationContext(
  detail: TradeDetail,
  role: ViewerRole,
  token: number,
) {
  existingConversationId.value = null;
  reservationScope.value = null;

  if (role !== 'MEMBER' || detail.viewer.is_author) {
    return;
  }

  conversationAbort?.abort();
  conversationAbort = new AbortController();
  const signal = conversationAbort.signal;

  try {
    const page = await fetchMyTradeConversations(detail.id, 'REQUESTER', signal);
    if (token !== requestToken || signal.aborted) {
      return;
    }
    const existing = page.items[0] ?? null;
    if (!existing) {
      if (detail.status === 'RESERVED') {
        reservationScope.value = 'OTHER';
      }
      return;
    }

    existingConversationId.value = existing.id;

    if (detail.status === 'RESERVED') {
      const convDetail = await fetchConversationDetail(existing.id, signal);
      if (token !== requestToken || signal.aborted) {
        return;
      }
      reservationScope.value = convDetail.reservation?.scope ?? 'OTHER';
    }
  } catch {
    if (token !== requestToken || signal.aborted) {
      return;
    }
    if (detail.status === 'RESERVED') {
      reservationScope.value = 'OTHER';
    }
  }
}

async function loadTradeDetail() {
  const targetId = postId.value;
  if (!targetId) {
    trade.value = null;
    loading.value = false;
    deletedState.value = true;
    errorState.value = null;
    return;
  }

  detailAbort?.abort();
  sessionAbort?.abort();
  conversationAbort?.abort();
  detailAbort = new AbortController();
  sessionAbort = new AbortController();
  const token = ++requestToken;

  loading.value = true;
  deletedState.value = false;
  errorState.value = null;
  existingConversationId.value = null;
  reservationScope.value = null;

  try {
    const detail = await fetchTradeDetail(targetId, detailAbort.signal);
    if (token !== requestToken || detailAbort.signal.aborted) {
      return;
    }
    trade.value = detail;
    const role = await resolveViewerRole(detail, token, sessionAbort.signal);
    if (token !== requestToken) {
      return;
    }
    viewerRole.value = role;
    await loadExistingConversationContext(detail, role, token);
  } catch (error) {
    if (
      token !== requestToken ||
      detailAbort.signal.aborted ||
      (isApiError(error) && error.isCanceled)
    ) {
      return;
    }
    // 삭제·오류 시 이전 게시글 원문을 절대 남기지 않는다.
    trade.value = null;

    if (isApiError(error) && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
      deletedState.value = true;
      const role = await resolveViewerRole(null, token, sessionAbort.signal);
      if (token === requestToken) {
        viewerRole.value = role;
      }
      return;
    }

    errorState.value = {
      title: '물품 정보를 불러오지 못했어요',
      description:
        isApiError(error) && error.message
          ? error.message
          : '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
    };
  } finally {
    if (token === requestToken) {
      loading.value = false;
    }
  }
}

function handlePrimaryAction() {
  const plan = actionPlan.value;
  if (!plan || plan.primaryDisabled || !plan.primaryTargetPath) {
    return;
  }
  void router.push(plan.primaryTargetPath);
}

function handleOpenDeleteDialog() {
  if (!trade.value?.viewer.can_delete || deleting.value) {
    return;
  }
  deleteFeedback.value = null;
  deleteDialogOpen.value = true;
}

async function handleConfirmDelete() {
  if (!trade.value || deleting.value) {
    return;
  }
  const targetId = trade.value.id;
  deleting.value = true;
  deleteFeedback.value = null;

  try {
    await deleteTradePost(targetId);
    deleteDialogOpen.value = false;
    tradeListCache.clear();
    await router.replace('/trades');
  } catch (error) {
    deleteDialogOpen.value = false;
    if (isApiError(error) && (error.status === 409 || error.code === 'TRADE_NOT_EDITABLE')) {
      await loadTradeDetail();
      const currentStatusLabel =
        trade.value?.status === 'RESERVED'
          ? '예약 중'
          : trade.value?.status === 'COMPLETED'
            ? '거래 완료'
            : '변경된 상태';
      deleteFeedback.value = {
        title: `현재 상태(${currentStatusLabel})에서는 삭제할 수 없어요`,
        description:
          error.message ||
          '거래 가능 상태인 본인 게시글만 삭제할 수 있어요. 최신 상태를 확인해 주세요.',
      };
      return;
    }
    deleteFeedback.value = {
      title: '게시글을 삭제하지 못했어요',
      description:
        isApiError(error) && error.message
          ? error.message
          : '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
    };
  } finally {
    deleting.value = false;
  }
}

function handleReportProceed() {
  if (!trade.value) {
    return;
  }
  const reportPath = `/trades/${encodeURIComponent(trade.value.id)}/report`;
  if (viewerRole.value === 'GUEST') {
    void router.push(buildLoginRedirectPath(reportPath));
    return;
  }
  void router.push(reportPath);
}

function handleGoToList() {
  void router.push('/trades');
}

function handleGoToMessagesForDeleted() {
  if (viewerRole.value === 'GUEST') {
    void router.push(buildLoginRedirectPath('/messages'));
    return;
  }
  void router.push('/messages');
}

watch(
  postId,
  () => {
    void loadTradeDetail();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  detailAbort?.abort();
  sessionAbort?.abort();
  conversationAbort?.abort();
});
</script>

<template>
  <div class="wm-trade-detail" data-testid="trade-detail-page">
    <UiStateView
      v-if="loading"
      state="loading"
      title="물품 정보를 불러오는 중"
      description="사진과 거래 안내를 확인하고 있어요."
      :skeleton-count="4"
      compact
      data-testid="trade-detail-loading"
    />

    <section
      v-else-if="deletedState"
      class="wm-trade-detail__deleted"
      aria-labelledby="trade-deleted-heading"
      data-testid="trade-detail-deleted"
    >
      <UiStateView
        state="empty"
        title="삭제되었거나 찾을 수 없는 게시글이에요"
        description="삭제된 게시글의 원문은 공개되지 않아요. 이미 나누던 대화가 있다면 쪽지함에서 기존 대화를 확인할 수 있어요."
        compact
      />
      <div class="wm-trade-detail__deleted-actions">
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="trade-deleted-messages-button"
          @click="handleGoToMessagesForDeleted"
        >
          {{ viewerRole === 'GUEST' ? '로그인하고 기존 대화 확인' : '쪽지함에서 기존 대화 확인' }}
        </UiButton>
        <UiButton
          variant="outlined"
          tone="neutral"
          size="large"
          full-width
          data-testid="trade-deleted-list-button"
          @click="handleGoToList"
        >
          나눔·중고 목록으로 돌아가기
        </UiButton>
      </div>
    </section>

    <UiStateView
      v-else-if="errorState"
      state="error"
      :title="errorState.title"
      :description="errorState.description"
      action-label="다시 시도"
      compact
      data-testid="trade-detail-error"
      @action="loadTradeDetail"
    />

    <template v-else-if="trade && actionPlan">
      <TradeImageGallery
        :images="trade.images"
        :fallback-image="trade.representative_image"
        :title="trade.title"
      />

      <section class="wm-trade-detail__header" aria-label="물품 요약">
        <div class="wm-trade-detail__badges">
          <UiBadge
            v-if="statusBadge"
            :label="statusBadge.label"
            :tone="statusBadge.tone"
            :variant="statusBadge.variant"
            size="small"
            data-testid="trade-status-badge"
          />
          <UiBadge
            :label="tradeTypeLabel"
            tone="neutral"
            variant="soft"
            size="small"
            data-testid="trade-type-badge"
          />
        </div>

        <h1 class="wm-trade-detail__title" data-testid="trade-detail-title">
          {{ trade.title }}
        </h1>

        <p class="wm-trade-detail__price" data-testid="trade-detail-price">
          {{ priceText }}
        </p>

        <div class="wm-trade-detail__author" data-testid="trade-detail-author">
          <p class="wm-trade-detail__author-name">{{ trade.author.nickname }}</p>
          <p class="wm-trade-detail__author-meta">
            <span data-testid="trade-detail-region">{{ regionText }}</span>
            <span v-if="createdTimeText" aria-hidden="true">·</span>
            <span v-if="createdTimeText" data-testid="trade-detail-time">
              {{ createdTimeText }}
            </span>
          </p>
        </div>
      </section>

      <div
        v-if="deleteFeedback"
        class="wm-trade-detail__banner wm-trade-detail__banner--warning"
        role="alert"
        data-testid="trade-delete-feedback"
      >
        <p class="wm-trade-detail__banner-title">{{ deleteFeedback.title }}</p>
        <p class="wm-trade-detail__banner-desc">{{ deleteFeedback.description }}</p>
      </div>

      <div
        v-if="actionPlan.reservationNotice"
        class="wm-trade-detail__banner"
        :class="{
          'wm-trade-detail__banner--warning': actionPlan.reservationNotice.tone === 'warning',
          'wm-trade-detail__banner--info': actionPlan.reservationNotice.tone === 'info',
        }"
        role="status"
        :data-reservation-scope="actionPlan.reservationNotice.scope"
        data-testid="trade-reservation-notice"
      >
        <p class="wm-trade-detail__banner-title">{{ actionPlan.reservationNotice.title }}</p>
        <p class="wm-trade-detail__banner-desc">{{ actionPlan.reservationNotice.description }}</p>
      </div>

      <div
        v-if="actionPlan.helperTitle || actionPlan.helperDescription"
        class="wm-trade-detail__banner wm-trade-detail__banner--neutral"
        role="status"
        data-testid="trade-action-helper"
      >
        <p v-if="actionPlan.helperTitle" class="wm-trade-detail__banner-title">
          {{ actionPlan.helperTitle }}
        </p>
        <p v-if="actionPlan.helperDescription" class="wm-trade-detail__banner-desc">
          {{ actionPlan.helperDescription }}
        </p>
      </div>

      <hr class="wm-trade-detail__divider" />

      <section class="wm-trade-detail__section" aria-labelledby="trade-info-heading">
        <h2 id="trade-info-heading" class="wm-trade-detail__section-title">물품 정보</h2>
        <dl class="wm-trade-detail__spec-list">
          <div class="wm-trade-detail__spec-row">
            <dt class="wm-trade-detail__spec-label">거래 유형</dt>
            <dd class="wm-trade-detail__spec-value">{{ tradeTypeLabel }}</dd>
          </div>
          <div class="wm-trade-detail__spec-row">
            <dt class="wm-trade-detail__spec-label">거래 지역</dt>
            <dd class="wm-trade-detail__spec-value">{{ regionText }}</dd>
          </div>
          <div v-if="trade.meeting_place" class="wm-trade-detail__spec-row">
            <dt class="wm-trade-detail__spec-label">희망 장소</dt>
            <dd class="wm-trade-detail__spec-value" data-testid="trade-meeting-place">
              {{ trade.meeting_place }}
            </dd>
          </div>
        </dl>
      </section>

      <hr class="wm-trade-detail__divider" />

      <section class="wm-trade-detail__section" aria-labelledby="trade-body-heading">
        <h2 id="trade-body-heading" class="wm-trade-detail__section-title">물품 설명</h2>
        <p class="wm-trade-detail__body" data-testid="trade-detail-body">{{ trade.body }}</p>
      </section>

      <section class="wm-trade-detail__guide" aria-label="쪽지 거래 안내">
        <p class="wm-trade-detail__guide-title">쪽지로 약속을 정해 주세요</p>
        <p class="wm-trade-detail__guide-desc">
          거래 장소·시간·가격은 서로 자유롭게 협의하고, 물품 전달과 현장 결제는 직접 진행해요.
        </p>
      </section>

      <div v-if="actionPlan.showReportEntry" class="wm-trade-detail__report-row">
        <button
          type="button"
          class="wm-trade-detail__report-link"
          data-testid="trade-report-open-button"
          @click="reportSheetOpen = true"
        >
          게시글 신고
        </button>
      </div>

      <UiStickyActionBar v-if="actionPlan.showStickyBar" aria-label="나눔·중고 거래 작업">
        <template v-if="actionPlan.mode === 'AUTHOR_AVAILABLE'">
          <UiButton
            variant="outlined"
            tone="danger"
            size="large"
            class="wm-trade-detail__sticky-secondary"
            :disabled="!trade.viewer.can_delete"
            data-testid="trade-author-delete-button"
            @click="handleOpenDeleteDialog"
          >
            {{ actionPlan.secondaryLabel }}
          </UiButton>
          <UiButton
            variant="solid"
            :tone="actionPlan.primaryTone"
            size="large"
            class="wm-trade-detail__sticky-primary"
            :disabled="actionPlan.primaryDisabled"
            data-testid="trade-author-edit-button"
            @click="handlePrimaryAction"
          >
            {{ actionPlan.primaryLabel }}
          </UiButton>
        </template>
        <UiButton
          v-else
          variant="solid"
          :tone="actionPlan.primaryTone"
          size="large"
          full-width
          :disabled="actionPlan.primaryDisabled"
          data-testid="trade-primary-cta"
          @click="handlePrimaryAction"
        >
          {{ actionPlan.primaryLabel }}
        </UiButton>
      </UiStickyActionBar>

      <TradeReportSheet
        v-model:open="reportSheetOpen"
        :is-guest="viewerRole === 'GUEST'"
        @report="handleReportProceed"
      />

      <UiDialog
        v-model:open="deleteDialogOpen"
        title="게시글을 삭제할까요?"
        description="삭제된 게시글은 다시 복구할 수 없으며, 기존 대화 참여자에게만 삭제 안내가 표시돼요."
        confirm-label="삭제하기"
        cancel-label="취소"
        confirm-tone="danger"
        :loading="deleting"
        loading-label="삭제 중"
        data-testid="trade-delete-dialog"
        @confirm="handleConfirmDelete"
      />
    </template>
  </div>
</template>

<style scoped>
.wm-trade-detail {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-trade-detail__deleted {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-trade-detail__deleted-actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-detail__header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-detail__badges {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
}

.wm-trade-detail__title {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-trade-detail__price {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-detail__author {
  margin-top: var(--wm-space-2);
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.wm-trade-detail__author-name {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-trade-detail__author-meta {
  margin: 0;
  display: flex;
  align-items: center;
  gap: var(--wm-space-1);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-trade-detail__banner {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-trade-detail__banner--warning {
  background-color: var(--wm-color-brand-surface);
  border: 1px solid var(--wm-color-brand-accent);
}

.wm-trade-detail__banner--info {
  background-color: var(--wm-color-action-surface);
  border: 1px solid var(--wm-color-line);
}

.wm-trade-detail__banner--neutral {
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-trade-detail__banner-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-detail__banner-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-detail__divider {
  margin: 0;
  border: 0;
  border-top: 1px solid var(--wm-color-line);
}

.wm-trade-detail__section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-trade-detail__section-title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-detail__spec-list {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-detail__spec-row {
  display: grid;
  grid-template-columns: 88px 1fr;
  gap: var(--wm-space-3);
  align-items: baseline;
}

.wm-trade-detail__spec-label {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-trade-detail__spec-value {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  font-weight: 500;
}

.wm-trade-detail__body {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-ink);
  white-space: pre-line;
  word-break: break-word;
}

.wm-trade-detail__guide {
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  border: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-trade-detail__guide-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-detail__guide-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-detail__report-row {
  display: flex;
  justify-content: center;
  padding: var(--wm-space-1) 0 var(--wm-space-2);
}

.wm-trade-detail__report-link {
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-4);
  border: 0;
  background: transparent;
  font-family: var(--wm-font-sans);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-muted);
  text-decoration: underline;
  text-underline-offset: 3px;
  cursor: pointer;
  border-radius: var(--wm-radius-sm);
}

.wm-trade-detail__report-link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-trade-detail__sticky-secondary {
  flex: 1 1 0;
}

.wm-trade-detail__sticky-primary {
  flex: 2 1 0;
}
</style>
