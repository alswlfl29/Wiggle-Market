<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import { tradeListCache } from '../features/explore/state/exploreListCache';
import { cancelTradeReservation } from '../features/trade/api/tradeReservationApi';
import { useConversationTradeContext } from '../features/trade/composables/useConversationTradeContext';
import { buildLoginRedirectPath } from '../features/trade/utils/tradeDetailState';
import {
  applyReservationMutationSafely,
  recordLatestReservationId,
  resolveTradeReservationError,
  setConversationTradeFeedback,
  type TradeReservationErrorInfo,
} from '../features/trade/utils/tradeReservationState';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();

const conversationId = computed(() => String(route.params.conversationId ?? '').trim());
const { conversation, loading, loadError, isAuthor, panelState, load } =
  useConversationTradeContext(conversationId);

const submitting = ref(false);
const submitError = ref<TradeReservationErrorInfo | null>(null);
let submitAbort: AbortController | null = null;

const otherNickname = computed(() => conversation.value?.other_member.nickname ?? '상대방');

const canSubmitCancel = computed(
  () =>
    !submitting.value &&
    panelState.value?.mode === 'AUTHOR_RESERVED_THIS' &&
    Boolean(panelState.value.canCancel && panelState.value.reservationId),
);

async function handleConfirmCancel() {
  if (!conversation.value || !panelState.value?.reservationId || !canSubmitCancel.value) {
    return;
  }

  submitError.value = null;
  submitAbort?.abort();
  submitAbort = new AbortController();
  const signal = submitAbort.signal;
  const reservationId = panelState.value.reservationId;
  const targetConversationId = conversation.value.id;
  const targetPostId = conversation.value.post.id;

  submitting.value = true;

  try {
    const result = await cancelTradeReservation(reservationId, signal);
    if (signal.aborted) {
      return;
    }

    recordLatestReservationId(targetPostId, result.reservation.id);
    if (conversation.value) {
      conversation.value = applyReservationMutationSafely(conversation.value, result);
    }
    tradeListCache.clear();
    setConversationTradeFeedback(
      targetConversationId,
      'normal',
      result.post_status === 'AVAILABLE'
        ? '예약이 취소되어 게시글이 거래 가능으로 돌아갔어요.'
        : '최신 거래 상태가 반영되었어요.',
    );
    await router.replace(`/messages/${encodeURIComponent(targetConversationId)}`);
  } catch (error) {
    if (signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    const parsed = resolveTradeReservationError(error);
    if (parsed.kind === 'UNAUTHENTICATED') {
      await router.push(buildLoginRedirectPath(route.fullPath));
      return;
    }
    submitError.value = parsed;
    if (parsed.shouldReload) {
      await load({ silent: true });
    }
  } finally {
    submitting.value = false;
  }
}

function handleKeepReservation() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}`);
}

function handleGoToLogin() {
  void router.push(buildLoginRedirectPath(route.fullPath));
}

onBeforeUnmount(() => {
  submitAbort?.abort();
});
</script>

<template>
  <div class="wm-trade-confirm-dialog-page" data-testid="trade-cancel-confirm-page">
    <UiStateView
      v-if="loading"
      state="loading"
      title="예약 정보를 확인하는 중"
      description="현재 예약 상태를 불러오고 있어요."
      :skeleton-count="3"
      compact
      data-testid="trade-cancel-confirm-loading"
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.kind === 'FORBIDDEN' ? 'forbidden' : 'error'"
      :title="loadError.title"
      :description="loadError.description"
      :action-label="loadError.kind === 'UNAUTHENTICATED' ? '로그인하기' : '다시 시도'"
      compact
      data-testid="trade-cancel-confirm-load-error"
      @action="loadError.kind === 'UNAUTHENTICATED' ? handleGoToLogin() : load()"
    />

    <template v-else-if="conversation && panelState">
      <p class="wm-trade-confirm-dialog-page__brand" aria-hidden="true">꼬물장터</p>

      <!-- 구매자 차단 -->
      <section
        v-if="!isAuthor"
        class="wm-trade-confirm-dialog-page__content"
        role="status"
        data-testid="p03-buyer-blocked"
      >
        <h1 class="wm-trade-confirm-dialog-page__heading">예약 취소는 작성자만 할 수 있어요</h1>
        <p class="wm-trade-confirm-dialog-page__text">
          구매자는 예약을 직접 취소할 수 없어요. 작성자에게 쪽지로 예약 취소를 요청해 주세요.
        </p>
        <div class="wm-trade-confirm-dialog-page__blocked-action">
          <UiButton
            variant="solid"
            tone="brand"
            size="large"
            full-width
            data-testid="p03-buyer-request-chat"
            @click="handleKeepReservation"
          >
            작성자에게 쪽지로 요청하기
          </UiButton>
        </div>
      </section>

      <!-- 이미 완료 또는 예약 없음 -->
      <section
        v-else-if="panelState.mode !== 'AUTHOR_RESERVED_THIS'"
        class="wm-trade-confirm-dialog-page__content"
        role="status"
        data-testid="p03-state-blocked"
      >
        <h1 class="wm-trade-confirm-dialog-page__heading">
          {{
            panelState.mode === 'AUTHOR_COMPLETED' ? '이미 완료된 거래예요' : '취소할 예약이 없어요'
          }}
        </h1>
        <p class="wm-trade-confirm-dialog-page__text">
          {{
            panelState.mode === 'AUTHOR_COMPLETED'
              ? '거래가 완료된 뒤에는 예약을 취소하거나 상태를 되돌릴 수 없어요.'
              : '현재 대화에 활성 예약이 없어요. 최신 상태를 대화방에서 확인해 주세요.'
          }}
        </p>
        <div class="wm-trade-confirm-dialog-page__blocked-action">
          <UiButton
            variant="solid"
            tone="brand"
            size="large"
            full-width
            data-testid="p03-return-chat"
            @click="handleKeepReservation"
          >
            대화로 돌아가기
          </UiButton>
        </div>
      </section>

      <!-- P03 정상 흐름 -->
      <template v-else>
        <div
          v-if="submitError"
          class="wm-trade-confirm-dialog-page__error"
          role="alert"
          data-testid="p03-submit-error"
        >
          <p class="wm-trade-confirm-dialog-page__error-title">{{ submitError.title }}</p>
          <p class="wm-trade-confirm-dialog-page__error-desc">{{ submitError.description }}</p>
        </div>

        <section class="wm-trade-confirm-dialog-page__content" aria-labelledby="p03-cancel-heading">
          <h1 id="p03-cancel-heading" class="wm-trade-confirm-dialog-page__heading">
            예약을 취소할까요?
          </h1>

          <h2 class="wm-trade-confirm-dialog-page__sub">확인해 주세요</h2>
          <p class="wm-trade-confirm-dialog-page__text">
            {{ otherNickname }}님과의 예약이 해제돼요.
            <br />
            게시글은 거래 가능으로 돌아가며 대화는 유지돼요.
          </p>
        </section>

        <div class="wm-trade-confirm-dialog-page__secondary">
          <UiButton
            variant="solid"
            tone="neutral"
            size="large"
            full-width
            :disabled="submitting"
            data-testid="p03-keep-button"
            @click="handleKeepReservation"
          >
            예약 유지하기
          </UiButton>
        </div>

        <UiStickyActionBar aria-label="예약 취소 확인 작업">
          <UiButton
            variant="solid"
            tone="brand"
            size="large"
            full-width
            :loading="submitting"
            loading-label="취소 중"
            :disabled="!canSubmitCancel"
            data-testid="p03-confirm-cancel-button"
            @click="handleConfirmCancel"
          >
            예약 취소하기
          </UiButton>
        </UiStickyActionBar>
      </template>
    </template>
  </div>
</template>

<style scoped>
.wm-trade-confirm-dialog-page {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
  padding-top: var(--wm-space-2);
}

.wm-trade-confirm-dialog-page__brand {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-brand-secondary);
}

.wm-trade-confirm-dialog-page__content {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-confirm-dialog-page__heading {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-trade-confirm-dialog-page__sub {
  margin: var(--wm-space-4) 0 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-confirm-dialog-page__text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: 1.6;
  color: var(--wm-color-sub);
}

.wm-trade-confirm-dialog-page__secondary,
.wm-trade-confirm-dialog-page__blocked-action {
  margin-top: var(--wm-space-4);
}

.wm-trade-confirm-dialog-page__error {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-error-surface);
  border: 1px solid var(--wm-color-error);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-trade-confirm-dialog-page__error-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-error);
}

.wm-trade-confirm-dialog-page__error-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-ink);
}
</style>
