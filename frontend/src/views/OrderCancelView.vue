<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiDialog, UiStateView, UiStickyActionBar } from '../components/ui';
import { cancelOrder, fetchOrderDetail } from '../features/orders/api/orderApi';
import { useOrderResultPolling } from '../features/orders/composables/useOrderResultPolling';
import { consumeCancelConfirmedFromDetail } from '../features/orders/state/cancelFlowStore';
import { patchCachedOrderSummary } from '../features/orders/state/orderListCache';
import type { OrderDetail, OrderResult } from '../features/orders/types';
import {
  formatKrw,
  formatOrderDateTime,
  getOrderStatusPresentation,
  isCancelRejected,
  isCancelUnresolved,
  isOrderUnresolved,
  isSystemLateApprovalCancel,
  isZeroAmountOrder,
  resolveOrderAllowedActions,
} from '../features/orders/utils/orderState';
import { markOrderCancelCompleted } from '../lib/navigation';
import { isApiError } from '../types/apiError';

type CancelViewPhase =
  | 'loading'
  | 'confirm'
  | 'submitting'
  | 'completed'
  | 'checking'
  | 'rejected'
  | 'not_cancellable'
  | 'error';

interface CancelErrorState {
  state: 'forbidden' | 'error';
  kind: 'unauthorized' | 'forbidden' | 'not_found' | 'error';
  title: string;
  description: string;
  actionLabel: string;
  secondaryActionLabel?: string;
}

const route = useRoute();
const router = useRouter();

const orderId = computed(() => String(route.params.orderId ?? ''));

const phase = ref<CancelViewPhase>('loading');
const order = ref<OrderDetail | null>(null);
const serverTime = ref<string | null>(null);
const errorState = ref<CancelErrorState | null>(null);
const retryConfirmOpen = ref(false);
const uncertainResponseNotice = ref<string | null>(null);
const rejectedErrorCode = ref<string | null>(null);
const submittingCancel = ref(false);

// 단조 상태 보호: 이미 CANCELLED로 확정된 주문을 과거 승인 응답(PAID 등)으로 되돌리지 않는다.
const terminalCancelled = ref(false);

let activeAbort: AbortController | null = null;
let cancelInFlight = false;
let requestSeq = 0;

const polling = useOrderResultPolling({
  onResult(response) {
    return applyOrderResult(response.data, response.serverTime, {
      httpStatus: response.httpStatus,
      source: 'recheck',
      scheduleOnUnresolved: false,
    });
  },
  onFatalError(error) {
    activeAbort?.abort();
    errorState.value = classifyError(error);
    phase.value = 'error';
  },
  onLogout() {
    activeAbort?.abort();
    errorState.value = {
      state: 'forbidden',
      kind: 'unauthorized',
      title: '로그인이 필요해요',
      description: '로그아웃되어 취소 결과 자동 확인을 중단했어요. 다시 로그인한 뒤 확인해 주세요.',
      actionLabel: '로그인하러 가기',
      secondaryActionLabel: '내 주문 내역',
    };
    phase.value = 'error';
  },
});

const rechecking = polling.checking;
const recheckError = polling.errorMessage;
const nextCheckAfterSeconds = polling.nextCheckAfterSeconds;

const presentation = computed(() =>
  order.value ? getOrderStatusPresentation(order.value, serverTime.value) : null,
);

const allowedActions = computed(() =>
  order.value ? resolveOrderAllowedActions(order.value, serverTime.value) : null,
);

const snapshotName = computed(
  () => order.value?.product_snapshot?.name || order.value?.product_name || '',
);

const productSubtotal = computed(() =>
  order.value ? order.value.unit_price * order.value.quantity : 0,
);

const isZeroOrder = computed(() => (order.value ? isZeroAmountOrder(order.value) : false));

const isLateApprovalCancel = computed(() =>
  order.value ? isSystemLateApprovalCancel(order.value) : false,
);

const completedSubtitle = computed(() => {
  if (isLateApprovalCancel.value) {
    return '결제 기한 이후 승인이 확인되어 시스템이 자동으로 전액 취소했어요.';
  }
  if (isZeroOrder.value) {
    return '결제 금액이 없는 0원 주문이 내부 처리로 정상 취소됐습니다.';
  }
  return '테스트 결제가 정상적으로 취소됐습니다.';
});

const completedRestoreDescription = computed(() => {
  if (isLateApprovalCancel.value) {
    return '할당된 수량과 회원별 한도가 서버 상태에 맞게 정리됐어요.';
  }
  return '구매 수량과 회원별 한도가 복원됐어요.';
});

const cancelledTimestamp = computed(() =>
  formatOrderDateTime(order.value?.cancelled_at ?? order.value?.updated_at ?? null),
);

function shouldIgnoreStaleResponse(nextOrder: OrderDetail): boolean {
  return terminalCancelled.value && nextOrder.status !== 'CANCELLED';
}

function classifyError(error: unknown): CancelErrorState {
  if (isApiError(error)) {
    if (error.status === 401 || error.code === 'UNAUTHENTICATED' || error.code === 'UNAUTHORIZED') {
      return {
        state: 'forbidden',
        kind: 'unauthorized',
        title: '로그인이 필요해요',
        description: '본인 주문의 전체 취소는 일반 회원으로 로그인한 뒤 이용할 수 있어요.',
        actionLabel: '로그인하러 가기',
        secondaryActionLabel: '내 주문 내역',
      };
    }
    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        state: 'forbidden',
        kind: 'forbidden',
        title: '이 주문을 취소할 수 없어요',
        description: '본인이 주문한 내역만 취소하거나 상태를 확인할 수 있어요.',
        actionLabel: '내 주문 내역',
        secondaryActionLabel: '홈으로 이동',
      };
    }
    if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
      return {
        state: 'forbidden',
        kind: 'not_found',
        title: '주문을 찾지 못했어요',
        description: '주문이 존재하지 않거나 접근할 수 없는 주문이에요.',
        actionLabel: '내 주문 내역',
        secondaryActionLabel: '홈으로 이동',
      };
    }
    return {
      state: 'error',
      kind: 'error',
      title: '주문 정보를 불러오지 못했어요',
      description: error.message || '잠시 후 다시 시도해 주세요.',
      actionLabel: '다시 시도',
      secondaryActionLabel: '내 주문 내역',
    };
  }

  return {
    state: 'error',
    kind: 'error',
    title: '주문 정보를 불러오지 못했어요',
    description: '연결 상태를 확인한 뒤 다시 시도해 주세요.',
    actionLabel: '다시 시도',
    secondaryActionLabel: '내 주문 내역',
  };
}

function applyOrderResult(
  result: OrderResult,
  nextServerTime: string | null | undefined,
  options: {
    httpStatus?: number;
    source: 'cancel' | 'recheck';
    scheduleOnUnresolved?: boolean;
  },
): boolean {
  const nextOrder = result.order;
  if (shouldIgnoreStaleResponse(nextOrder)) {
    polling.stop();
    return false;
  }

  order.value = nextOrder;
  if (nextServerTime) {
    serverTime.value = nextServerTime;
  }
  patchCachedOrderSummary(nextOrder);

  const unresolved =
    options.httpStatus === 202 ||
    result.result === 'CHECK_REQUIRED' ||
    Boolean(nextOrder.requires_result_check) ||
    isOrderUnresolved(nextOrder);

  if (unresolved) {
    phase.value = 'checking';
    if (options.scheduleOnUnresolved !== false) {
      polling.scheduleNext(nextOrder.id, result.next_check_after_seconds);
    }
    return true;
  }

  polling.stop();
  uncertainResponseNotice.value = null;

  if (result.result === 'CANCELLED' || nextOrder.status === 'CANCELLED') {
    terminalCancelled.value = true;
    markOrderCancelCompleted(nextOrder.id);
    rejectedErrorCode.value = null;
    phase.value = 'completed';
    return false;
  }

  if (
    result.result === 'CONFIRMED' ||
    (nextOrder.status === 'PAID' && nextOrder.payment_status === 'SUCCEEDED')
  ) {
    rejectedErrorCode.value =
      nextOrder.latest_operation?.kind === 'CANCEL' &&
      nextOrder.latest_operation.status === 'FAILED'
        ? (nextOrder.latest_operation.error_code ?? null)
        : null;
    phase.value = 'rejected';
    return false;
  }

  phase.value = 'not_cancellable';
  return false;
}

function applyLoadedDetail(detail: OrderDetail, autoSubmit: boolean) {
  if (shouldIgnoreStaleResponse(detail)) {
    polling.stop();
    return;
  }

  order.value = detail;
  patchCachedOrderSummary(detail);

  if (detail.status === 'CANCELLED') {
    polling.stop();
    terminalCancelled.value = true;
    markOrderCancelCompleted(detail.id);
    rejectedErrorCode.value = null;
    uncertainResponseNotice.value = null;
    phase.value = 'completed';
    return;
  }

  const unresolved = Boolean(detail.requires_result_check) || isOrderUnresolved(detail);
  if (unresolved) {
    phase.value = 'checking';
    void polling.recheckNow(detail.id);
    return;
  }

  const actions = resolveOrderAllowedActions(detail, serverTime.value);
  if (actions.canCancel) {
    if (autoSubmit) {
      void submitCancellation();
      return;
    }
    if (isCancelRejected(detail)) {
      rejectedErrorCode.value = detail.latest_operation?.error_code ?? null;
      phase.value = 'rejected';
      return;
    }
    phase.value = 'confirm';
    return;
  }

  phase.value = 'not_cancellable';
}

async function loadOrderState() {
  const id = orderId.value;
  const seq = ++requestSeq;

  polling.stop();
  activeAbort?.abort();
  cancelInFlight = false;
  submittingCancel.value = false;
  retryConfirmOpen.value = false;
  errorState.value = null;
  uncertainResponseNotice.value = null;

  const autoSubmitFromDetail = consumeCancelConfirmedFromDetail(id);

  if (!id) {
    errorState.value = {
      state: 'forbidden',
      kind: 'not_found',
      title: '주문을 찾지 못했어요',
      description: '올바른 주문 번호인지 확인해 주세요.',
      actionLabel: '내 주문 내역',
    };
    phase.value = 'error';
    return;
  }

  const controller = new AbortController();
  activeAbort = controller;
  phase.value = 'loading';

  try {
    const response = await fetchOrderDetail(id, controller.signal);
    if (controller.signal.aborted || seq !== requestSeq) {
      return;
    }
    serverTime.value = response.serverTime;
    applyLoadedDetail(response.order, autoSubmitFromDetail);
  } catch (error) {
    if (
      controller.signal.aborted ||
      seq !== requestSeq ||
      (isApiError(error) && error.isCanceled)
    ) {
      return;
    }
    order.value = null;
    errorState.value = classifyError(error);
    phase.value = 'error';
  } finally {
    if (activeAbort === controller) {
      activeAbort = null;
    }
  }
}

async function submitCancellation() {
  const id = orderId.value;
  if (!id || cancelInFlight || submittingCancel.value) {
    return;
  }
  if (terminalCancelled.value || phase.value === 'checking' || phase.value === 'completed') {
    return;
  }
  if (
    order.value &&
    (Boolean(order.value.requires_result_check) || isOrderUnresolved(order.value))
  ) {
    phase.value = 'checking';
    void polling.recheckNow(id);
    return;
  }

  cancelInFlight = true;
  submittingCancel.value = true;
  retryConfirmOpen.value = false;
  uncertainResponseNotice.value = null;
  polling.stop();
  activeAbort?.abort();

  const seq = ++requestSeq;
  const controller = new AbortController();
  activeAbort = controller;
  phase.value = 'submitting';

  try {
    const response = await cancelOrder(id, controller.signal);
    if (controller.signal.aborted || seq !== requestSeq) {
      return;
    }
    applyOrderResult(response.data, response.serverTime, {
      httpStatus: response.httpStatus,
      source: 'cancel',
      scheduleOnUnresolved: true,
    });
  } catch (error) {
    if (
      controller.signal.aborted ||
      seq !== requestSeq ||
      (isApiError(error) && error.isCanceled)
    ) {
      return;
    }

    if (isApiError(error)) {
      if (
        error.status === 401 ||
        error.status === 403 ||
        error.status === 404 ||
        error.code === 'UNAUTHENTICATED' ||
        error.code === 'UNAUTHORIZED' ||
        error.code === 'FORBIDDEN' ||
        error.code === 'RESOURCE_NOT_FOUND'
      ) {
        errorState.value = classifyError(error);
        phase.value = 'error';
        return;
      }

      if (
        error.status === 409 ||
        error.code === 'ORDER_NOT_CANCELLABLE' ||
        error.code === 'STATE_CONFLICT'
      ) {
        // 상태 충돌 시 최신 서버 상태를 재조회해 실제 상태를 안내한다.
        await refreshAfterConflict(id, seq);
        return;
      }
    }

    // 네트워크 오류·5xx 등 응답 불명 시 성공으로 표시하지 않고,
    // 중복 취소 요청을 막은 채 ORDER-08로 최신 상태를 먼저 확인한다.
    uncertainResponseNotice.value =
      '취소 요청 응답을 받지 못했어요. 중복 취소를 막기 위해 최신 주문 상태를 먼저 확인하고 있어요.';
    phase.value = 'checking';
    void polling.recheckNow(id);
  } finally {
    cancelInFlight = false;
    submittingCancel.value = false;
    if (activeAbort === controller) {
      activeAbort = null;
    }
  }
}

async function refreshAfterConflict(id: string, seq: number) {
  const controller = new AbortController();
  activeAbort = controller;
  try {
    const response = await fetchOrderDetail(id, controller.signal);
    if (controller.signal.aborted || seq !== requestSeq) {
      return;
    }
    serverTime.value = response.serverTime;
    applyLoadedDetail(response.order, false);
  } catch (error) {
    if (
      controller.signal.aborted ||
      seq !== requestSeq ||
      (isApiError(error) && error.isCanceled)
    ) {
      return;
    }
    uncertainResponseNotice.value =
      '주문 상태가 변경되어 최신 결과를 확인하고 있어요. 완료될 때까지 다시 요청하지 마세요.';
    phase.value = 'checking';
    void polling.recheckNow(id);
  } finally {
    if (activeAbort === controller) {
      activeAbort = null;
    }
  }
}

async function handleManualRecheck() {
  const id = orderId.value;
  if (!id || rechecking.value) {
    return;
  }
  await polling.recheckNow(id);
}

function handleOpenRetryConfirm() {
  if (!allowedActions.value?.canCancel || submittingCancel.value || cancelInFlight) {
    return;
  }
  retryConfirmOpen.value = true;
}

function handleConfirmRetryCancel() {
  retryConfirmOpen.value = false;
  void submitCancellation();
}

function handleErrorPrimaryAction() {
  if (!errorState.value) {
    return;
  }
  if (errorState.value.kind === 'unauthorized') {
    void router.push({ path: '/login', query: { redirect: route.fullPath } });
    return;
  }
  if (errorState.value.kind === 'error') {
    void loadOrderState();
    return;
  }
  void router.push('/orders');
}

function handleErrorSecondaryAction() {
  if (errorState.value?.kind === 'forbidden' || errorState.value?.kind === 'not_found') {
    void router.push('/');
    return;
  }
  void router.push('/orders');
}

function goOrderDetail() {
  if (!orderId.value) {
    void router.replace('/orders');
    return;
  }
  void router.replace(`/orders/${encodeURIComponent(orderId.value)}`);
}

function goOrders() {
  void router.replace('/orders');
}

watch(
  orderId,
  () => {
    terminalCancelled.value = false;
    rejectedErrorCode.value = null;
    void loadOrderState();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  polling.stop();
  activeAbort?.abort();
  activeAbort = null;
  cancelInFlight = false;
});
</script>

<template>
  <div class="wm-order-cancel" data-testid="order-cancel-page">
    <UiStateView
      v-if="phase === 'loading'"
      state="loading"
      title="주문 상태를 확인하고 있어요"
      description="전체 취소 가능 여부와 최신 결제·취소 상태를 불러오는 중이에요."
      :skeleton-count="3"
      compact
      data-testid="order-cancel-loading"
    />

    <UiStateView
      v-else-if="phase === 'submitting'"
      state="loading"
      title="전체 취소를 요청하고 있어요"
      description="서버에서 전체 취소 결과를 확인하는 중이에요. 완료될 때까지 다시 누르지 마세요."
      :skeleton-count="2"
      compact
      data-testid="order-cancel-submitting"
    />

    <UiStateView
      v-else-if="phase === 'error' && errorState"
      :state="errorState.state"
      :title="errorState.title"
      :description="errorState.description"
      :action-label="errorState.actionLabel"
      :secondary-action-label="errorState.secondaryActionLabel"
      compact
      :data-testid="
        errorState.state === 'forbidden' ? 'order-cancel-forbidden' : 'order-cancel-error'
      "
      @action="handleErrorPrimaryAction"
      @secondary-action="handleErrorSecondaryAction"
    />

    <!-- C04CONFIRM: 직접 진입/복귀 시 전체 취소 확인 화면 -->
    <template v-else-if="phase === 'confirm' && order">
      <header class="wm-cancel-head" data-testid="order-cancel-confirm">
        <UiBadge label="전체 취소 확인" tone="warning" variant="soft" size="small" />
        <h1 class="wm-cancel-head__title">이 주문을 취소할까요?</h1>
        <p class="wm-cancel-head__desc">
          주문의 모든 상품과 당시 배송비가 전액 취소됩니다. 부분 취소는 제공하지 않아요.
        </p>
      </header>

      <section class="wm-cancel-card" aria-label="취소 대상 주문 요약">
        <p class="wm-cancel-card__order-no">주문 {{ order.order_number }}</p>
        <p class="wm-cancel-card__name">{{ snapshotName }}</p>
        <p class="wm-cancel-card__meta">수량 {{ order.quantity }}개</p>
        <dl class="wm-cancel-dl">
          <div class="wm-cancel-dl__row">
            <dt>상품 금액</dt>
            <dd>{{ formatKrw(productSubtotal) }}</dd>
          </div>
          <div class="wm-cancel-dl__row">
            <dt>당시 배송비</dt>
            <dd>{{ order.delivery_fee === 0 ? '무료' : formatKrw(order.delivery_fee) }}</dd>
          </div>
          <div class="wm-cancel-dl__row wm-cancel-dl__row--total">
            <dt>{{ isZeroOrder ? '취소 금액' : '테스트 취소 금액' }}</dt>
            <dd data-testid="cancel-confirm-total-amount">
              {{ isZeroOrder ? '0원 (결제 금액 없음)' : formatKrw(order.total_amount) }}
            </dd>
          </div>
        </dl>
      </section>

      <UiStickyActionBar aria-label="전체 취소 확인 작업">
        <div class="wm-cancel-sticky-pair">
          <UiButton
            variant="outlined"
            tone="neutral"
            full-width
            :disabled="submittingCancel"
            data-testid="cancel-confirm-back-button"
            @click="goOrderDetail"
          >
            돌아가기
          </UiButton>
          <UiButton
            variant="solid"
            tone="brand"
            full-width
            :loading="submittingCancel"
            loading-label="취소 요청 중"
            data-testid="cancel-confirm-submit-button"
            @click="submitCancellation"
          >
            전체 취소
          </UiButton>
        </div>
      </UiStickyActionBar>
    </template>

    <!-- C05: 전체 취소 성공 (정상 / 0원 / 시스템 지연승인 취소) -->
    <template v-else-if="phase === 'completed' && order">
      <header class="wm-cancel-head" data-testid="order-cancel-completed">
        <UiBadge
          :label="isLateApprovalCancel ? '지연 승인 자동 취소' : '취소 완료'"
          tone="neutral"
          variant="soft"
          size="small"
          data-testid="cancel-completed-badge"
        />
        <h1 class="wm-cancel-head__title">주문 전체가 취소됐어요</h1>
        <p class="wm-cancel-head__desc" data-testid="cancel-completed-subtitle">
          {{ completedSubtitle }}
        </p>
      </header>

      <section class="wm-cancel-card" aria-label="전체 취소 결과 요약">
        <p class="wm-cancel-card__order-no">주문 {{ order.order_number }}</p>
        <p class="wm-cancel-card__name">{{ snapshotName }}</p>
        <p class="wm-cancel-card__meta">수량 {{ order.quantity }}개</p>
        <dl class="wm-cancel-dl">
          <div class="wm-cancel-dl__row">
            <dt>상품 금액</dt>
            <dd>{{ formatKrw(productSubtotal) }}</dd>
          </div>
          <div class="wm-cancel-dl__row">
            <dt>당시 배송비</dt>
            <dd>{{ order.delivery_fee === 0 ? '무료' : formatKrw(order.delivery_fee) }}</dd>
          </div>
          <div class="wm-cancel-dl__row wm-cancel-dl__row--total">
            <dt>취소 금액</dt>
            <dd data-testid="cancel-completed-amount">
              {{ isZeroOrder ? '0원 (결제 없음)' : formatKrw(order.total_amount) }}
            </dd>
          </div>
          <div class="wm-cancel-dl__row">
            <dt>취소 일시</dt>
            <dd>{{ cancelledTimestamp }}</dd>
          </div>
        </dl>
      </section>

      <section class="wm-cancel-restore" aria-label="수량 및 한도 복원 안내">
        <h2 class="wm-cancel-restore__title">취소가 반영됐어요</h2>
        <p class="wm-cancel-restore__desc" data-testid="cancel-completed-restore">
          {{ completedRestoreDescription }}
        </p>
      </section>

      <div class="wm-cancel-links">
        <UiButton
          variant="text"
          tone="neutral"
          size="small"
          data-testid="cancel-completed-detail-link"
          @click="goOrderDetail"
        >
          주문 상세 보기
        </UiButton>
      </div>

      <UiStickyActionBar aria-label="내 주문 내역 이동">
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="cancel-go-orders-button"
          @click="goOrders"
        >
          내 주문 내역
        </UiButton>
      </UiStickyActionBar>
    </template>

    <!-- C06: 취소 상태 확인 — 진행 중 / 결과 불명 -->
    <template v-else-if="phase === 'checking'">
      <header class="wm-cancel-head" data-testid="order-cancel-checking">
        <UiBadge label="취소 확인 중" tone="warning" variant="soft" size="small" />
        <h1 class="wm-cancel-head__title">취소 결과를 확인해 주세요</h1>
        <p class="wm-cancel-head__desc">
          서버에서 전체 취소 반영 여부를 확인하고 있어요. 확인될 때까지 다시 취소하지 마세요.
        </p>
      </header>

      <section
        class="wm-cancel-status-box wm-cancel-status-box--info"
        role="status"
        aria-live="polite"
        data-testid="cancel-checking-box"
      >
        <template v-if="order">
          <p class="wm-cancel-status-box__order-no">주문 {{ order.order_number }}</p>
          <p class="wm-cancel-status-box__name">{{ snapshotName }}</p>
          <p class="wm-cancel-status-box__meta">
            취소 요청 금액 {{ formatKrw(order.total_amount) }} (상품
            {{ formatKrw(productSubtotal) }} + 배송비
            {{ order.delivery_fee === 0 ? '무료' : formatKrw(order.delivery_fee) }})
          </p>
        </template>
        <p class="wm-cancel-status-box__message">
          {{
            uncertainResponseNotice ||
            (order && isCancelUnresolved(order.payment_status, order.latest_operation)
              ? '취소 결과를 확인하고 있어요. 완료될 때까지 다시 요청하지 마세요.'
              : '최신 주문 상태를 확인하고 있어요. 중복 취소를 막기 위해 잠시만 기다려 주세요.')
          }}
        </p>
        <p
          v-if="nextCheckAfterSeconds !== null"
          class="wm-cancel-status-box__hint"
          data-testid="cancel-next-check-hint"
        >
          약 {{ nextCheckAfterSeconds }}초 후 자동으로 다시 확인해요.
        </p>
        <p
          v-if="recheckError"
          class="wm-cancel-status-box__error"
          role="alert"
          data-testid="cancel-recheck-error"
        >
          {{ recheckError }}
        </p>
      </section>

      <section class="wm-cancel-delay" aria-label="최신 상태 재확인">
        <h2 class="wm-cancel-delay__title">결과 확인이 지연되고 있나요?</h2>
        <p class="wm-cancel-delay__desc">중복 요청을 피하려면 최신 상태를 먼저 확인해 주세요.</p>
        <UiButton
          variant="outlined"
          tone="action"
          full-width
          :loading="rechecking"
          loading-label="상태 확인 중"
          data-testid="cancel-recheck-button"
          @click="handleManualRecheck"
        >
          최신 주문 상태 확인
        </UiButton>
      </section>

      <UiStickyActionBar aria-label="내 주문 내역 이동">
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="cancel-go-orders-button"
          @click="goOrders"
        >
          내 주문 내역
        </UiButton>
      </UiStickyActionBar>
    </template>

    <!-- C06: 취소 상태 확인 — 거절 · 기존 결제 상태 유지 -->
    <template v-else-if="phase === 'rejected' && order">
      <header class="wm-cancel-head" data-testid="order-cancel-rejected">
        <UiBadge label="기존 결제 유지" tone="info" variant="soft" size="small" />
        <h1 class="wm-cancel-head__title">취소 결과를 확인해 주세요</h1>
        <p class="wm-cancel-head__desc">확인된 주문 상태를 안내해 드려요.</p>
      </header>

      <section
        class="wm-cancel-status-box wm-cancel-status-box--info"
        role="status"
        aria-live="polite"
        data-testid="cancel-rejected-box"
      >
        <p class="wm-cancel-status-box__order-no">주문 {{ order.order_number }}</p>
        <p class="wm-cancel-status-box__name">{{ snapshotName }}</p>
        <p class="wm-cancel-status-box__message" data-testid="cancel-rejected-message">
          취소되지 않았어요. 기존 결제 상태가 유지됩니다.
        </p>
        <p v-if="rejectedErrorCode" class="wm-cancel-status-box__hint">
          참고 코드: {{ rejectedErrorCode }}
        </p>
        <p
          v-if="recheckError"
          class="wm-cancel-status-box__error"
          role="alert"
          data-testid="cancel-recheck-error"
        >
          {{ recheckError }}
        </p>
      </section>

      <section class="wm-cancel-delay" aria-label="상태 재확인 및 재요청">
        <h2 class="wm-cancel-delay__title">결과 확인이 지연되고 있나요?</h2>
        <p class="wm-cancel-delay__desc">중복 요청을 피하려면 최신 상태를 먼저 확인해 주세요.</p>
        <div class="wm-cancel-delay__actions">
          <UiButton
            variant="outlined"
            tone="action"
            full-width
            :loading="rechecking"
            loading-label="상태 확인 중"
            data-testid="cancel-recheck-button"
            @click="handleManualRecheck"
          >
            최신 주문 상태 확인
          </UiButton>
          <UiButton
            v-if="allowedActions?.canCancel"
            variant="outlined"
            tone="neutral"
            full-width
            :disabled="submittingCancel"
            data-testid="cancel-retry-button"
            @click="handleOpenRetryConfirm"
          >
            전체 취소 다시 요청
          </UiButton>
        </div>
      </section>

      <div class="wm-cancel-links">
        <UiButton variant="text" tone="neutral" size="small" @click="goOrderDetail">
          주문 상세 보기
        </UiButton>
      </div>

      <UiStickyActionBar aria-label="내 주문 내역 이동">
        <UiButton
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="cancel-go-orders-button"
          @click="goOrders"
        >
          내 주문 내역
        </UiButton>
      </UiStickyActionBar>

      <UiDialog
        v-model:open="retryConfirmOpen"
        title="전체 취소"
        confirm-label="전체 취소"
        cancel-label="돌아가기"
        @confirm="handleConfirmRetryCancel"
      >
        <div class="wm-cancel-dialog">
          <p class="wm-cancel-dialog__headline">이 주문을 다시 취소할까요?</p>
          <p class="wm-cancel-dialog__item">{{ snapshotName }} · 수량 {{ order.quantity }}개</p>
          <p class="wm-cancel-dialog__breakdown">
            상품 {{ formatKrw(productSubtotal) }} + 배송비
            {{ order.delivery_fee === 0 ? '무료' : formatKrw(order.delivery_fee) }}
          </p>
          <p class="wm-cancel-dialog__amount">
            {{
              isZeroOrder
                ? '취소 금액 0원 (결제 금액 없음)'
                : `테스트 취소 금액 ${formatKrw(order.total_amount)}`
            }}
          </p>
          <p class="wm-cancel-dialog__notice">
            주문의 모든 상품과 당시 배송비가 전액 취소됩니다.<br />부분 취소는 제공하지 않아요.
          </p>
        </div>
      </UiDialog>
    </template>

    <!-- 취소 불가 상태 -->
    <template v-else-if="phase === 'not_cancellable' && order && presentation">
      <header class="wm-cancel-head" data-testid="order-cancel-not-cancellable">
        <UiBadge
          :label="presentation.label"
          :tone="presentation.tone"
          variant="soft"
          size="small"
        />
        <h1 class="wm-cancel-head__title">전체 취소를 진행할 수 없어요</h1>
        <p class="wm-cancel-head__desc">
          현재 주문 상태에서는 전체 취소를 요청할 수 없어요. 주문 상세에서 최신 상태를 확인해
          주세요.
        </p>
      </header>

      <section class="wm-cancel-card" aria-label="현재 주문 정보">
        <p class="wm-cancel-card__order-no">주문 {{ order.order_number }}</p>
        <p class="wm-cancel-card__name">{{ snapshotName }}</p>
        <p class="wm-cancel-card__meta">현재 상태 · {{ presentation.processLabel }}</p>
      </section>

      <UiStickyActionBar aria-label="주문 이동">
        <div class="wm-cancel-sticky-pair">
          <UiButton variant="outlined" tone="neutral" full-width @click="goOrders">
            내 주문 내역
          </UiButton>
          <UiButton variant="solid" tone="brand" full-width @click="goOrderDetail">
            주문 상세 보기
          </UiButton>
        </div>
      </UiStickyActionBar>
    </template>
  </div>
</template>

<style scoped>
.wm-order-cancel {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
  padding-bottom: 96px;
}

.wm-cancel-head {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-2);
}

.wm-cancel-head__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-cancel-head__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cancel-card {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cancel-card__order-no {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
  color: var(--wm-color-sub);
}

.wm-cancel-card__name {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-cancel-card__meta {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-cancel-dl {
  margin: var(--wm-space-2) 0 0;
  padding-top: var(--wm-space-3);
  border-top: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cancel-dl__row {
  display: flex;
  justify-content: space-between;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-cancel-dl__row dt {
  margin: 0;
  color: var(--wm-color-sub);
  flex-shrink: 0;
}

.wm-cancel-dl__row dd {
  margin: 0;
  color: var(--wm-color-ink);
  font-weight: 600;
  text-align: right;
  word-break: keep-all;
}

.wm-cancel-dl__row--total {
  padding-top: var(--wm-space-2);
  border-top: 1px dashed var(--wm-color-line);
}

.wm-cancel-dl__row--total dt,
.wm-cancel-dl__row--total dd {
  font-size: var(--wm-text-body-size);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cancel-restore {
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cancel-restore__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cancel-restore__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cancel-status-box {
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1.5px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cancel-status-box--info {
  border-color: var(--wm-color-info);
  background-color: var(--wm-color-action-surface);
}

.wm-cancel-status-box__order-no {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  font-weight: 600;
  color: var(--wm-color-sub);
}

.wm-cancel-status-box__name {
  margin: 0;
  font-size: var(--wm-text-body-size);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-cancel-status-box__meta {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cancel-status-box__message {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-cancel-status-box__hint {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-cancel-status-box__error {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-error);
  word-break: keep-all;
}

.wm-cancel-delay {
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-cancel-delay__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cancel-delay__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cancel-delay__actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cancel-links {
  display: flex;
  justify-content: center;
}

.wm-cancel-sticky-pair {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--wm-space-2);
  width: 100%;
}

.wm-cancel-dialog {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cancel-dialog__headline {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cancel-dialog__item,
.wm-cancel-dialog__breakdown {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-cancel-dialog__amount {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cancel-dialog__notice {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}
</style>
