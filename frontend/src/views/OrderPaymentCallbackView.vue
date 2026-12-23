<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import {
  confirmOrderPayment,
  fetchOrderByRequestId,
  reportOrderPaymentInterruption,
} from '../features/orders/api/orderApi';
import { patchCachedOrderSummary } from '../features/orders/state/orderListCache';
import {
  clearPaymentContext,
  getExpectedPaymentSession,
  getLastOrderRequestId,
  isValidOrderId,
  savePendingRecheckHint,
} from '../features/orders/state/paymentSessionStore';
import type { OrderDetail, OrderResult } from '../features/orders/types';
import {
  formatKrw,
  formatOrderDateTime,
  isOrderUnresolved,
} from '../features/orders/utils/orderState';
import { markOrderFlowTerminated } from '../lib/navigation';
import { isApiError } from '../types/apiError';

type CallbackPhase = 'processing' | 'completed' | 'error';

interface CallbackErrorState {
  state: 'forbidden' | 'error';
  kind:
    | 'unauthorized'
    | 'missing_order'
    | 'missing_params'
    | 'amount_mismatch'
    | 'key_mismatch'
    | 'uncertain'
    | 'error';
  title: string;
  description: string;
  actionLabel: string;
  secondaryActionLabel?: string;
}

const route = useRoute();
const router = useRouter();

const isSuccessCallback = computed(
  () => route.name === 'order-payment-success' || route.name === 'order-payment-success-recover',
);

const phase = ref<CallbackPhase>('processing');
const completedOrder = ref<OrderDetail | null>(null);
const resolvedOrderId = ref<string | null>(null);
const errorState = ref<CallbackErrorState | null>(null);

let abortController: AbortController | null = null;
let inFlight = false;

function firstQuery(value: unknown): string {
  if (Array.isArray(value)) {
    return typeof value[0] === 'string' ? value[0].trim() : '';
  }
  return typeof value === 'string' ? value.trim() : '';
}

function parsePositiveAmount(raw: string): number | null {
  if (!/^[1-9][0-9]*$/.test(raw)) {
    return null;
  }
  const parsed = Number(raw);
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null;
}

async function handleServerOrderResult(
  orderId: string,
  result: OrderResult,
  httpStatus: number,
  fallbackReason?: string | null,
) {
  patchCachedOrderSummary(result.order);

  const unresolved =
    httpStatus === 202 ||
    result.result === 'CHECK_REQUIRED' ||
    Boolean(result.order.requires_result_check) ||
    isOrderUnresolved(result.order);

  if (unresolved) {
    savePendingRecheckHint(orderId, result.next_check_after_seconds);
    await router.replace({
      name: 'order-payment',
      params: { orderId },
      query: { phase: 'checking' },
    });
    return;
  }

  if (
    result.result === 'CONFIRMED' ||
    result.result === 'NO_CHARGE' ||
    result.order.status === 'PAID'
  ) {
    clearPaymentContext(orderId);
    markOrderFlowTerminated(orderId, 'completed');
    completedOrder.value = result.order;
    phase.value = 'completed';
    return;
  }

  clearPaymentContext(orderId);
  markOrderFlowTerminated(
    orderId,
    result.order.status === 'EXPIRED'
      ? 'expired'
      : result.order.status === 'CANCELLED'
        ? 'cancelled'
        : 'failed',
  );
  await router.replace({
    name: 'order-payment',
    params: { orderId },
    query: {
      phase: 'failed',
      reason: fallbackReason || result.result || result.order.status,
    },
  });
}

async function resolveOrderIdentifiers(signal: AbortSignal): Promise<{
  orderId: string | null;
  orderNumber: string | null;
  recoveredResult: OrderResult | null;
}> {
  const paramOrderId = String(route.params.orderId ?? '');
  const queryOrderNumber = firstQuery(route.query.orderId);

  const hasValidParamOrderId = isValidOrderId(paramOrderId);
  const needsLookup =
    !hasValidParamOrderId || (isSuccessCallback.value && queryOrderNumber.length === 0);

  if (!needsLookup) {
    return {
      orderId: paramOrderId,
      orderNumber: queryOrderNumber || null,
      recoveredResult: null,
    };
  }

  const savedRequestId = getLastOrderRequestId();
  if (!savedRequestId) {
    return {
      orderId: hasValidParamOrderId ? paramOrderId : null,
      orderNumber: queryOrderNumber || null,
      recoveredResult: null,
    };
  }

  try {
    const recovered = await fetchOrderByRequestId(savedRequestId);
    if (signal.aborted) {
      return { orderId: null, orderNumber: null, recoveredResult: null };
    }
    return {
      orderId: hasValidParamOrderId ? paramOrderId : recovered.order.id,
      orderNumber: queryOrderNumber || recovered.order.order_number,
      recoveredResult: recovered,
    };
  } catch (error) {
    if (isApiError(error) && error.status === 401) {
      throw error;
    }
    return {
      orderId: hasValidParamOrderId ? paramOrderId : null,
      orderNumber: queryOrderNumber || null,
      recoveredResult: null,
    };
  }
}

async function processCallback() {
  if (inFlight) {
    return;
  }
  inFlight = true;
  abortController?.abort();
  const controller = new AbortController();
  abortController = controller;

  phase.value = 'processing';
  errorState.value = null;

  try {
    const { orderId, orderNumber, recoveredResult } = await resolveOrderIdentifiers(
      controller.signal,
    );
    if (controller.signal.aborted) {
      return;
    }

    if (!orderId || !isValidOrderId(orderId)) {
      errorState.value = {
        state: 'error',
        kind: 'missing_order',
        title: '주문 정보를 찾지 못했어요',
        description:
          '복귀 경로에 주문 번호가 없어 주문을 특정하지 못했어요. 내 주문 내역에서 실제 결제 상태를 확인해 주세요.',
        actionLabel: '내 주문 내역',
        secondaryActionLabel: '홈으로 이동',
      };
      phase.value = 'error';
      return;
    }

    resolvedOrderId.value = orderId;

    // 0원 주문이나 이미 서버에서 확정된 주문을 UUID 복구로 찾은 경우 즉시 결과 반영
    if (
      recoveredResult &&
      recoveredResult.order.status === 'PAID' &&
      !isOrderUnresolved(recoveredResult.order)
    ) {
      clearPaymentContext(orderId);
      markOrderFlowTerminated(orderId, 'completed');
      completedOrder.value = recoveredResult.order;
      phase.value = 'completed';
      return;
    }

    if (isSuccessCallback.value) {
      const paymentKey = firstQuery(route.query.paymentKey);
      const amount = parsePositiveAmount(firstQuery(route.query.amount));

      if (!paymentKey || !orderNumber || amount === null) {
        errorState.value = {
          state: 'error',
          kind: 'missing_params',
          title: '결제 복귀 정보가 누락됐어요',
          description:
            '결제 키·주문번호·결제 금액이 완전하지 않아 승인을 진행하지 않았어요. 주문 상태에서 실제 결제 여부를 확인해 주세요.',
          actionLabel: '주문 상태 확인',
          secondaryActionLabel: '내 주문 내역',
        };
        phase.value = 'error';
        return;
      }

      const expected = getExpectedPaymentSession(orderId);
      if (expected && (expected.amount !== amount || expected.order_number !== orderNumber)) {
        errorState.value = {
          state: 'error',
          kind: 'amount_mismatch',
          title: '결제 금액 또는 주문번호가 일치하지 않아요',
          description:
            '요청한 주문 금액과 복귀된 결제 정보가 달라 승인을 중단했어요. 실제 결제 여부는 주문 상태에서 확인해 주세요.',
          actionLabel: '주문 상태 확인',
          secondaryActionLabel: '내 주문 내역',
        };
        phase.value = 'error';
        return;
      }

      const confirmed = await confirmOrderPayment(
        orderId,
        {
          order_number: orderNumber,
          payment_key: paymentKey,
          amount,
        },
        controller.signal,
      );
      if (controller.signal.aborted) {
        return;
      }
      await handleServerOrderResult(orderId, confirmed.data, confirmed.httpStatus);
      return;
    }

    // failUrl 복귀 시에도 URL 쿼리만으로 실패를 확정하지 않고 반드시 ORDER-07로 서버 확인을 요청한다.
    const providerCode = firstQuery(route.query.code) || null;
    const interrupted = await reportOrderPaymentInterruption(
      orderId,
      { provider_code: providerCode },
      controller.signal,
    );
    if (controller.signal.aborted) {
      return;
    }
    await handleServerOrderResult(
      orderId,
      interrupted.data,
      interrupted.httpStatus,
      providerCode ?? interrupted.data.result,
    );
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }

    if (isApiError(error)) {
      if (
        error.status === 401 ||
        error.code === 'UNAUTHENTICATED' ||
        error.code === 'UNAUTHORIZED'
      ) {
        errorState.value = {
          state: 'forbidden',
          kind: 'unauthorized',
          title: '로그인이 필요해요',
          description: '결제 결과를 확인하려면 일반 회원으로 다시 로그인해 주세요.',
          actionLabel: '로그인하러 가기',
          secondaryActionLabel: '내 주문 내역',
        };
        phase.value = 'error';
        return;
      }

      if (error.code === 'PAYMENT_AMOUNT_MISMATCH') {
        errorState.value = {
          state: 'error',
          kind: 'amount_mismatch',
          title: '결제 금액이 주문 금액과 일치하지 않아요',
          description:
            error.message ||
            '서버에서 확인한 주문 금액과 달라 결제가 승인되지 않았어요. 주문 상태에서 확인해 주세요.',
          actionLabel: '주문 상태 확인',
          secondaryActionLabel: '내 주문 내역',
        };
        phase.value = 'error';
        return;
      }

      if (error.code === 'PAYMENT_KEY_MISMATCH') {
        errorState.value = {
          state: 'error',
          kind: 'key_mismatch',
          title: '결제 식별 정보가 일치하지 않아요',
          description:
            error.message ||
            '이미 다른 결제 키와 연결된 주문이에요. 중복 결제를 막기 위해 주문 상태를 확인해 주세요.',
          actionLabel: '주문 상태 확인',
          secondaryActionLabel: '내 주문 내역',
        };
        phase.value = 'error';
        return;
      }

      if (error.code === 'ORDER_EXPIRED' || error.code === 'STATE_CONFLICT') {
        if (resolvedOrderId.value) {
          await router.replace({
            name: 'order-payment',
            params: { orderId: resolvedOrderId.value },
          });
          return;
        }
      }
    }

    // 네트워크 오류·일시 장애 시 완료/실패를 단정 짓지 않고 서버 상태 재확인으로 안내한다.
    errorState.value = {
      state: 'error',
      kind: 'uncertain',
      title: '결제 결과를 아직 확인하지 못했어요',
      description:
        '네트워크 오류로 서버 응답을 받지 못했어요. 중복 결제를 막기 위해 다시 결제하지 말고 결제 상태를 확인해 주세요.',
      actionLabel: resolvedOrderId.value ? '결제 상태 확인' : '다시 시도',
      secondaryActionLabel: '내 주문 내역',
    };
    phase.value = 'error';
  } finally {
    inFlight = false;
  }
}

function handleErrorPrimaryAction() {
  const kind = errorState.value?.kind;
  if (kind === 'unauthorized') {
    void router.push({ path: '/login', query: { redirect: route.fullPath } });
    return;
  }
  if (kind === 'missing_order') {
    void router.push('/orders');
    return;
  }
  if (resolvedOrderId.value && kind === 'uncertain') {
    void router.replace({
      name: 'order-payment',
      params: { orderId: resolvedOrderId.value },
      query: { phase: 'checking' },
    });
    return;
  }
  if (resolvedOrderId.value) {
    void router.replace({
      name: 'order-payment',
      params: { orderId: resolvedOrderId.value },
    });
    return;
  }
  void processCallback();
}

function handleErrorSecondaryAction() {
  if (errorState.value?.kind === 'missing_order') {
    void router.push('/');
    return;
  }
  void router.push('/orders');
}

function goOrderDetail() {
  if (!completedOrder.value) {
    void router.replace('/orders');
    return;
  }
  void router.replace(`/orders/${encodeURIComponent(completedOrder.value.id)}`);
}

function goOrders() {
  void router.replace('/orders');
}

function goTicketing() {
  void router.replace('/ticketing');
}

const completedThumbnailUrl = computed(
  () => completedOrder.value?.product_snapshot?.gallery?.[0]?.content_url ?? null,
);

const completedFullAddress = computed(() => {
  const addr = completedOrder.value?.address;
  if (!addr) {
    return null;
  }
  return addr.detail_address ? `${addr.road_address} ${addr.detail_address}` : addr.road_address;
});

onMounted(() => {
  void processCallback();
});

onBeforeUnmount(() => {
  abortController?.abort();
});
</script>

<template>
  <div class="wm-payment-callback" data-testid="order-payment-callback-view">
    <UiStateView
      v-if="phase === 'processing'"
      state="loading"
      title="결제 결과를 확인하고 있어요"
      description="서버에서 결제 승인 여부를 확인하는 중이에요. 잠시만 기다려 주세요."
      :skeleton-count="3"
      data-testid="payment-callback-processing"
    />

    <UiStateView
      v-else-if="phase === 'error' && errorState"
      :state="errorState.state"
      :title="errorState.title"
      :description="errorState.description"
      :action-label="errorState.actionLabel"
      :secondary-action-label="errorState.secondaryActionLabel"
      data-testid="payment-callback-error"
      @action="handleErrorPrimaryAction"
      @secondary-action="handleErrorSecondaryAction"
    />

    <template v-else-if="phase === 'completed' && completedOrder">
      <header class="wm-callback-head">
        <UiBadge label="결제 완료" tone="positive" variant="soft" size="small" />
        <h1 class="wm-callback-head__title">주문이 완료됐어요</h1>
        <p class="wm-callback-head__desc">테스트 결제가 정상적으로 승인됐습니다.</p>
      </header>

      <section
        class="wm-callback-card"
        aria-label="결제 완료 주문 정보"
        data-testid="payment-callback-completed"
      >
        <div class="wm-callback-card__top">
          <div class="wm-callback-card__meta-head">
            <span class="wm-callback-card__order-no">
              주문번호 {{ completedOrder.order_number }}
            </span>
            <span v-if="completedOrder.paid_at" class="wm-callback-card__date">
              {{ formatOrderDateTime(completedOrder.paid_at) }}
            </span>
          </div>
          <UiBadge label="결제 완료" tone="positive" variant="soft" size="small" />
        </div>
        <div class="wm-callback-card__product">
          <img
            v-if="completedThumbnailUrl"
            :src="completedThumbnailUrl"
            :alt="completedOrder.product_name"
            class="wm-callback-card__thumb"
          />
          <div class="wm-callback-card__product-info">
            <p class="wm-callback-card__name">{{ completedOrder.product_name }}</p>
            <p class="wm-callback-card__meta">
              수량 {{ completedOrder.quantity }}개 · 배송비
              {{
                completedOrder.delivery_fee === 0 ? '무료' : formatKrw(completedOrder.delivery_fee)
              }}
            </p>
            <p class="wm-callback-card__total">총 {{ formatKrw(completedOrder.total_amount) }}</p>
          </div>
        </div>
      </section>

      <section
        v-if="completedOrder.address || completedOrder.dispatch_notice"
        class="wm-callback-card"
        aria-label="배송 정보"
      >
        <h2 class="wm-callback-card__section-title">배송 정보</h2>
        <dl class="wm-callback-dl">
          <div v-if="completedOrder.address" class="wm-callback-dl__row">
            <dt>받는 분</dt>
            <dd>{{ completedOrder.address.recipient_name }}</dd>
          </div>
          <div v-if="completedFullAddress" class="wm-callback-dl__row">
            <dt>주소</dt>
            <dd>{{ completedFullAddress }}</dd>
          </div>
          <div v-if="completedOrder.dispatch_notice" class="wm-callback-dl__row">
            <dt>출고 예정</dt>
            <dd>{{ completedOrder.dispatch_notice }}</dd>
          </div>
        </dl>
      </section>

      <div class="wm-callback-links">
        <UiButton variant="text" tone="neutral" size="small" @click="goOrders">
          내 주문 내역
        </UiButton>
        <UiButton variant="text" tone="neutral" size="small" @click="goTicketing">
          쇼핑 계속하기
        </UiButton>
      </div>

      <UiStickyActionBar aria-label="주문 상세 이동">
        <UiButton
          tone="brand"
          variant="solid"
          size="large"
          full-width
          data-testid="callback-view-order-detail"
          @click="goOrderDetail"
        >
          주문 상세 보기
        </UiButton>
      </UiStickyActionBar>
    </template>
  </div>
</template>

<style scoped>
.wm-payment-callback {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
  padding-bottom: 96px;
}

.wm-callback-head {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-2);
}

.wm-callback-head__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-callback-head__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-callback-card {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-callback-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-callback-card__meta-head {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.wm-callback-card__order-no {
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-sub);
  font-weight: 600;
}

.wm-callback-card__date {
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-muted);
}

.wm-callback-card__product {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-3);
}

.wm-callback-card__thumb {
  width: 64px;
  height: 64px;
  border-radius: var(--wm-radius-sm);
  object-fit: cover;
  flex-shrink: 0;
  background-color: var(--wm-color-soft);
}

.wm-callback-card__product-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.wm-callback-card__name {
  margin: 0;
  font-size: var(--wm-text-body-size);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-callback-card__meta {
  margin: 0;
  font-size: var(--wm-text-label-size);
  color: var(--wm-color-sub);
}

.wm-callback-card__total {
  margin: 4px 0 0;
  font-size: var(--wm-text-body-size);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-callback-card__section-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-callback-dl {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-callback-dl__row {
  display: flex;
  justify-content: space-between;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-label-size);
}

.wm-callback-dl__row dt {
  margin: 0;
  color: var(--wm-color-sub);
  flex-shrink: 0;
}

.wm-callback-dl__row dd {
  margin: 0;
  color: var(--wm-color-ink);
  font-weight: 600;
  text-align: right;
  word-break: keep-all;
}

.wm-callback-links {
  display: flex;
  justify-content: center;
  gap: var(--wm-space-4);
}
</style>
