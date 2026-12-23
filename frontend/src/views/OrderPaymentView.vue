<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import {
  fetchOrderByRequestId,
  fetchOrderDetail,
  fetchPaymentSession,
  reportOrderPaymentInterruption,
} from '../features/orders/api/orderApi';
import { useOrderResultPolling } from '../features/orders/composables/useOrderResultPolling';
import { patchCachedOrderSummary } from '../features/orders/state/orderListCache';
import {
  clearPaymentContext,
  consumePendingRecheckHint,
  getLastOrderRequestId,
  isValidOrderId,
  saveExpectedPaymentSession,
} from '../features/orders/state/paymentSessionStore';
import type { OrderDetail, OrderResult, PaymentSession } from '../features/orders/types';
import {
  formatKrw,
  formatOrderDateTime,
  isCancelUnresolved,
  isOrderUnresolved,
} from '../features/orders/utils/orderState';
import {
  TossSdkClientError,
  extractTossSdkErrorCode,
  requestTossTestCardPayment,
} from '../features/orders/utils/tossPaymentsSdk';
import { formatRemainingCountdown } from '../features/ticketing/utils/reservationPolicy';
import { markOrderFlowTerminated } from '../lib/navigation';
import { isApiError } from '../types/apiError';

type PaymentViewPhase = 'loading' | 'ready' | 'checking' | 'failed' | 'completed' | 'error';

interface ViewErrorState {
  state: 'forbidden' | 'error';
  kind: 'unauthorized' | 'forbidden' | 'not_found' | 'error';
  title: string;
  description: string;
  actionLabel: string;
  secondaryActionLabel?: string;
}

const route = useRoute();
const router = useRouter();

const rawOrderId = computed(() => String(route.params.orderId ?? ''));
const queryPhase = computed(() => {
  const value = Array.isArray(route.query.phase) ? route.query.phase[0] : route.query.phase;
  return typeof value === 'string' ? value : '';
});
const queryReason = computed(() => {
  const value = Array.isArray(route.query.reason) ? route.query.reason[0] : route.query.reason;
  return typeof value === 'string' ? value : '';
});

const phase = ref<PaymentViewPhase>('loading');
const order = ref<OrderDetail | null>(null);
const paymentSession = ref<PaymentSession | null>(null);
const serverTimeOffsetMs = ref(0);
const nowMs = ref(Date.now());
const errorState = ref<ViewErrorState | null>(null);

const launching = ref(false);
const launchError = ref<string | null>(null);
const interrupting = ref(false);
const failureReasonCode = ref<string | null>(null);

let loadAbort: AbortController | null = null;
let countdownTimer: number | null = null;

const polling = useOrderResultPolling({
  onResult(response) {
    return applyOrderResult(response.data, response.serverTime, null, {
      httpStatus: response.httpStatus,
      scheduleOnUnresolved: false,
    });
  },
  onFatalError(error) {
    loadAbort?.abort();
    stopCountdownTimer();
    errorState.value = classifyError(error);
    phase.value = 'error';
  },
  onLogout() {
    loadAbort?.abort();
    stopCountdownTimer();
    errorState.value = {
      state: 'forbidden',
      kind: 'unauthorized',
      title: '로그인이 필요해요',
      description: '로그아웃되어 결제 결과 자동 확인을 중단했어요. 다시 로그인한 뒤 확인해 주세요.',
      actionLabel: '로그인하러 가기',
      secondaryActionLabel: '내 주문 내역',
    };
    phase.value = 'error';
  },
});

const rechecking = polling.checking;
const recheckError = polling.errorMessage;
const nextCheckAfterSeconds = polling.nextCheckAfterSeconds;

const expiresAt = computed(() => paymentSession.value?.expires_at ?? order.value?.expires_at ?? '');

const countdown = computed(() => {
  if (!expiresAt.value) {
    return { remainingMs: 0, isExpired: true, formatted: '00:00' };
  }
  return formatRemainingCountdown(expiresAt.value, nowMs.value);
});

const isZeroAmountOrder = computed(() => {
  if (!order.value) {
    return false;
  }
  return order.value.total_amount === 0 || order.value.payment_provider === 'NO_CHARGE';
});

const productSubtotal = computed(() =>
  order.value ? order.value.unit_price * order.value.quantity : 0,
);

const isCancelChecking = computed(() =>
  order.value
    ? isCancelUnresolved(order.value.payment_status, order.value.latest_operation)
    : false,
);

const completedThumbnailUrl = computed(
  () => order.value?.product_snapshot?.gallery?.[0]?.content_url ?? null,
);

const completedFullAddress = computed(() => {
  const addr = order.value?.address;
  if (!addr) {
    return null;
  }
  return addr.detail_address ? `${addr.road_address} ${addr.detail_address}` : addr.road_address;
});

const failurePresentation = computed(() => {
  const current = order.value;
  const reason = failureReasonCode.value || queryReason.value;

  if (current?.status === 'EXPIRED' || reason === 'EXPIRED') {
    return {
      badge: '기한 만료',
      badgeTone: 'neutral' as const,
      subtitle: '결제 기한이 지나 주문이 종료됐어요.',
      confirmNote: '기존 결제가 승인되지 않은 것을 확인했어요.',
    };
  }
  if (current?.status === 'CANCELLED' || reason === 'CANCELLED') {
    const isLateCancel =
      current?.cancel_origin === 'SYSTEM_LATE_APPROVAL' ||
      current?.latest_operation?.origin === 'SYSTEM_LATE_APPROVAL';
    return {
      badge: '취소',
      badgeTone: 'neutral' as const,
      subtitle: isLateCancel
        ? '결제 기한 이후 승인이 확인되어 자동으로 전액 취소됐어요.'
        : '결제가 취소되어 주문이 종료됐어요.',
      confirmNote: '결제 취소 처리가 완료된 것을 확인했어요.',
    };
  }
  if (reason === 'USER_CANCEL' || reason === 'PAY_PROCESS_CANCELED') {
    return {
      badge: '미결제',
      badgeTone: 'error' as const,
      subtitle: '결제창을 닫아 결제가 중단됐어요.',
      confirmNote: '기존 결제가 승인되지 않은 것을 확인했어요.',
    };
  }
  return {
    badge: '미결제',
    badgeTone: 'error' as const,
    subtitle: '결제가 승인되지 않아 주문이 종료됐어요.',
    confirmNote: '기존 결제가 승인되지 않은 것을 확인했어요.',
  };
});

function syncServerClock(serverTime?: string | null) {
  if (!serverTime) {
    return;
  }
  const parsed = Date.parse(serverTime);
  if (Number.isFinite(parsed)) {
    serverTimeOffsetMs.value = parsed - Date.now();
    nowMs.value = parsed;
  }
}

function startCountdownTimer() {
  stopCountdownTimer();
  if (typeof window === 'undefined') {
    return;
  }
  countdownTimer = window.setInterval(() => {
    nowMs.value = Date.now() + serverTimeOffsetMs.value;
  }, 1000);
}

function stopCountdownTimer() {
  if (countdownTimer !== null && typeof window !== 'undefined') {
    window.clearInterval(countdownTimer);
    countdownTimer = null;
  }
}

function classifyError(error: unknown): ViewErrorState {
  if (isApiError(error)) {
    if (error.status === 401 || error.code === 'UNAUTHENTICATED' || error.code === 'UNAUTHORIZED') {
      return {
        state: 'forbidden',
        kind: 'unauthorized',
        title: '로그인이 필요해요',
        description: '본인 주문 결제는 일반 회원으로 로그인한 뒤 진행할 수 있어요.',
        actionLabel: '로그인하러 가기',
        secondaryActionLabel: '내 주문 내역',
      };
    }
    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        state: 'forbidden',
        kind: 'forbidden',
        title: '이 주문을 결제할 수 없어요',
        description: '본인이 생성한 주문만 결제를 진행할 수 있어요.',
        actionLabel: '내 주문 내역',
        secondaryActionLabel: '홈으로 이동',
      };
    }
    if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
      return {
        state: 'error',
        kind: 'not_found',
        title: '주문을 찾지 못했어요',
        description: '주문 정보가 없거나 접근할 수 없는 주문이에요.',
        actionLabel: '내 주문 내역',
        secondaryActionLabel: '홈으로 이동',
      };
    }
    return {
      state: 'error',
      kind: 'error',
      title: '결제 정보를 불러오지 못했어요',
      description: error.message || '잠시 후 다시 시도해 주세요.',
      actionLabel: '다시 시도',
      secondaryActionLabel: '내 주문 내역',
    };
  }
  return {
    state: 'error',
    kind: 'error',
    title: '결제 정보를 불러오지 못했어요',
    description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
    actionLabel: '다시 시도',
    secondaryActionLabel: '내 주문 내역',
  };
}

function applyOrderResult(
  result: OrderResult,
  serverTime?: string | null,
  reason?: string | null,
  options: { httpStatus?: number; scheduleOnUnresolved?: boolean } = {},
): boolean {
  syncServerClock(serverTime);
  order.value = result.order;
  patchCachedOrderSummary(result.order);

  const unresolved =
    options.httpStatus === 202 ||
    result.result === 'CHECK_REQUIRED' ||
    Boolean(result.order.requires_result_check) ||
    isOrderUnresolved(result.order);

  if (unresolved) {
    paymentSession.value = null;
    phase.value = 'checking';
    if (options.scheduleOnUnresolved !== false) {
      polling.scheduleNext(result.order.id, result.next_check_after_seconds);
    }
    return true;
  }

  polling.stop();

  if (
    result.result === 'CONFIRMED' ||
    result.result === 'NO_CHARGE' ||
    result.order.status === 'PAID'
  ) {
    paymentSession.value = null;
    clearPaymentContext(result.order.id);
    markOrderFlowTerminated(result.order.id, 'completed');
    phase.value = 'completed';
    return false;
  }

  if (
    result.result === 'FAILED' ||
    result.result === 'EXPIRED' ||
    result.result === 'CANCELLED' ||
    result.order.status === 'FAILED' ||
    result.order.status === 'EXPIRED' ||
    result.order.status === 'CANCELLED'
  ) {
    paymentSession.value = null;
    failureReasonCode.value = reason ?? result.result;
    clearPaymentContext(result.order.id);
    markOrderFlowTerminated(
      result.order.id,
      result.order.status === 'EXPIRED'
        ? 'expired'
        : result.order.status === 'CANCELLED'
          ? 'cancelled'
          : 'failed',
    );
    phase.value = 'failed';
    return false;
  }

  // PAYMENT_PENDING + READY 상태가 유지되면 세션 재조회 필요
  void loadPaymentView();
  return false;
}

function enterCheckingPhase(orderId: string, immediateRecheck: boolean) {
  paymentSession.value = null;
  phase.value = 'checking';
  const hintSeconds = consumePendingRecheckHint(orderId);
  if (hintSeconds !== null) {
    polling.scheduleNext(orderId, hintSeconds);
    return;
  }
  if (immediateRecheck) {
    void polling.recheckNow(orderId);
  } else {
    polling.scheduleNext(orderId, null);
  }
}

async function resolveOrderState(detail: OrderDetail, signal: AbortSignal) {
  order.value = detail;
  patchCachedOrderSummary(detail);

  const unresolved = Boolean(detail.requires_result_check) || isOrderUnresolved(detail);
  if (unresolved || queryPhase.value === 'checking') {
    if (!unresolved && detail.status !== 'PAYMENT_PENDING') {
      // 이미 확정 상태인데 checking 쿼리로 들어온 경우 서버 상태에 맞춰 분기한다.
      polling.stop();
      if (detail.status === 'PAID') {
        clearPaymentContext(detail.id);
        markOrderFlowTerminated(detail.id, 'completed');
        phase.value = 'completed';
        return;
      }
      failureReasonCode.value = queryReason.value || detail.status;
      clearPaymentContext(detail.id);
      markOrderFlowTerminated(
        detail.id,
        detail.status === 'EXPIRED'
          ? 'expired'
          : detail.status === 'CANCELLED'
            ? 'cancelled'
            : 'failed',
      );
      phase.value = 'failed';
      return;
    }
    enterCheckingPhase(detail.id, true);
    return;
  }

  // 서버가 PAID로 확정한 주문(0원 주문 포함)은 테스트 카드창/payment-session 호출을 생략한다.
  if (detail.status === 'PAID') {
    polling.stop();
    paymentSession.value = null;
    clearPaymentContext(detail.id);
    markOrderFlowTerminated(detail.id, 'completed');
    phase.value = 'completed';
    return;
  }

  if (detail.status === 'FAILED' || detail.status === 'EXPIRED' || detail.status === 'CANCELLED') {
    polling.stop();
    paymentSession.value = null;
    failureReasonCode.value = queryReason.value || detail.status;
    clearPaymentContext(detail.id);
    markOrderFlowTerminated(
      detail.id,
      detail.status === 'EXPIRED'
        ? 'expired'
        : detail.status === 'CANCELLED'
          ? 'cancelled'
          : 'failed',
    );
    phase.value = 'failed';
    return;
  }

  // 양수 결제 대기 주문만 ORDER-05 payment-session을 조회한다. (기한 만료도 서버 응답으로 확정)
  try {
    const sessionResponse = await fetchPaymentSession(detail.id, signal);
    if (signal.aborted) {
      return;
    }
    syncServerClock(sessionResponse.serverTime);
    paymentSession.value = sessionResponse.session;
    saveExpectedPaymentSession(sessionResponse.session);
    phase.value = 'ready';
    startCountdownTimer();
  } catch (error) {
    if (signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    if (isApiError(error) && error.code === 'PAYMENT_IN_PROGRESS') {
      enterCheckingPhase(detail.id, true);
      return;
    }
    if (isApiError(error) && error.code === 'ORDER_EXPIRED') {
      polling.stop();
      paymentSession.value = null;
      failureReasonCode.value = 'EXPIRED';
      clearPaymentContext(detail.id);
      markOrderFlowTerminated(detail.id, 'expired');
      phase.value = 'failed';
      return;
    }
    if (isApiError(error) && error.code === 'STATE_CONFLICT') {
      // 서버 상태가 변경됐을 수 있으므로 주문 상세를 한 번 다시 동기화한다.
      try {
        const refreshed = await fetchOrderDetail(detail.id, signal);
        if (signal.aborted) {
          return;
        }
        syncServerClock(refreshed.serverTime);
        order.value = refreshed.order;
        patchCachedOrderSummary(refreshed.order);
        if (Boolean(refreshed.order.requires_result_check) || isOrderUnresolved(refreshed.order)) {
          enterCheckingPhase(refreshed.order.id, true);
          return;
        }
        if (refreshed.order.status === 'PAID') {
          polling.stop();
          clearPaymentContext(refreshed.order.id);
          markOrderFlowTerminated(refreshed.order.id, 'completed');
          phase.value = 'completed';
          return;
        }
        polling.stop();
        failureReasonCode.value = refreshed.order.status;
        clearPaymentContext(refreshed.order.id);
        markOrderFlowTerminated(
          refreshed.order.id,
          refreshed.order.status === 'EXPIRED'
            ? 'expired'
            : refreshed.order.status === 'CANCELLED'
              ? 'cancelled'
              : 'failed',
        );
        phase.value = 'failed';
        return;
      } catch {
        // 재조회 실패 시 아래 공통 오류 처리로 전환
      }
    }
    errorState.value = classifyError(error);
    phase.value = 'error';
  }
}

async function loadPaymentView() {
  loadAbort?.abort();
  polling.stop();
  stopCountdownTimer();

  const controller = new AbortController();
  loadAbort = controller;

  phase.value = 'loading';
  errorState.value = null;
  launchError.value = null;
  recheckError.value = null;

  if (!isValidOrderId(rawOrderId.value)) {
    const savedRequestId = getLastOrderRequestId();
    if (savedRequestId) {
      try {
        const recovered = await fetchOrderByRequestId(savedRequestId);
        if (controller.signal.aborted) {
          return;
        }
        if (isValidOrderId(recovered.order.id)) {
          await router.replace({
            name: 'order-payment',
            params: { orderId: recovered.order.id },
            query: route.query,
          });
          return;
        }
      } catch {
        // 복구 실패 시 아래 주문 미존재 안내 표시
      }
    }
    errorState.value = {
      state: 'error',
      kind: 'not_found',
      title: '주문을 찾지 못했어요',
      description: '올바른 주문 번호가 아니에요. 내 주문 내역에서 주문을 확인해 주세요.',
      actionLabel: '내 주문 내역',
      secondaryActionLabel: '홈으로 이동',
    };
    phase.value = 'error';
    return;
  }

  try {
    const detailResponse = await fetchOrderDetail(rawOrderId.value, controller.signal);
    if (controller.signal.aborted) {
      return;
    }
    syncServerClock(detailResponse.serverTime);
    await resolveOrderState(detailResponse.order, controller.signal);
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    errorState.value = classifyError(error);
    phase.value = 'error';
  }
}

async function handleLaunchTossPayment() {
  if (
    !paymentSession.value ||
    !order.value ||
    launching.value ||
    interrupting.value ||
    countdown.value.isExpired
  ) {
    return;
  }

  launching.value = true;
  launchError.value = null;

  try {
    await requestTossTestCardPayment(paymentSession.value);
    // 정상 진입 시 토스 SDK가 successUrl 또는 failUrl로 브라우저를 이동시킨다.
  } catch (error) {
    const code = extractTossSdkErrorCode(error);
    if (
      error instanceof TossSdkClientError &&
      ['CLIENT_KEY_MISSING', 'SDK_LOAD_FAILED', 'SDK_INIT_FAILED', 'UNSUPPORTED_ENV'].includes(
        error.code,
      )
    ) {
      launchError.value = error.message;
      return;
    }

    // 결제창 닫기/중단/SDK 오류 시 임의로 실패 확정하지 않고 반드시 ORDER-07로 서버 확인을 요청한다.
    interrupting.value = true;
    try {
      const interruption = await reportOrderPaymentInterruption(order.value.id, {
        provider_code: code,
      });
      applyOrderResult(
        interruption.data,
        interruption.serverTime,
        code ?? interruption.data.result,
        { httpStatus: interruption.httpStatus },
      );
    } catch (interruptError) {
      if (isApiError(interruptError) && interruptError.status === 401) {
        polling.stop();
        errorState.value = classifyError(interruptError);
        phase.value = 'error';
      } else {
        // 중단 확인 응답조차 불명확하면 실패를 단정하지 않고 결과 확인 중 화면으로 전환하며 자동 확인을 예약한다.
        paymentSession.value = null;
        recheckError.value =
          '결제 중단 결과를 아직 확인하지 못했어요. 다시 결제하지 말고 결과 확인을 기다려 주세요.';
        phase.value = 'checking';
        polling.scheduleNext(order.value.id, null);
      }
    } finally {
      interrupting.value = false;
    }
  } finally {
    launching.value = false;
  }
}

async function handleRecheckPaymentStatus() {
  if (!order.value) {
    return;
  }
  await polling.recheckNow(order.value.id);
}

function handleErrorPrimaryAction() {
  const kind = errorState.value?.kind;
  if (kind === 'unauthorized') {
    void router.push({
      path: '/login',
      query: { redirect: route.fullPath },
    });
    return;
  }
  if (kind === 'forbidden' || kind === 'not_found') {
    void router.push('/orders');
    return;
  }
  void loadPaymentView();
}

function handleErrorSecondaryAction() {
  const kind = errorState.value?.kind;
  if (kind === 'unauthorized' || kind === 'error') {
    void router.push('/orders');
    return;
  }
  void router.push('/');
}

function goOrderDetail() {
  if (!order.value) {
    void router.replace('/orders');
    return;
  }
  void router.replace(`/orders/${encodeURIComponent(order.value.id)}`);
}

function goOrders() {
  void router.replace('/orders');
}

function goProductDetail() {
  if (!order.value?.sale_id) {
    void router.replace('/ticketing');
    return;
  }
  void router.replace(`/ticketing/${encodeURIComponent(order.value.sale_id)}`);
}

function goTicketing() {
  void router.replace('/ticketing');
}

watch(
  [rawOrderId, queryPhase],
  () => {
    void loadPaymentView();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  loadAbort?.abort();
  polling.stop();
  stopCountdownTimer();
});
</script>

<template>
  <div class="wm-payment" data-testid="order-payment-view">
    <UiStateView
      v-if="phase === 'loading'"
      state="loading"
      title="결제 정보를 불러오고 있어요"
      :skeleton-count="3"
      data-testid="payment-loading"
    />

    <UiStateView
      v-else-if="phase === 'error' && errorState"
      :state="errorState.state"
      :title="errorState.title"
      :description="errorState.description"
      :action-label="errorState.actionLabel"
      :secondary-action-label="errorState.secondaryActionLabel"
      data-testid="payment-error-state"
      @action="handleErrorPrimaryAction"
      @secondary-action="handleErrorSecondaryAction"
    />

    <!-- P01 · 테스트 결제 진입 -->
    <template v-else-if="phase === 'ready' && order && paymentSession">
      <ol class="wm-payment-steps" aria-label="주문 진행 단계">
        <li class="wm-payment-steps__item">1 배송지</li>
        <li class="wm-payment-steps__item">2 주문 확인</li>
        <li class="wm-payment-steps__item wm-payment-steps__item--active" aria-current="step">
          3 결제
        </li>
      </ol>

      <header class="wm-payment-head">
        <h1 class="wm-payment-head__title">결제를 마저 완료해 주세요</h1>
        <p class="wm-payment-head__desc">토스 테스트 결제창에서 결제를 진행해 주세요.</p>
      </header>

      <section
        v-if="countdown.isExpired"
        class="wm-payment-alert wm-payment-alert--error"
        role="alert"
        data-testid="payment-expired-banner"
      >
        <p class="wm-payment-alert__title">결제 기한이 만료됐어요</p>
        <p class="wm-payment-alert__desc">
          결제 기한({{ formatOrderDateTime(paymentSession.expires_at) }})이 지나 더 이상 결제할 수
          없어요.
        </p>
      </section>

      <section class="wm-payment-card" aria-label="결제 주문 요약" data-testid="payment-ready-card">
        <div class="wm-payment-card__top">
          <span class="wm-payment-card__order-no">주문 {{ paymentSession.order_number }}</span>
          <UiBadge
            :label="`남은 결제 시간 ${countdown.formatted}`"
            :tone="countdown.isExpired ? 'error' : 'brand'"
            variant="solid"
            size="small"
            data-testid="payment-countdown"
          />
        </div>

        <div class="wm-payment-card__product">
          <p class="wm-payment-card__name">{{ paymentSession.order_name }}</p>
          <p class="wm-payment-card__meta">수량 {{ order.quantity }}개</p>
        </div>

        <dl class="wm-payment-dl">
          <div class="wm-payment-dl__row">
            <dt>상품 금액</dt>
            <dd>{{ formatKrw(productSubtotal) }}</dd>
          </div>
          <div class="wm-payment-dl__row">
            <dt>배송비</dt>
            <dd>{{ order.delivery_fee === 0 ? '무료' : formatKrw(order.delivery_fee) }}</dd>
          </div>
          <div class="wm-payment-dl__row wm-payment-dl__row--total">
            <dt>총 결제 금액</dt>
            <dd data-testid="payment-total-amount">{{ formatKrw(paymentSession.amount) }}</dd>
          </div>
        </dl>
      </section>

      <section class="wm-payment-notice" aria-label="중복 결제 안내">
        <h2 class="wm-payment-notice__title">중복 결제에 주의해 주세요</h2>
        <p class="wm-payment-notice__desc">
          결과를 확인하는 동안 다시 결제하지 마세요. 화면을 닫아도 내 주문 내역에서 확인할 수
          있어요. 실제 출금·배송·정산은 진행되지 않는 테스트 결제예요.
        </p>
      </section>

      <p v-if="launchError" class="wm-payment-inline-error" role="alert" data-testid="launch-error">
        {{ launchError }}
      </p>

      <div class="wm-payment-links">
        <UiButton variant="text" tone="neutral" size="small" @click="goOrders">
          내 주문 내역
        </UiButton>
      </div>

      <UiStickyActionBar aria-label="테스트 결제 실행">
        <UiButton
          tone="action"
          variant="solid"
          size="large"
          full-width
          :loading="launching || interrupting"
          :loading-label="interrupting ? '결제 중단 결과 확인 중' : '결제창 여는 중'"
          :disabled="launching || interrupting || countdown.isExpired"
          data-testid="toss-pay-button"
          @click="handleLaunchTossPayment"
        >
          {{ formatKrw(paymentSession.amount) }} 테스트 카드 결제하기
        </UiButton>
      </UiStickyActionBar>
    </template>

    <!-- C01 · 결제 진행 (결과 확인 중) -->
    <template v-else-if="phase === 'checking' && order">
      <header class="wm-payment-head">
        <h1 class="wm-payment-head__title">
          {{ isCancelChecking ? '취소 결과를 확인하고 있어요' : '결제 결과를 확인하고 있어요' }}
        </h1>
        <p class="wm-payment-head__desc">확인이 끝나면 주문 내역에 반영돼요.</p>
      </header>

      <section
        class="wm-payment-card wm-payment-card--checking"
        aria-label="결제 확인 중 주문 정보"
        data-testid="payment-checking-card"
      >
        <div class="wm-payment-card__top">
          <UiBadge
            :label="isCancelChecking ? '취소 확인 중' : '결제 확인 중'"
            tone="info"
            variant="soft"
            size="small"
            dot
          />
          <span class="wm-payment-card__order-no">주문 {{ order.order_number }}</span>
        </div>
        <div class="wm-payment-card__product">
          <p class="wm-payment-card__name">{{ order.product_name }}</p>
          <p class="wm-payment-card__meta">
            수량 {{ order.quantity }}개 · {{ formatKrw(order.total_amount) }}
          </p>
        </div>
        <p v-if="nextCheckAfterSeconds" class="wm-payment-card__hint" data-testid="next-check-hint">
          약 {{ nextCheckAfterSeconds }}초 뒤 자동으로 다시 확인해요.
        </p>
      </section>

      <section class="wm-payment-notice" aria-label="중복 결제 방지 안내">
        <h2 class="wm-payment-notice__title">중복 결제에 주의해 주세요</h2>
        <p class="wm-payment-notice__desc">
          결과를 확인하는 동안 다시 결제하지 마세요. 화면을 닫아도 내 주문 내역에서 확인할 수
          있어요.
        </p>
      </section>

      <p
        v-if="recheckError"
        class="wm-payment-inline-error"
        role="alert"
        data-testid="recheck-error"
      >
        {{ recheckError }}
      </p>

      <div class="wm-payment-links">
        <UiButton variant="text" tone="neutral" size="small" @click="goOrders">
          내 주문 내역
        </UiButton>
      </div>

      <UiStickyActionBar aria-label="결제 상태 확인">
        <UiButton
          tone="action"
          variant="solid"
          size="large"
          full-width
          :loading="rechecking"
          loading-label="확인 중"
          :disabled="rechecking"
          data-testid="recheck-payment-button"
          @click="handleRecheckPaymentStatus"
        >
          결제 상태 확인
        </UiButton>
      </UiStickyActionBar>
    </template>

    <!-- C02 · 결제 중단·실패 -->
    <template v-else-if="phase === 'failed' && order">
      <header class="wm-payment-head">
        <h1 class="wm-payment-head__title">결제를 완료하지 못했어요</h1>
        <p class="wm-payment-head__desc" data-testid="payment-failure-subtitle">
          {{ failurePresentation.subtitle }}
        </p>
      </header>

      <section
        class="wm-payment-card"
        aria-label="미결제 주문 정보"
        data-testid="payment-failed-card"
      >
        <div class="wm-payment-card__top">
          <span class="wm-payment-card__order-no">주문 {{ order.order_number }}</span>
          <UiBadge
            :label="failurePresentation.badge"
            :tone="failurePresentation.badgeTone"
            variant="soft"
            size="small"
          />
        </div>
        <div class="wm-payment-card__product">
          <p class="wm-payment-card__name">{{ order.product_name }}</p>
          <p class="wm-payment-card__meta">
            수량 {{ order.quantity }}개 · {{ formatKrw(order.total_amount) }}
          </p>
        </div>
        <p class="wm-payment-card__confirm">{{ failurePresentation.confirmNote }}</p>
      </section>

      <section class="wm-payment-notice" aria-label="재구매 안내">
        <h2 class="wm-payment-notice__title">다시 구매할 수 있어요</h2>
        <p class="wm-payment-notice__desc">
          판매기간·재고·구매 한도를 다시 확인한 뒤 새로 주문할 수 있어요.
        </p>
      </section>

      <div class="wm-payment-links">
        <UiButton variant="text" tone="neutral" size="small" @click="goProductDetail">
          상품 상세 보기
        </UiButton>
        <UiButton variant="text" tone="neutral" size="small" @click="goOrders">
          내 주문 내역
        </UiButton>
      </div>

      <UiStickyActionBar aria-label="재구매 이동">
        <UiButton
          tone="brand"
          variant="solid"
          size="large"
          full-width
          data-testid="retry-purchase-button"
          @click="goProductDetail"
        >
          상품 상세로 돌아가기
        </UiButton>
      </UiStickyActionBar>
    </template>

    <!-- B06 · 결제 완료 (테스트 결제 승인 완료 또는 0원 주문 완료) -->
    <template v-else-if="phase === 'completed' && order">
      <header class="wm-payment-head">
        <UiBadge
          :label="isZeroAmountOrder ? '0원 주문 완료' : '결제 완료'"
          tone="positive"
          variant="soft"
          size="small"
        />
        <h1 class="wm-payment-head__title">
          {{ isZeroAmountOrder ? '0원 주문이 완료됐어요' : '주문이 완료됐어요' }}
        </h1>
        <p class="wm-payment-head__desc">
          {{
            isZeroAmountOrder
              ? '결제할 금액이 없어 테스트 카드 결제 없이 바로 완료됐어요.'
              : '테스트 결제가 정상적으로 승인됐습니다.'
          }}
        </p>
      </header>

      <section
        class="wm-payment-card"
        aria-label="완료된 주문 정보"
        data-testid="payment-completed-card"
      >
        <div class="wm-payment-card__top">
          <div class="wm-payment-card__meta-head">
            <span class="wm-payment-card__order-no">주문번호 {{ order.order_number }}</span>
            <span v-if="order.paid_at" class="wm-payment-card__date" data-testid="payment-paid-at">
              {{ formatOrderDateTime(order.paid_at) }}
            </span>
          </div>
          <UiBadge label="결제 완료" tone="positive" variant="soft" size="small" />
        </div>
        <div class="wm-payment-card__product-row">
          <img
            v-if="completedThumbnailUrl"
            :src="completedThumbnailUrl"
            :alt="order.product_name"
            class="wm-payment-card__thumb"
          />
          <div class="wm-payment-card__product">
            <p class="wm-payment-card__name">{{ order.product_name }}</p>
            <p class="wm-payment-card__meta">수량 {{ order.quantity }}개</p>
          </div>
        </div>
        <dl class="wm-payment-dl">
          <div class="wm-payment-dl__row">
            <dt>배송비</dt>
            <dd>{{ order.delivery_fee === 0 ? '무료' : formatKrw(order.delivery_fee) }}</dd>
          </div>
          <div class="wm-payment-dl__row">
            <dt>결제 수단</dt>
            <dd>{{ isZeroAmountOrder ? '무료 주문 (0원)' : '토스 테스트 카드' }}</dd>
          </div>
          <div class="wm-payment-dl__row wm-payment-dl__row--total">
            <dt>총 결제 금액</dt>
            <dd>{{ formatKrw(order.total_amount) }}</dd>
          </div>
        </dl>
      </section>

      <section
        v-if="order.address || order.dispatch_notice"
        class="wm-payment-card"
        aria-label="배송 정보"
        data-testid="payment-completed-delivery"
      >
        <h2 class="wm-payment-card__section-title">배송 정보</h2>
        <dl class="wm-payment-dl wm-payment-dl--flush">
          <div v-if="order.address" class="wm-payment-dl__row">
            <dt>받는 분</dt>
            <dd>{{ order.address.recipient_name }}</dd>
          </div>
          <div v-if="completedFullAddress" class="wm-payment-dl__row">
            <dt>주소</dt>
            <dd class="wm-payment-dl__value-right">{{ completedFullAddress }}</dd>
          </div>
          <div v-if="order.dispatch_notice" class="wm-payment-dl__row">
            <dt>출고 예정</dt>
            <dd class="wm-payment-dl__value-right">{{ order.dispatch_notice }}</dd>
          </div>
        </dl>
      </section>

      <div class="wm-payment-links">
        <UiButton
          variant="text"
          tone="neutral"
          size="small"
          data-testid="completed-orders-link"
          @click="goOrders"
        >
          내 주문 내역
        </UiButton>
        <UiButton
          variant="text"
          tone="neutral"
          size="small"
          data-testid="continue-shopping-link"
          @click="goTicketing"
        >
          쇼핑 계속하기
        </UiButton>
      </div>

      <UiStickyActionBar aria-label="주문 상세 이동">
        <UiButton
          tone="brand"
          variant="solid"
          size="large"
          full-width
          data-testid="view-order-detail-button"
          @click="goOrderDetail"
        >
          주문 상세 보기
        </UiButton>
      </UiStickyActionBar>
    </template>
  </div>
</template>

<style scoped>
.wm-payment {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
  padding-bottom: 96px;
}

.wm-payment-steps {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
}

.wm-payment-steps__item {
  padding: var(--wm-space-1) var(--wm-space-3);
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-soft);
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
}

.wm-payment-steps__item--active {
  background-color: var(--wm-color-brand-primary);
  color: var(--wm-color-brand-on-primary);
  font-weight: 700;
}

.wm-payment-head {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-2);
}

.wm-payment-head__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-payment-head__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-payment-card {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-payment-card--checking {
  border-color: var(--wm-color-info, #067dfd);
}

.wm-payment-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-payment-card__order-no {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  font-weight: 600;
}

.wm-payment-card__meta-head {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.wm-payment-card__date {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-muted);
}

.wm-payment-card__product-row {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-3);
}

.wm-payment-card__thumb {
  width: 64px;
  height: 64px;
  border-radius: var(--wm-radius-sm);
  object-fit: cover;
  flex-shrink: 0;
  background-color: var(--wm-color-soft);
}

.wm-payment-card__section-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-payment-card__product {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.wm-payment-card__name {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-payment-card__meta,
.wm-payment-card__hint,
.wm-payment-card__confirm {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-payment-card__confirm {
  padding-top: var(--wm-space-2);
  border-top: 1px solid var(--wm-color-line);
  color: var(--wm-color-ink);
}

.wm-payment-dl {
  margin: 0;
  padding-top: var(--wm-space-3);
  border-top: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-payment-dl--flush {
  padding-top: 0;
  border-top: none;
}

.wm-payment-dl__value-right {
  text-align: right;
  word-break: keep-all;
}

.wm-payment-dl__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-payment-dl__row dt {
  margin: 0;
  color: var(--wm-color-sub);
}

.wm-payment-dl__row dd {
  margin: 0;
  color: var(--wm-color-ink);
  font-weight: 600;
}

.wm-payment-dl__row--total {
  padding-top: var(--wm-space-2);
  border-top: 1px solid var(--wm-color-line);
}

.wm-payment-dl__row--total dt,
.wm-payment-dl__row--total dd {
  color: var(--wm-color-ink);
  font-size: var(--wm-text-body-size);
  font-weight: 700;
}

.wm-payment-notice {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-payment-notice__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-payment-notice__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-payment-alert {
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-payment-alert--error {
  border: 1px solid var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
}

.wm-payment-alert__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  font-weight: 700;
  color: var(--wm-color-error);
}

.wm-payment-alert__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-payment-inline-error {
  margin: 0;
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-sm);
  border: 1px solid var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
  color: var(--wm-color-error);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-payment-links {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--wm-space-4);
}
</style>
