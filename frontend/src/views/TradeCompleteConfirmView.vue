<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import { tradeListCache } from '../features/explore/state/exploreListCache';
import { completeTradeReservation } from '../features/trade/api/tradeReservationApi';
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

const canSubmitComplete = computed(
  () =>
    !submitting.value &&
    panelState.value?.mode === 'AUTHOR_RESERVED_THIS' &&
    Boolean(panelState.value.canComplete && panelState.value.reservationId),
);

async function handleConfirmComplete() {
  if (!conversation.value || !panelState.value?.reservationId || !canSubmitComplete.value) {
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
    const result = await completeTradeReservation(reservationId, signal);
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
      'positive',
      '거래가 완료되었어요. 대화 내역은 계속 유지돼요.',
    );
    await router.replace(`/messages/${encodeURIComponent(targetConversationId)}/complete`);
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

function handleBackToConversation() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}`);
}

function handleGoToCompleteDetail() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}/complete`);
}

function handleGoToLogin() {
  void router.push(buildLoginRedirectPath(route.fullPath));
}

onBeforeUnmount(() => {
  submitAbort?.abort();
});
</script>

<template>
  <div class="wm-trade-confirm-dialog-page" data-testid="trade-complete-confirm-page">
    <UiStateView
      v-if="loading"
      state="loading"
      title="거래 상태를 확인하는 중"
      description="현재 예약 상태를 불러오고 있어요."
      :skeleton-count="3"
      compact
      data-testid="trade-complete-confirm-loading"
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.kind === 'FORBIDDEN' ? 'forbidden' : 'error'"
      :title="loadError.title"
      :description="loadError.description"
      :action-label="loadError.kind === 'UNAUTHENTICATED' ? '로그인하기' : '다시 시도'"
      compact
      data-testid="trade-complete-confirm-load-error"
      @action="loadError.kind === 'UNAUTHENTICATED' ? handleGoToLogin() : load()"
    />

    <template v-else-if="conversation && panelState">
      <p class="wm-trade-confirm-dialog-page__brand" aria-hidden="true">꼬물장터</p>

      <!-- 구매자 차단 -->
      <section
        v-if="!isAuthor"
        class="wm-trade-confirm-dialog-page__content"
        role="status"
        data-testid="p02-buyer-blocked"
      >
        <h1 class="wm-trade-confirm-dialog-page__heading">거래 완료는 작성자만 할 수 있어요</h1>
        <p class="wm-trade-confirm-dialog-page__text">
          구매자는 거래 완료로 직접 변경할 수 없어요. 작성자에게 쪽지로 완료 처리를 요청해 주세요.
        </p>
        <div class="wm-trade-confirm-dialog-page__blocked-action">
          <UiButton
            variant="solid"
            tone="brand"
            size="large"
            full-width
            data-testid="p02-buyer-request-chat"
            @click="handleBackToConversation"
          >
            작성자에게 쪽지로 요청하기
          </UiButton>
        </div>
      </section>

      <!-- 이미 완료 또는 취소/예약 없음 -->
      <section
        v-else-if="panelState.mode !== 'AUTHOR_RESERVED_THIS'"
        class="wm-trade-confirm-dialog-page__content"
        role="status"
        data-testid="p02-state-blocked"
      >
        <h1 class="wm-trade-confirm-dialog-page__heading">
          {{
            panelState.mode === 'AUTHOR_COMPLETED'
              ? '이미 완료된 거래예요'
              : '완료 처리할 예약이 없어요'
          }}
        </h1>
        <p class="wm-trade-confirm-dialog-page__text">
          {{
            panelState.mode === 'AUTHOR_COMPLETED'
              ? '거래 완료 화면에서 결과를 확인하거나 대화를 이어갈 수 있어요.'
              : '예약이 취소되었거나 다른 대화에서 예약 중이에요. 최신 상태를 확인해 주세요.'
          }}
        </p>
        <div class="wm-trade-confirm-dialog-page__blocked-action">
          <UiButton
            v-if="panelState.mode === 'AUTHOR_COMPLETED'"
            variant="solid"
            tone="brand"
            size="large"
            full-width
            data-testid="p02-open-complete-detail"
            @click="handleGoToCompleteDetail"
          >
            거래 완료 내역 보기
          </UiButton>
          <UiButton
            variant="outlined"
            tone="neutral"
            size="large"
            full-width
            data-testid="p02-return-chat"
            @click="handleBackToConversation"
          >
            대화로 돌아가기
          </UiButton>
        </div>
      </section>

      <!-- P02 정상 흐름 -->
      <template v-else>
        <div
          v-if="submitError"
          class="wm-trade-confirm-dialog-page__error"
          role="alert"
          data-testid="p02-submit-error"
        >
          <p class="wm-trade-confirm-dialog-page__error-title">{{ submitError.title }}</p>
          <p class="wm-trade-confirm-dialog-page__error-desc">{{ submitError.description }}</p>
        </div>

        <section
          class="wm-trade-confirm-dialog-page__content"
          aria-labelledby="p02-complete-heading"
        >
          <h1 id="p02-complete-heading" class="wm-trade-confirm-dialog-page__heading">
            물품 전달을 마쳤나요?
          </h1>

          <h2 class="wm-trade-confirm-dialog-page__sub">확인해 주세요</h2>
          <p class="wm-trade-confirm-dialog-page__text">
            물품 전달과 현장 결제를 확인한 뒤 완료해 주세요.
            <br />
            나눔은 물품 전달 여부만 확인해 주세요.
          </p>
        </section>

        <div class="wm-trade-confirm-dialog-page__secondary">
          <UiButton
            variant="solid"
            tone="neutral"
            size="large"
            full-width
            :disabled="submitting"
            data-testid="p02-back-button"
            @click="handleBackToConversation"
          >
            대화로 돌아가기
          </UiButton>
        </div>

        <UiStickyActionBar aria-label="거래 완료 확인 작업">
          <UiButton
            variant="solid"
            tone="brand"
            size="large"
            full-width
            :loading="submitting"
            loading-label="완료 처리 중"
            :disabled="!canSubmitComplete"
            data-testid="p02-confirm-complete-button"
            @click="handleConfirmComplete"
          >
            거래 완료로 변경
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
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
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
