<script setup lang="ts">
import { UiButton } from '../../../components/ui';
import type { ConversationDetail } from '../types';
import type { ConversationTradePanelState } from '../utils/tradeReservationState';

defineProps<{
  conversation: ConversationDetail;
  panelState: ConversationTradePanelState;
  busy?: boolean;
}>();

const emit = defineEmits<{
  openConfirm: [];
  openReservation: [];
  openCompleteConfirm: [];
  openCancelConfirm: [];
  openCompleteDetail: [];
  requestViaMessage: [];
}>();
</script>

<template>
  <section
    class="wm-conv-action-panel"
    aria-label="거래 상태 및 작업"
    :data-panel-mode="panelState.mode"
    data-testid="conversation-trade-action-panel"
  >
    <!-- E02S: 작성자 · 거래 가능 (확정 가능) -->
    <template v-if="panelState.mode === 'AUTHOR_CAN_CONFIRM'">
      <UiButton
        variant="solid"
        tone="brand"
        size="large"
        full-width
        :disabled="busy || !panelState.canConfirm"
        data-testid="e02s-confirm-button"
        @click="emit('openConfirm')"
      >
        이 구매자와 거래 확정
      </UiButton>
      <p class="wm-conv-action-panel__hint">확정하면 게시글이 예약 중으로 변경돼요.</p>
    </template>

    <!-- E02SR: 작성자 · 현재 대화 상대와 예약 중 -->
    <template v-else-if="panelState.mode === 'AUTHOR_RESERVED_THIS'">
      <div class="wm-conv-action-panel__stack">
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          :disabled="busy || !panelState.canComplete"
          data-testid="e02sr-complete-button"
          @click="emit('openCompleteConfirm')"
        >
          거래 완료
        </UiButton>
        <div class="wm-conv-action-panel__sub-actions">
          <UiButton
            variant="text"
            tone="neutral"
            size="small"
            :disabled="busy || !panelState.canCancel"
            data-testid="e02sr-cancel-button"
            @click="emit('openCancelConfirm')"
          >
            예약 취소
          </UiButton>
          <UiButton
            variant="text"
            tone="neutral"
            size="small"
            :disabled="busy"
            data-testid="e02sr-detail-button"
            @click="emit('openReservation')"
          >
            예약 안내 보기
          </UiButton>
        </div>
      </div>
    </template>

    <!-- 작성자 · 다른 대화 상대와 예약 중 -->
    <template v-else-if="panelState.mode === 'AUTHOR_RESERVED_OTHER'">
      <div class="wm-conv-action-panel__banner wm-conv-action-panel__banner--warning" role="status">
        <p class="wm-conv-action-panel__banner-title">다른 구매자와 예약 중이에요</p>
        <p class="wm-conv-action-panel__banner-desc">
          중복으로 거래 확정할 수 없어요. 기존 예약을 취소한 뒤 다시 확정해 주세요.
        </p>
      </div>
    </template>

    <!-- E02SC: 작성자 · 거래 완료 -->
    <template v-else-if="panelState.mode === 'AUTHOR_COMPLETED'">
      <div
        class="wm-conv-action-panel__banner wm-conv-action-panel__banner--neutral"
        role="status"
        data-testid="e02sc-completed-banner"
      >
        <p class="wm-conv-action-panel__banner-title">거래가 완료됐어요</p>
        <p class="wm-conv-action-panel__banner-desc">대화 내역은 계속 확인할 수 있어요.</p>
        <UiButton
          variant="text"
          tone="neutral"
          size="small"
          data-testid="e02sc-complete-detail-button"
          @click="emit('openCompleteDetail')"
        >
          완료 내역 보기
        </UiButton>
      </div>
    </template>

    <!-- 구매자 · 거래 가능 -->
    <template v-else-if="panelState.mode === 'BUYER_AVAILABLE'">
      <div
        class="wm-conv-action-panel__banner wm-conv-action-panel__banner--neutral"
        role="status"
        data-testid="buyer-action-notice"
      >
        <p class="wm-conv-action-panel__banner-title">거래 확정은 작성자만 할 수 있어요</p>
        <p class="wm-conv-action-panel__banner-desc">
          약속이 정해졌다면 작성자에게 쪽지로 거래 확정을 요청해 주세요.
        </p>
        <UiButton
          variant="outlined"
          tone="neutral"
          size="small"
          data-testid="buyer-request-message-button"
          @click="emit('requestViaMessage')"
        >
          작성자에게 쪽지로 요청하기
        </UiButton>
      </div>
    </template>

    <!-- 구매자 · 내 대화에서 예약 중 -->
    <template v-else-if="panelState.mode === 'BUYER_RESERVED_THIS'">
      <div
        class="wm-conv-action-panel__banner wm-conv-action-panel__banner--info"
        role="status"
        data-testid="buyer-action-notice"
      >
        <p class="wm-conv-action-panel__banner-title">
          {{ conversation.other_member.nickname }}님과 약속 중이에요
        </p>
        <p class="wm-conv-action-panel__banner-desc">
          예약 취소나 거래 완료는 작성자만 변경할 수 있어요. 일정 변경이나 취소가 필요하면
          작성자에게 쪽지로 요청해 주세요.
        </p>
        <UiButton
          variant="outlined"
          tone="neutral"
          size="small"
          data-testid="buyer-request-message-button"
          @click="emit('requestViaMessage')"
        >
          작성자에게 쪽지로 요청하기
        </UiButton>
      </div>
    </template>

    <!-- 구매자 · 다른 회원과 예약 중 -->
    <template v-else-if="panelState.mode === 'BUYER_RESERVED_OTHER'">
      <div
        class="wm-conv-action-panel__banner wm-conv-action-panel__banner--warning"
        role="status"
        data-testid="buyer-action-notice"
      >
        <p class="wm-conv-action-panel__banner-title">다른 회원과 예약 중인 물품이에요</p>
        <p class="wm-conv-action-panel__banner-desc">
          예약 상태 변경은 작성자만 할 수 있어요. 필요한 내용은 작성자에게 쪽지로 문의해 주세요.
        </p>
      </div>
    </template>

    <!-- 구매자 · 거래 완료 -->
    <template v-else-if="panelState.mode === 'BUYER_COMPLETED'">
      <div
        class="wm-conv-action-panel__banner wm-conv-action-panel__banner--neutral"
        role="status"
        data-testid="e02sc-completed-banner"
      >
        <p class="wm-conv-action-panel__banner-title">거래가 완료됐어요</p>
        <p class="wm-conv-action-panel__banner-desc">대화 내역은 계속 확인할 수 있어요.</p>
      </div>
    </template>

    <!-- 삭제된 게시글 -->
    <template v-else>
      <div class="wm-conv-action-panel__banner wm-conv-action-panel__banner--neutral" role="status">
        <p class="wm-conv-action-panel__banner-title">삭제된 게시글이에요</p>
        <p class="wm-conv-action-panel__banner-desc">
          거래 상태 변경은 불가하며 기존 대화 내역만 확인할 수 있어요.
        </p>
      </div>
    </template>
  </section>
</template>

<style scoped>
.wm-conv-action-panel {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-conv-action-panel__hint {
  margin: 0;
  text-align: center;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-conv-action-panel__stack {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-conv-action-panel__sub-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--wm-space-4);
}

.wm-conv-action-panel__banner {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.wm-conv-action-panel__banner--warning {
  background-color: var(--wm-color-brand-surface);
  border: 1px solid var(--wm-color-brand-accent);
}

.wm-conv-action-panel__banner--info {
  background-color: var(--wm-color-action-surface);
  border: 1px solid var(--wm-color-line);
}

.wm-conv-action-panel__banner--neutral {
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-conv-action-panel__banner-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-conv-action-panel__banner-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}
</style>
