<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { UiBottomSheet, UiButton } from '../../../components/ui';
import { isApiError } from '../../../types/apiError';
import { createOrderReservation } from '../api/orderReservationApi';
import { createSaleSnapshot, setActiveOrderReservation } from '../store/orderReservationStore';
import type { ActiveOrderReservationSession, SaleDetail } from '../types';
import { formatKrw } from '../utils/formatters';
import {
  calculateOrderTotal,
  clampQuantity,
  formatRemainingCountdown,
  generateClientRequestId,
  MIN_ORDER_QUANTITY,
  resolveQuantityBounds,
  resolveReservationError,
  type ReservationErrorFeedback,
} from '../utils/reservationPolicy';

interface PendingReservationRequest {
  saleId: string;
  quantity: number;
  clientRequestId: string;
}

const props = defineProps<{
  open: boolean;
  sale: SaleDetail;
}>();

const emit = defineEmits<{
  'update:open': [value: boolean];
  reserved: [session: ActiveOrderReservationSession];
  'refresh-sale': [];
  'require-login': [];
}>();

const bounds = computed(() => resolveQuantityBounds(props.sale));

const quantity = ref<number>(bounds.value.max > 0 ? MIN_ORDER_QUANTITY : 0);
const submitting = ref(false);
const errorFeedback = ref<ReservationErrorFeedback | null>(null);
const pendingRequest = ref<PendingReservationRequest | null>(null);

let activeAbort: AbortController | null = null;

const priceSummary = computed(() =>
  calculateOrderTotal(props.sale.unit_price, quantity.value, props.sale.delivery_fee),
);

const deliveryFeeBreakdownText = computed(() =>
  props.sale.delivery_fee > 0
    ? `배송비 ${formatKrw(props.sale.delivery_fee)}`
    : '배송비 0원 (무료배송)',
);

const priceBreakdownText = computed(() => {
  const unitText = formatKrw(props.sale.unit_price);
  if (quantity.value <= 1) {
    return `상품가 ${unitText} + ${deliveryFeeBreakdownText.value}`;
  }
  return `상품가 ${unitText} × ${quantity.value} + ${deliveryFeeBreakdownText.value}`;
});

const isDecreaseDisabled = computed(
  () => submitting.value || bounds.value.max <= 0 || quantity.value <= bounds.value.min,
);

const isIncreaseDisabled = computed(
  () => submitting.value || bounds.value.max <= 0 || quantity.value >= bounds.value.max,
);

const isSubmitDisabled = computed(
  () => submitting.value || bounds.value.max <= 0 || quantity.value < MIN_ORDER_QUANTITY,
);

const primaryButtonLabel = computed(() => {
  if (errorFeedback.value?.keepClientRequestId) {
    return '같은 요청으로 다시 시도';
  }
  return '배송지 입력하기';
});

function resetSheetState() {
  errorFeedback.value = null;
  pendingRequest.value = null;
  quantity.value = bounds.value.max > 0 ? MIN_ORDER_QUANTITY : 0;
}

function updateQuantity(nextValue: number) {
  if (submitting.value || bounds.value.max <= 0) {
    return;
  }
  const clamped = clampQuantity(nextValue, bounds.value.min, bounds.value.max);
  if (clamped === quantity.value) {
    return;
  }
  quantity.value = clamped;
  // 수량이 바뀌면 이전 UUID와 충돌(IDEMPOTENCY_CONFLICT)하지 않도록 요청 키를 초기화한다.
  pendingRequest.value = null;
  errorFeedback.value = null;
}

function handleDecrease() {
  updateQuantity(quantity.value - 1);
}

function handleIncrease() {
  updateQuantity(quantity.value + 1);
}

// function closeSheet() {
//   if (submitting.value) {
//     return;
//   }
//   emit('update:open', false);
// }

function handleOpenChange(nextOpen: boolean) {
  if (!nextOpen && submitting.value) {
    return;
  }
  emit('update:open', nextOpen);
}

async function handleReserve() {
  if (isSubmitDisabled.value) {
    return;
  }

  let requestKey: string;
  if (
    pendingRequest.value &&
    pendingRequest.value.saleId === props.sale.id &&
    pendingRequest.value.quantity === quantity.value
  ) {
    requestKey = pendingRequest.value.clientRequestId;
  } else {
    requestKey = generateClientRequestId();
    pendingRequest.value = {
      saleId: props.sale.id,
      quantity: quantity.value,
      clientRequestId: requestKey,
    };
  }

  activeAbort?.abort();
  activeAbort = new AbortController();
  submitting.value = true;
  errorFeedback.value = null;

  try {
    const { reservation, serverTime } = await createOrderReservation(
      {
        client_request_id: requestKey,
        sale_id: props.sale.id,
        quantity: quantity.value,
      },
      activeAbort.signal,
    );

    if (reservation.state === 'CONSUMED') {
      pendingRequest.value = null;
      errorFeedback.value = {
        title: '이미 주문으로 전환된 확보 건이에요',
        message: '진행 중인 주문을 확인해 주세요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: 'RESERVATION_NOT_AVAILABLE',
      };
      emit('refresh-sale');
      return;
    }

    if (reservation.state === 'RELEASED') {
      pendingRequest.value = null;
      errorFeedback.value = {
        title: '이미 해제된 확보 건이에요',
        message: '기존 확보가 종료되어 사용할 수 없어요. 새로 구매하기를 눌러 다시 확보해 주세요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: 'RESERVATION_NOT_AVAILABLE',
      };
      emit('refresh-sale');
      return;
    }

    const serverNowMs =
      serverTime && !Number.isNaN(Date.parse(serverTime)) ? Date.parse(serverTime) : Date.now();
    const countdown = formatRemainingCountdown(reservation.expires_at, serverNowMs);
    if (countdown.isExpired) {
      pendingRequest.value = null;
      errorFeedback.value = {
        title: '재고 확보 기한이 만료됐어요',
        message: '확보 기한은 연장되지 않아요. 상품 상태를 확인한 뒤 새로 확보해 주세요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: 'RESERVATION_EXPIRED',
      };
      emit('refresh-sale');
      return;
    }

    pendingRequest.value = null;
    const session = setActiveOrderReservation(
      reservation,
      createSaleSnapshot(props.sale),
      serverTime,
    );
    emit('reserved', session);
    emit('update:open', false);
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    const feedback = resolveReservationError(error);
    if (!feedback.keepClientRequestId) {
      pendingRequest.value = null;
    }
    errorFeedback.value = feedback;
    if (feedback.shouldRefreshSale) {
      emit('refresh-sale');
    }
  } finally {
    submitting.value = false;
  }
}

watch(
  () => props.open,
  (isOpen) => {
    if (isOpen) {
      resetSheetState();
    } else {
      activeAbort?.abort();
      activeAbort = null;
      submitting.value = false;
    }
  },
);

watch(
  bounds,
  (nextBounds) => {
    if (nextBounds.max <= 0) {
      quantity.value = 0;
      pendingRequest.value = null;
      return;
    }
    const clamped = clampQuantity(
      quantity.value <= 0 ? MIN_ORDER_QUANTITY : quantity.value,
      nextBounds.min,
      nextBounds.max,
    );
    if (clamped !== quantity.value) {
      quantity.value = clamped;
      pendingRequest.value = null;
    }
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  activeAbort?.abort();
});
</script>

<template>
  <UiBottomSheet
    :open="open"
    title="구매 수량"
    height="hug"
    :loading="submitting"
    :close-on-backdrop="!submitting"
    :close-on-esc="!submitting"
    @update:open="handleOpenChange"
  >
    <div class="wm-qty-sheet" data-testid="sale-quantity-sheet">
      <p class="wm-qty-sheet__product" data-testid="quantity-product-summary">
        {{ sale.title }} · {{ formatKrw(sale.unit_price) }}
      </p>

      <p class="wm-qty-sheet__limit" data-testid="quantity-limit-hint">
        {{ bounds.limitHint }}
      </p>

      <div class="wm-qty-stepper" role="group" aria-label="구매 수량 조절">
        <button
          type="button"
          class="wm-qty-stepper__btn"
          aria-label="수량 1 감소"
          :disabled="isDecreaseDisabled"
          data-testid="quantity-decrease"
          @click="handleDecrease"
        >
          −
        </button>

        <span class="wm-qty-stepper__value" aria-live="polite" data-testid="quantity-value">
          {{ quantity }}
        </span>

        <button
          type="button"
          class="wm-qty-stepper__btn"
          aria-label="수량 1 증가"
          :disabled="isIncreaseDisabled"
          data-testid="quantity-increase"
          @click="handleIncrease"
        >
          +
        </button>
      </div>

      <div v-if="bounds.disabledReason" class="wm-qty-alert wm-qty-alert--muted" role="status">
        <p class="wm-qty-alert__message" data-testid="quantity-disabled-reason">
          {{ bounds.disabledReason }}
        </p>
      </div>

      <div v-if="quantity > 0" class="wm-qty-total">
        <p class="wm-qty-total__amount" data-testid="quantity-total-amount">
          총 {{ formatKrw(priceSummary.totalAmount) }}
        </p>
        <p class="wm-qty-total__breakdown" data-testid="quantity-price-breakdown">
          {{ priceBreakdownText }}
        </p>
      </div>

      <p class="wm-qty-sheet__notice" data-testid="quantity-hold-notice">
        수량 선택 중에는 재고가 확보되지 않아요.
      </p>

      <div
        v-if="errorFeedback"
        class="wm-qty-alert wm-qty-alert--error"
        role="alert"
        data-testid="quantity-error-alert"
      >
        <p class="wm-qty-alert__title">{{ errorFeedback.title }}</p>
        <p class="wm-qty-alert__message">{{ errorFeedback.message }}</p>
        <div
          v-if="errorFeedback.actionKind === 'LOGIN' || errorFeedback.actionKind === 'REFRESH'"
          class="wm-qty-alert__actions"
        >
          <UiButton
            v-if="errorFeedback.actionKind === 'LOGIN'"
            variant="outlined"
            tone="action"
            size="small"
            data-testid="quantity-error-login"
            @click="emit('require-login')"
          >
            로그인하기
          </UiButton>
          <UiButton
            v-else-if="errorFeedback.actionKind === 'REFRESH'"
            variant="outlined"
            tone="neutral"
            size="small"
            data-testid="quantity-error-refresh"
            @click="emit('refresh-sale')"
          >
            최신 상태 다시 확인
          </UiButton>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="wm-qty-sheet__footer">
        <UiButton
          tone="action"
          variant="solid"
          size="large"
          full-width
          :disabled="isSubmitDisabled"
          :loading="submitting"
          loading-label="재고 확보 중"
          data-testid="quantity-submit-cta"
          @click="handleReserve"
        >
          {{ primaryButtonLabel }}
        </UiButton>

        <!-- <UiButton
          tone="neutral"
          variant="text"
          size="small"
          :disabled="submitting"
          data-testid="quantity-close-btn"
          @click="closeSheet"
        >
          닫기
        </UiButton> -->
      </div>
    </template>
  </UiBottomSheet>
</template>

<style scoped>
.wm-qty-sheet {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-qty-sheet__product {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-qty-sheet__limit {
  margin: calc(var(--wm-space-2) * -1) 0 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-qty-stepper {
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-4);
}

.wm-qty-stepper__btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: var(--wm-control-height);
  height: var(--wm-control-height);
  min-width: var(--wm-touch-min);
  min-height: var(--wm-touch-min);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-soft);
  color: var(--wm-color-ink);
  font-size: 1.25rem;
  font-weight: 600;
  cursor: pointer;
  transition: background-color var(--wm-transition-fast);
}

.wm-qty-stepper__btn:hover:not(:disabled) {
  background-color: var(--wm-color-line);
}

.wm-qty-stepper__btn:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-qty-stepper__btn:disabled {
  background-color: var(--wm-color-gray);
  border-color: transparent;
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-qty-stepper__value {
  min-width: 32px;
  text-align: center;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-qty-total {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-qty-total__amount {
  margin: 0;
  font-size: var(--wm-text-display-size);
  line-height: var(--wm-text-display-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-qty-total__breakdown {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-qty-sheet__notice {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-qty-alert {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-qty-alert--muted {
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-gray);
}

.wm-qty-alert--error {
  border: 1px solid var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
}

.wm-qty-alert__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-error);
}

.wm-qty-alert__message {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-qty-alert__actions {
  margin-top: var(--wm-space-2);
  display: flex;
  gap: var(--wm-space-2);
}

.wm-qty-sheet__footer {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-2);
}
</style>
