<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import { tradeListCache } from '../features/explore/state/exploreListCache';
import {
  confirmTradeReservation,
  fetchLatestReservationIdForPost,
} from '../features/trade/api/tradeReservationApi';
import TradeReservationSummaryCard from '../features/trade/components/TradeReservationSummaryCard.vue';
import { useConversationTradeContext } from '../features/trade/composables/useConversationTradeContext';
import { buildLoginRedirectPath } from '../features/trade/utils/tradeDetailState';
import {
  applyReservationMutationSafely,
  resolveExpectedLatestReservationId,
  resolveTradeReservationError,
  setConversationTradeFeedback,
  type TradeReservationErrorInfo,
} from '../features/trade/utils/tradeReservationState';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();

const conversationId = computed(() => String(route.params.conversationId ?? '').trim());
const { conversation, trade, loading, loadError, isAuthor, panelState, load } =
  useConversationTradeContext(conversationId);

const submitting = ref(false);
const submitError = ref<TradeReservationErrorInfo | null>(null);
let submitAbort: AbortController | null = null;

const otherNickname = computed(() => conversation.value?.other_member.nickname ?? '상대방');

const canSubmitConfirm = computed(
  () =>
    !submitting.value &&
    Boolean(conversation.value) &&
    panelState.value?.mode === 'AUTHOR_CAN_CONFIRM' &&
    Boolean(panelState.value.canConfirm),
);

async function handleConfirmReservation() {
  if (!conversation.value || !canSubmitConfirm.value) {
    return;
  }

  submitError.value = null;
  submitAbort?.abort();
  submitAbort = new AbortController();
  const signal = submitAbort.signal;
  const targetPostId = conversation.value.post.id;
  const targetConversationId = conversation.value.id;

  submitting.value = true;

  try {
    let fetchedLatestId: string | null = null;
    try {
      fetchedLatestId = await fetchLatestReservationIdForPost(targetPostId, signal);
    } catch {
      fetchedLatestId = null;
    }
    if (signal.aborted) {
      return;
    }

    const expectedLatestId = resolveExpectedLatestReservationId(targetPostId, fetchedLatestId);
    const result = await confirmTradeReservation(
      targetPostId,
      {
        conversation_id: targetConversationId,
        expected_latest_reservation_id: expectedLatestId,
      },
      signal,
    );

    if (signal.aborted) {
      return;
    }

    if (conversation.value) {
      conversation.value = applyReservationMutationSafely(conversation.value, result);
    }
    tradeListCache.clear();
    setConversationTradeFeedback(
      targetConversationId,
      'positive',
      `${otherNickname.value}님과 거래가 예약 중으로 변경되었어요.`,
    );
    await router.replace(`/messages/${encodeURIComponent(targetConversationId)}/reservation`);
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
      try {
        const refreshedLatestId = await fetchLatestReservationIdForPost(targetPostId);
        resolveExpectedLatestReservationId(targetPostId, refreshedLatestId);
      } catch {
        // 최신 이력 재조회 실패 시 기존 상태를 유지한다.
      }
    }
  } finally {
    submitting.value = false;
  }
}

function handleGoToConversation() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}`);
}

function handleGoToReservation() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}/reservation`);
}

function handleGoToLogin() {
  void router.push(buildLoginRedirectPath(route.fullPath));
}

onBeforeUnmount(() => {
  submitAbort?.abort();
});
</script>

<template>
  <div class="wm-trade-flow" data-testid="trade-confirm-page">
    <UiStateView
      v-if="loading"
      state="loading"
      title="거래 확정 정보를 불러오는 중"
      description="현재 게시글과 대화 상태를 확인하고 있어요."
      :skeleton-count="3"
      compact
      data-testid="trade-confirm-loading"
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.kind === 'FORBIDDEN' ? 'forbidden' : 'error'"
      :title="loadError.title"
      :description="loadError.description"
      :action-label="loadError.kind === 'UNAUTHENTICATED' ? '로그인하기' : '다시 시도'"
      compact
      data-testid="trade-confirm-load-error"
      @action="loadError.kind === 'UNAUTHENTICATED' ? handleGoToLogin() : load()"
    />

    <template v-else-if="conversation && panelState">
      <TradeReservationSummaryCard :post="conversation.post" :trade="trade" />

      <hr class="wm-trade-flow__divider" />

      <!-- 구매자/타인 접근 차단 -->
      <section
        v-if="!isAuthor"
        class="wm-trade-flow__blocked"
        role="status"
        data-testid="trade-confirm-buyer-blocked"
      >
        <h1 class="wm-trade-flow__heading">거래 확정은 작성자만 할 수 있어요</h1>
        <p class="wm-trade-flow__lead">
          구매자는 거래 상태를 직접 변경할 수 없어요. 작성자에게 쪽지로 거래 확정을 요청해 주세요.
        </p>
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="trade-confirm-back-to-chat"
          @click="handleGoToConversation"
        >
          작성자에게 쪽지로 요청하기
        </UiButton>
      </section>

      <!-- 이미 예약 중 / 완료 / 삭제 상태 -->
      <section
        v-else-if="panelState.mode !== 'AUTHOR_CAN_CONFIRM'"
        class="wm-trade-flow__blocked"
        role="status"
        data-testid="trade-confirm-state-blocked"
      >
        <h1 class="wm-trade-flow__heading">
          {{
            panelState.mode === 'AUTHOR_RESERVED_THIS'
              ? '이미 이 구매자와 예약 중이에요'
              : panelState.mode === 'AUTHOR_RESERVED_OTHER'
                ? '이미 다른 구매자와 예약 중이에요'
                : panelState.mode === 'AUTHOR_COMPLETED'
                  ? '이미 거래가 완료되었어요'
                  : '거래 확정할 수 없는 게시글이에요'
          }}
        </h1>
        <p class="wm-trade-flow__lead">
          {{
            panelState.mode === 'AUTHOR_RESERVED_THIS'
              ? '중복으로 다시 예약할 수 없어요. 예약 중 화면에서 일정을 관리해 주세요.'
              : panelState.mode === 'AUTHOR_RESERVED_OTHER'
                ? '다른 구매자와 중복으로 확정할 수 없어요. 기존 예약을 취소한 뒤 진행해 주세요.'
                : panelState.mode === 'AUTHOR_COMPLETED'
                  ? '완료된 거래는 다시 예약할 수 없으며 대화 내역만 유지돼요.'
                  : '삭제되었거나 변경된 게시글은 거래를 확정할 수 없어요.'
          }}
        </p>
        <div class="wm-trade-flow__blocked-actions">
          <UiButton
            v-if="panelState.mode === 'AUTHOR_RESERVED_THIS'"
            variant="solid"
            tone="brand"
            size="large"
            full-width
            data-testid="trade-confirm-open-reservation"
            @click="handleGoToReservation"
          >
            예약 중 화면 보기
          </UiButton>
          <UiButton
            variant="outlined"
            tone="neutral"
            size="large"
            full-width
            data-testid="trade-confirm-return-chat"
            @click="handleGoToConversation"
          >
            대화로 돌아가기
          </UiButton>
        </div>
      </section>

      <!-- D04 정상 흐름 -->
      <template v-else>
        <div
          v-if="submitError"
          class="wm-trade-flow__error"
          role="alert"
          data-testid="trade-confirm-error"
        >
          <p class="wm-trade-flow__error-title">{{ submitError.title }}</p>
          <p class="wm-trade-flow__error-desc">{{ submitError.description }}</p>
        </div>

        <section class="wm-trade-flow__content" aria-labelledby="trade-confirm-heading">
          <h1 id="trade-confirm-heading" class="wm-trade-flow__heading">
            {{ otherNickname }}님과 거래할까요?
          </h1>
          <p class="wm-trade-flow__lead">확정하면 게시글이 예약 중으로 변경돼요.</p>

          <h2 class="wm-trade-flow__sub">거래 안내</h2>
          <p class="wm-trade-flow__text">
            다른 구매자와 중복으로 확정할 수 없어요.
            <br />
            약속이 바뀌면 예약을 취소할 수 있어요.
          </p>
        </section>

        <UiStickyActionBar aria-label="거래 확정 작업">
          <UiButton
            variant="solid"
            tone="brand"
            size="large"
            full-width
            :loading="submitting"
            loading-label="확정 중"
            :disabled="!canSubmitConfirm"
            data-testid="trade-confirm-submit-button"
            @click="handleConfirmReservation"
          >
            {{ otherNickname }}님과 거래 확정
          </UiButton>
        </UiStickyActionBar>
      </template>
    </template>
  </div>
</template>

<style scoped>
.wm-trade-flow {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-trade-flow__divider {
  margin: 0;
  border: 0;
  border-top: 1px solid var(--wm-color-line);
}

.wm-trade-flow__content,
.wm-trade-flow__blocked {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-flow__blocked-actions {
  margin-top: var(--wm-space-3);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-flow__heading {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-trade-flow__lead {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-trade-flow__sub {
  margin: var(--wm-space-4) 0 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-flow__text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: 1.6;
  color: var(--wm-color-sub);
}

.wm-trade-flow__error {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-error-surface);
  border: 1px solid var(--wm-color-error);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-trade-flow__error-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-error);
}

.wm-trade-flow__error-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-ink);
}
</style>
