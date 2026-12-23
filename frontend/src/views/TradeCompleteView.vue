<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import TradeReservationSummaryCard from '../features/trade/components/TradeReservationSummaryCard.vue';
import { useConversationTradeContext } from '../features/trade/composables/useConversationTradeContext';
import { buildLoginRedirectPath } from '../features/trade/utils/tradeDetailState';
import { formatCompletedDateTime } from '../features/trade/utils/tradeReservationState';

const route = useRoute();
const router = useRouter();

const conversationId = computed(() => String(route.params.conversationId ?? '').trim());
const { conversation, trade, loading, loadError, load } =
  useConversationTradeContext(conversationId);

const otherNickname = computed(() => conversation.value?.other_member.nickname ?? '상대방');
const completedAtText = computed(() =>
  formatCompletedDateTime(
    conversation.value?.reservation?.ended_at ?? conversation.value?.last_message_at,
  ),
);

function handleGoToConversation() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}`);
}

function handleGoToMyTrades() {
  void router.push('/my/trades');
}

function handleGoToLogin() {
  void router.push(buildLoginRedirectPath(route.fullPath));
}
</script>

<template>
  <div class="wm-trade-complete" data-testid="trade-complete-page">
    <UiStateView
      v-if="loading"
      state="loading"
      title="거래 완료 정보를 불러오는 중"
      description="완료 내역을 확인하고 있어요."
      :skeleton-count="3"
      compact
      data-testid="trade-complete-loading"
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.kind === 'FORBIDDEN' ? 'forbidden' : 'error'"
      :title="loadError.title"
      :description="loadError.description"
      :action-label="loadError.kind === 'UNAUTHENTICATED' ? '로그인하기' : '다시 시도'"
      compact
      data-testid="trade-complete-load-error"
      @action="loadError.kind === 'UNAUTHENTICATED' ? handleGoToLogin() : load()"
    />

    <template v-else-if="conversation">
      <TradeReservationSummaryCard :post="conversation.post" :trade="trade" />

      <hr class="wm-trade-complete__divider" />

      <section class="wm-trade-complete__content" aria-labelledby="trade-complete-heading">
        <h1 id="trade-complete-heading" class="wm-trade-complete__heading">
          물건의 다음 쓰임을 이었어요
        </h1>
        <p class="wm-trade-complete__lead">거래가 완료되어도 대화 내역은 유지돼요.</p>

        <h2 class="wm-trade-complete__sub">거래 완료</h2>
        <p class="wm-trade-complete__text" data-testid="d06-complete-summary">
          {{ otherNickname }}님과 거래를 완료했어요.
          <template v-if="completedAtText">
            <br />
            완료 시각: {{ completedAtText }}
          </template>
        </p>
      </section>

      <div class="wm-trade-complete__text-action">
        <UiButton
          variant="text"
          tone="neutral"
          size="medium"
          data-testid="d06-view-conversation-button"
          @click="handleGoToConversation"
        >
          대화 내역 보기
        </UiButton>
      </div>

      <UiStickyActionBar aria-label="거래 완료 후 이동">
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="d06-my-trades-button"
          @click="handleGoToMyTrades"
        >
          내 거래 보기
        </UiButton>
      </UiStickyActionBar>
    </template>
  </div>
</template>

<style scoped>
.wm-trade-complete {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-trade-complete__divider {
  margin: 0;
  border: 0;
  border-top: 1px solid var(--wm-color-line);
}

.wm-trade-complete__content {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-complete__heading {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-trade-complete__lead {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-trade-complete__sub {
  margin: var(--wm-space-4) 0 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-complete__text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: 1.6;
  color: var(--wm-color-sub);
}

.wm-trade-complete__text-action {
  display: flex;
  justify-content: center;
  margin-top: var(--wm-space-2);
}
</style>
