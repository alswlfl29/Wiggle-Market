<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import { fetchMyProfile } from '../features/auth/api/authApi';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import {
  createOrGetTradeConversation,
  fetchConversationDetail,
  fetchMyTradeConversations,
  fetchTradeDetail,
} from '../features/trade/api/tradeDetailApi';
import type { ConversationReservationScope, TradeDetail } from '../features/trade/types';
import {
  buildLoginRedirectPath,
  formatTradePrice,
  formatTradeRegion,
  getTradeStatusBadge,
  isSafeTradeImageUrl,
  resolveOtherViewerReservationNotice,
  resolveTradeContactError,
  type TradeContactErrorInfo,
  type ViewerRole,
} from '../features/trade/utils/tradeDetailState';
import { useRevalidateOnReturn } from '../lib/pwa';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();
const { currentMember, setAuthenticatedMember } = useAuthSession();

const postId = computed(() => String(route.params.id ?? '').trim());

const trade = ref<TradeDetail | null>(null);
const loading = ref(true);
const deletedState = ref(false);
const loadError = ref<{ title: string; description: string } | null>(null);

const viewerRole = ref<ViewerRole>(currentMember.value?.role ?? 'GUEST');
const existingConversationId = ref<string | null>(null);
const reservationScope = ref<ConversationReservationScope | null>(null);

const submitting = ref(false);
const submitError = ref<TradeContactErrorInfo | null>(null);
const thumbFailed = ref(false);

let detailAbort: AbortController | null = null;
let sessionAbort: AbortController | null = null;
let conversationAbort: AbortController | null = null;
let submitAbort: AbortController | null = null;
let requestToken = 0;

const thumbUrl = computed(() => {
  const url =
    trade.value?.representative_image?.content_url ?? trade.value?.images?.[0]?.content_url;
  return isSafeTradeImageUrl(url) ? url! : null;
});

watch(thumbUrl, () => {
  thumbFailed.value = false;
});

const statusBadge = computed(() => (trade.value ? getTradeStatusBadge(trade.value.status) : null));
const priceText = computed(() =>
  trade.value ? formatTradePrice(trade.value.trade_type, trade.value.price) : '',
);
const regionText = computed(() => (trade.value ? formatTradeRegion(trade.value.region) : ''));

const reservationNotice = computed(() => {
  if (!trade.value || trade.value.viewer.is_author) {
    return null;
  }
  return resolveOtherViewerReservationNotice(trade.value.status, reservationScope.value);
});

const isReadOnlyRole = computed(
  () => viewerRole.value === 'SELLER' || viewerRole.value === 'ADMIN',
);
const isAuthor = computed(() => Boolean(trade.value?.viewer.is_author));
const isCompletedWithoutExisting = computed(
  () =>
    trade.value?.status === 'COMPLETED' &&
    viewerRole.value === 'MEMBER' &&
    !existingConversationId.value,
);

const ctaLabel = computed(() => {
  if (viewerRole.value === 'GUEST') {
    return trade.value?.status === 'COMPLETED'
      ? '로그인하고 기존 대화 확인'
      : '로그인하고 쪽지로 이동';
  }
  if (isAuthor.value) {
    return '받은 쪽지함 보기';
  }
  if (existingConversationId.value) {
    return '기존 쪽지로 이동';
  }
  if (trade.value?.status === 'COMPLETED') {
    return '거래 완료 · 새 대화 불가';
  }
  return '쪽지로 이동';
});

const ctaDisabled = computed(
  () => submitting.value || isReadOnlyRole.value || isCompletedWithoutExisting.value,
);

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

async function loadContactPage() {
  const targetId = postId.value;
  if (!targetId) {
    trade.value = null;
    loading.value = false;
    deletedState.value = true;
    loadError.value = null;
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
  loadError.value = null;
  submitError.value = null;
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
    trade.value = null;

    if (isApiError(error) && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
      deletedState.value = true;
      const role = await resolveViewerRole(null, token, sessionAbort.signal);
      if (token === requestToken) {
        viewerRole.value = role;
      }
      return;
    }

    loadError.value = {
      title: '거래 협의 정보를 불러오지 못했어요',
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

async function handleProceedToMessage() {
  if (!trade.value || ctaDisabled.value) {
    return;
  }

  submitError.value = null;

  if (viewerRole.value === 'GUEST') {
    const targetReturn = trade.value.status === 'COMPLETED' ? '/messages' : route.fullPath;
    void router.push(buildLoginRedirectPath(targetReturn));
    return;
  }

  if (isAuthor.value) {
    void router.push(`/messages?perspective=AUTHOR&post_id=${encodeURIComponent(trade.value.id)}`);
    return;
  }

  submitAbort?.abort();
  submitAbort = new AbortController();
  submitting.value = true;

  try {
    const conversation = await createOrGetTradeConversation(trade.value.id, submitAbort.signal);
    if (submitAbort.signal.aborted) {
      return;
    }
    if (conversation.reservation?.scope) {
      reservationScope.value = conversation.reservation.scope;
    }
    void router.push(`/messages/${encodeURIComponent(conversation.id)}`);
  } catch (error) {
    if (submitAbort.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    const parsedError = resolveTradeContactError(error);
    if (parsedError.kind === 'UNAUTHENTICATED') {
      void router.push(buildLoginRedirectPath(route.fullPath));
      return;
    }
    if (parsedError.kind === 'NOT_FOUND') {
      trade.value = null;
      deletedState.value = true;
      return;
    }
    submitError.value = parsedError;
  } finally {
    submitting.value = false;
  }
}

function handleGoToMessages() {
  if (viewerRole.value === 'GUEST') {
    void router.push(buildLoginRedirectPath('/messages'));
    return;
  }
  void router.push('/messages');
}

function handleGoToList() {
  void router.push('/trades');
}

watch(
  postId,
  () => {
    void loadContactPage();
  },
  { immediate: true },
);

useRevalidateOnReturn(() => {
  if (!loading.value) {
    void loadContactPage();
  }
});

onBeforeUnmount(() => {
  detailAbort?.abort();
  sessionAbort?.abort();
  conversationAbort?.abort();
  submitAbort?.abort();
});
</script>

<template>
  <div class="wm-trade-contact" data-testid="trade-contact-page">
    <UiStateView
      v-if="loading"
      state="loading"
      title="쪽지 협의 정보를 불러오는 중"
      description="물품 정보와 대화 상태를 확인하고 있어요."
      :skeleton-count="3"
      compact
      data-testid="trade-contact-loading"
    />

    <section
      v-else-if="deletedState"
      class="wm-trade-contact__deleted"
      data-testid="trade-contact-deleted"
    >
      <UiStateView
        state="empty"
        title="삭제되었거나 찾을 수 없는 게시글이에요"
        description="삭제된 게시글에는 새 대화를 시작할 수 없어요. 기존에 나누던 대화가 있다면 쪽지함에서 확인할 수 있어요."
        compact
      />
      <div class="wm-trade-contact__deleted-actions">
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="trade-contact-deleted-messages"
          @click="handleGoToMessages"
        >
          {{ viewerRole === 'GUEST' ? '로그인하고 기존 대화 확인' : '쪽지함에서 기존 대화 확인' }}
        </UiButton>
        <UiButton
          variant="outlined"
          tone="neutral"
          size="large"
          full-width
          data-testid="trade-contact-deleted-list"
          @click="handleGoToList"
        >
          나눔·중고 목록으로 돌아가기
        </UiButton>
      </div>
    </section>

    <UiStateView
      v-else-if="loadError"
      state="error"
      :title="loadError.title"
      :description="loadError.description"
      action-label="다시 시도"
      compact
      data-testid="trade-contact-error"
      @action="loadContactPage"
    />

    <template v-else-if="trade">
      <section
        class="wm-trade-contact__summary"
        aria-label="물품 요약"
        data-testid="trade-contact-summary"
      >
        <div class="wm-trade-contact__thumb">
          <img
            v-if="thumbUrl && !thumbFailed"
            :src="thumbUrl"
            :alt="trade.title"
            class="wm-trade-contact__thumb-img"
            @error="thumbFailed = true"
          />
          <div v-else class="wm-trade-contact__thumb-placeholder" aria-hidden="true">사진 없음</div>
        </div>
        <div class="wm-trade-contact__summary-body">
          <div class="wm-trade-contact__summary-top">
            <UiBadge
              v-if="statusBadge"
              :label="statusBadge.label"
              :tone="statusBadge.tone"
              :variant="statusBadge.variant"
              size="small"
            />
          </div>
          <h1 class="wm-trade-contact__summary-title">{{ trade.title }}</h1>
          <p class="wm-trade-contact__summary-meta">
            {{ trade.author.nickname }} · {{ regionText }}
          </p>
          <p class="wm-trade-contact__summary-price">{{ priceText }}</p>
        </div>
      </section>

      <hr class="wm-trade-contact__divider" />

      <div
        v-if="reservationNotice"
        class="wm-trade-contact__notice"
        :class="{
          'wm-trade-contact__notice--warning': reservationNotice.tone === 'warning',
          'wm-trade-contact__notice--info': reservationNotice.tone === 'info',
        }"
        role="status"
        :data-reservation-scope="reservationNotice.scope"
        data-testid="trade-contact-reservation-notice"
      >
        <p class="wm-trade-contact__notice-title">{{ reservationNotice.title }}</p>
        <p class="wm-trade-contact__notice-desc">{{ reservationNotice.description }}</p>
      </div>

      <div
        v-if="isReadOnlyRole"
        class="wm-trade-contact__notice wm-trade-contact__notice--neutral"
        role="status"
        data-testid="trade-contact-readonly-notice"
      >
        <p class="wm-trade-contact__notice-title">일반 회원 전용 기능이에요</p>
        <p class="wm-trade-contact__notice-desc">
          나눔·중고 쪽지는 일반 회원 계정에서만 이용할 수 있어요.
        </p>
      </div>

      <div
        v-else-if="isAuthor"
        class="wm-trade-contact__notice wm-trade-contact__notice--neutral"
        role="status"
        data-testid="trade-contact-author-notice"
      >
        <p class="wm-trade-contact__notice-title">내가 작성한 게시글이에요</p>
        <p class="wm-trade-contact__notice-desc">
          본인 게시글에는 새 쪽지를 보낼 수 없어요. 받은 쪽지함에서 구매 문의를 확인해 주세요.
        </p>
      </div>

      <div
        v-else-if="isCompletedWithoutExisting"
        class="wm-trade-contact__notice wm-trade-contact__notice--neutral"
        role="status"
        data-testid="trade-contact-closed-notice"
      >
        <p class="wm-trade-contact__notice-title">거래 완료된 게시글이에요</p>
        <p class="wm-trade-contact__notice-desc">
          새 대화를 시작할 수 없어요. 기존에 나누던 대화가 있다면 쪽지함에서 확인해 주세요.
        </p>
        <UiButton
          variant="outlined"
          tone="neutral"
          size="small"
          data-testid="trade-contact-open-inbox"
          @click="handleGoToMessages"
        >
          쪽지함으로 이동
        </UiButton>
      </div>

      <div
        v-if="submitError"
        class="wm-trade-contact__error"
        role="alert"
        data-testid="trade-contact-submit-error"
      >
        <p class="wm-trade-contact__error-title">{{ submitError.title }}</p>
        <p class="wm-trade-contact__error-desc">{{ submitError.description }}</p>
        <UiButton
          v-if="submitError.kind === 'TRADE_CLOSED' || submitError.kind === 'OWN_POST'"
          variant="outlined"
          tone="neutral"
          size="small"
          data-testid="trade-contact-error-messages-button"
          @click="handleGoToMessages"
        >
          쪽지함으로 이동
        </UiButton>
      </div>

      <section class="wm-trade-contact__guide" aria-labelledby="trade-contact-guide-heading">
        <h2 id="trade-contact-guide-heading" class="wm-trade-contact__guide-heading">
          쪽지로 거래하기
        </h2>
        <p class="wm-trade-contact__guide-lead">거래 장소와 시간은 쪽지로 정해 주세요.</p>

        <h3 class="wm-trade-contact__guide-sub">거래 안내</h3>
        <p class="wm-trade-contact__guide-text">
          직거래 장소와 시간을 서로 확인해 주세요.
          <br />
          물품 전달과 현장 결제는 직접 진행해요.
        </p>
      </section>

      <UiStickyActionBar v-if="!isReadOnlyRole" aria-label="쪽지 이동 작업">
        <UiButton
          variant="solid"
          :tone="ctaDisabled ? 'neutral' : 'brand'"
          size="large"
          full-width
          :loading="submitting"
          loading-label="이동 중"
          :disabled="ctaDisabled"
          data-testid="trade-contact-submit-button"
          @click="handleProceedToMessage"
        >
          {{ ctaLabel }}
        </UiButton>
      </UiStickyActionBar>
    </template>
  </div>
</template>

<style scoped>
.wm-trade-contact {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-trade-contact__deleted {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-trade-contact__deleted-actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-contact__summary {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-4);
}

.wm-trade-contact__thumb {
  flex: 0 0 auto;
  width: 80px;
  height: 80px;
  border-radius: var(--wm-radius-card);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-trade-contact__thumb-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-trade-contact__thumb-placeholder {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-muted);
}

.wm-trade-contact__summary-body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-trade-contact__summary-top {
  display: flex;
  align-items: center;
  gap: var(--wm-space-1);
}

.wm-trade-contact__summary-title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: 1.35;
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-trade-contact__summary-meta {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-contact__summary-price {
  margin: 2px 0 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-contact__divider {
  margin: 0;
  border: 0;
  border-top: 1px solid var(--wm-color-line);
}

.wm-trade-contact__notice {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-1);
}

.wm-trade-contact__notice--warning {
  background-color: var(--wm-color-brand-surface);
  border: 1px solid var(--wm-color-brand-accent);
}

.wm-trade-contact__notice--info {
  background-color: var(--wm-color-action-surface);
  border: 1px solid var(--wm-color-line);
}

.wm-trade-contact__notice--neutral {
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-trade-contact__notice-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-contact__notice-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-contact__error {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-error-surface);
  border: 1px solid var(--wm-color-error);
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-2);
}

.wm-trade-contact__error-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-error);
}

.wm-trade-contact__error-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-ink);
}

.wm-trade-contact__guide {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-contact__guide-heading {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-contact__guide-lead {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-trade-contact__guide-sub {
  margin: var(--wm-space-4) 0 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-contact__guide-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: 1.6;
  color: var(--wm-color-sub);
}
</style>
