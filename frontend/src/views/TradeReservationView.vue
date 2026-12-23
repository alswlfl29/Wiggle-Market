<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import TradeReservationSummaryCard from '../features/trade/components/TradeReservationSummaryCard.vue';
import { useConversationTradeContext } from '../features/trade/composables/useConversationTradeContext';
import { buildLoginRedirectPath } from '../features/trade/utils/tradeDetailState';

const route = useRoute();
const router = useRouter();

const conversationId = computed(() => String(route.params.conversationId ?? '').trim());
const { conversation, trade, loading, loadError, isAuthor, panelState, load } =
  useConversationTradeContext(conversationId);

const otherNickname = computed(() => conversation.value?.other_member.nickname ?? '상대방');

function handleGoToCancelConfirm() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}/cancel-confirm`);
}

function handleGoToCompleteConfirm() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}/complete-confirm`);
}

function handleGoToCompleteDetail() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}/complete`);
}

function handleGoToConversation() {
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}`);
}

function handleGoToLogin() {
  void router.push(buildLoginRedirectPath(route.fullPath));
}
</script>

<template>
  <div class="wm-trade-reservation" data-testid="trade-reservation-page">
    <UiStateView
      v-if="loading"
      state="loading"
      title="예약 정보를 불러오는 중"
      description="현재 예약 상태를 확인하고 있어요."
      :skeleton-count="3"
      compact
      data-testid="trade-reservation-loading"
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.kind === 'FORBIDDEN' ? 'forbidden' : 'error'"
      :title="loadError.title"
      :description="loadError.description"
      :action-label="loadError.kind === 'UNAUTHENTICATED' ? '로그인하기' : '다시 시도'"
      compact
      data-testid="trade-reservation-load-error"
      @action="loadError.kind === 'UNAUTHENTICATED' ? handleGoToLogin() : load()"
    />

    <template v-else-if="conversation && panelState">
      <TradeReservationSummaryCard :post="conversation.post" :trade="trade" />

      <hr class="wm-trade-reservation__divider" />

      <!-- 이미 거래 완료됨 -->
      <section
        v-if="conversation.post.status === 'COMPLETED'"
        class="wm-trade-reservation__content"
        role="status"
        data-testid="trade-reservation-already-completed"
      >
        <h1 class="wm-trade-reservation__heading">거래가 이미 완료되었어요</h1>
        <p class="wm-trade-reservation__lead">
          완료된 거래는 예약을 취소하거나 되돌릴 수 없어요. 대화 내역은 계속 확인할 수 있어요.
        </p>
        <div class="wm-trade-reservation__actions">
          <UiButton
            variant="solid"
            tone="brand"
            size="large"
            full-width
            data-testid="trade-reservation-go-complete"
            @click="handleGoToCompleteDetail"
          >
            거래 완료 내역 보기
          </UiButton>
          <UiButton
            variant="outlined"
            tone="neutral"
            size="large"
            full-width
            @click="handleGoToConversation"
          >
            대화로 돌아가기
          </UiButton>
        </div>
      </section>

      <!-- 예약 중이 아닌 경우(취소되어 거래 가능 복귀 등) -->
      <section
        v-else-if="conversation.post.status !== 'RESERVED'"
        class="wm-trade-reservation__content"
        role="status"
        data-testid="trade-reservation-not-reserved"
      >
        <h1 class="wm-trade-reservation__heading">현재 진행 중인 예약이 없어요</h1>
        <p class="wm-trade-reservation__lead">
          예약이 취소되어 게시글이 거래 가능 상태로 돌아갔어요. 대화방에서 다시 거래를 진행할 수
          있어요.
        </p>
        <div class="wm-trade-reservation__actions">
          <UiButton
            variant="solid"
            tone="brand"
            size="large"
            full-width
            data-testid="trade-reservation-return-chat"
            @click="handleGoToConversation"
          >
            대화로 돌아가기
          </UiButton>
        </div>
      </section>

      <!-- D05 예약 중 본문 -->
      <template v-else>
        <section class="wm-trade-reservation__content" aria-labelledby="trade-reservation-heading">
          <h1 id="trade-reservation-heading" class="wm-trade-reservation__heading">
            {{
              panelState.mode === 'AUTHOR_RESERVED_OTHER' ||
              panelState.mode === 'BUYER_RESERVED_OTHER'
                ? '다른 회원과 예약 중인 물품이에요'
                : `${otherNickname}님과 약속 중이에요`
            }}
          </h1>
          <p class="wm-trade-reservation__lead">거래 장소와 시간은 쪽지로 정해 주세요.</p>

          <h2 class="wm-trade-reservation__sub">거래 안내</h2>
          <p class="wm-trade-reservation__text">
            직거래 장소와 시간을 서로 확인해 주세요.
            <br />
            물품 전달과 현장 결제는 직접 진행해요.
          </p>
        </section>

        <!-- 작성자 + 현재 대화 예약 -->
        <template v-if="panelState.mode === 'AUTHOR_RESERVED_THIS'">
          <div class="wm-trade-reservation__secondary-wrap">
            <UiButton
              variant="solid"
              tone="neutral"
              size="large"
              full-width
              :disabled="!panelState.canCancel"
              data-testid="d05-cancel-button"
              @click="handleGoToCancelConfirm"
            >
              예약 취소
            </UiButton>
            <UiButton
              variant="text"
              tone="neutral"
              size="small"
              data-testid="d05-back-to-chat-button"
              @click="handleGoToConversation"
            >
              대화 내역 보기
            </UiButton>
          </div>

          <UiStickyActionBar aria-label="예약 중 거래 작업">
            <UiButton
              variant="solid"
              tone="brand"
              size="large"
              full-width
              :disabled="!panelState.canComplete"
              data-testid="d05-complete-button"
              @click="handleGoToCompleteConfirm"
            >
              거래 완료
            </UiButton>
          </UiStickyActionBar>
        </template>

        <!-- 구매자 또는 다른 대화 예약 -->
        <template v-else>
          <div
            class="wm-trade-reservation__notice"
            role="status"
            data-testid="d05-buyer-only-notice"
          >
            <p class="wm-trade-reservation__notice-title">
              {{
                isAuthor
                  ? '다른 대화 상대와 예약 중이에요'
                  : '예약 취소와 거래 완료는 작성자만 변경할 수 있어요'
              }}
            </p>
            <p class="wm-trade-reservation__notice-desc">
              {{
                isAuthor
                  ? '예약된 대화방에서 취소 또는 완료를 진행해 주세요.'
                  : '일정 변경이나 취소가 필요하면 작성자에게 쪽지로 요청해 주세요.'
              }}
            </p>
          </div>

          <UiStickyActionBar aria-label="쪽지 이동">
            <UiButton
              variant="solid"
              tone="brand"
              size="large"
              full-width
              data-testid="d05-request-message-button"
              @click="handleGoToConversation"
            >
              {{ isAuthor ? '대화로 돌아가기' : '작성자에게 쪽지로 요청하기' }}
            </UiButton>
          </UiStickyActionBar>
        </template>
      </template>
    </template>
  </div>
</template>

<style scoped>
.wm-trade-reservation {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-trade-reservation__divider {
  margin: 0;
  border: 0;
  border-top: 1px solid var(--wm-color-line);
}

.wm-trade-reservation__content {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-reservation__heading {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-trade-reservation__lead {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-trade-reservation__sub {
  margin: var(--wm-space-4) 0 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-reservation__text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: 1.6;
  color: var(--wm-color-sub);
}

.wm-trade-reservation__secondary-wrap,
.wm-trade-reservation__actions {
  margin-top: var(--wm-space-3);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--wm-space-2);
}

.wm-trade-reservation__notice {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-trade-reservation__notice-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-reservation__notice-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}
</style>
