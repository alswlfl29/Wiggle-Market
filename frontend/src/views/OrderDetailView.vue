<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiDialog, UiStateView, UiStickyActionBar } from '../components/ui';
import { useRevalidateOnReturn } from '../lib/pwa';
import { fetchOrderDetail, recheckOrderPaymentResult } from '../features/orders/api/orderApi';
import { patchCachedOrderSummary } from '../features/orders/state/orderListCache';
import type { OrderDetail } from '../features/orders/types';
import {
  formatKrw,
  formatOrderDateTime,
  getOperationOriginLabel,
  getOrderStatusPresentation,
  isOrderUnresolved,
  resolveOrderAllowedActions,
} from '../features/orders/utils/orderState';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();

const orderId = computed(() => String(route.params.orderId ?? ''));

const order = ref<OrderDetail | null>(null);
const serverTime = ref<string | null>(null);
const loading = ref(true);

type DetailErrorState = {
  state: 'forbidden' | 'error';
  kind: 'unauthorized' | 'forbidden' | 'not_found' | 'error';
  title: string;
  description: string;
  actionLabel: string;
  secondaryActionLabel?: string;
};

const errorState = ref<DetailErrorState | null>(null);

const rechecking = ref(false);
const recheckError = ref<string | null>(null);
const nextCheckAfterSeconds = ref<number | null>(null);
const cancelConfirmOpen = ref(false);

let detailAbort: AbortController | null = null;
let recheckAbort: AbortController | null = null;
let autoRecheckTimer: number | null = null;

const presentation = computed(() =>
  order.value ? getOrderStatusPresentation(order.value, serverTime.value) : null,
);

const allowedActions = computed(() =>
  order.value ? resolveOrderAllowedActions(order.value, serverTime.value) : null,
);

const snapshotName = computed(
  () => order.value?.product_snapshot?.name || order.value?.product_name || '',
);

const snapshotThumbUrl = computed(
  () => order.value?.product_snapshot?.gallery?.[0]?.content_url ?? null,
);

const snapshotBrandModel = computed(() => {
  const snapshot = order.value?.product_snapshot;
  if (!snapshot) {
    return '';
  }
  return [snapshot.brand, snapshot.model_name].filter(Boolean).join(' · ');
});

const snapshotNoticeFields = computed(() => order.value?.product_snapshot?.notice_fields ?? []);

const snapshotSeller = computed(() => order.value?.product_snapshot?.seller ?? null);

const productSubtotal = computed(() =>
  order.value ? order.value.unit_price * order.value.quantity : 0,
);

const latestOperationText = computed(() => {
  const op = order.value?.latest_operation;
  if (!op) {
    return null;
  }
  const kindLabel = op.kind === 'APPROVE' ? '결제 승인' : '전체 취소';
  const statusMap = {
    PENDING: '요청 중',
    UNKNOWN: '결과 확인 중',
    SUCCEEDED: '완료',
    FAILED: '실패',
  } as const;
  return `${kindLabel} · ${statusMap[op.status]} (${getOperationOriginLabel(op.origin)})`;
});

function clearAutoRecheckTimer() {
  if (autoRecheckTimer !== null && typeof window !== 'undefined') {
    window.clearTimeout(autoRecheckTimer);
    autoRecheckTimer = null;
  }
}

function classifyDetailError(error: unknown): DetailErrorState {
  if (isApiError(error)) {
    if (error.status === 401 || error.code === 'UNAUTHORIZED') {
      return {
        state: 'forbidden',
        kind: 'unauthorized',
        title: '로그인이 필요해요',
        description: '본인 주문 상세는 일반 회원으로 로그인한 뒤 확인할 수 있어요.',
        actionLabel: '로그인하러 가기',
        secondaryActionLabel: '홈으로 이동',
      };
    }
    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        state: 'forbidden',
        kind: 'forbidden',
        title: '이 주문을 볼 수 없어요',
        description: '본인이 주문한 내역만 조회할 수 있어요.',
        actionLabel: '내 주문 목록으로',
        secondaryActionLabel: '홈으로 이동',
      };
    }
    if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
      return {
        state: 'forbidden',
        kind: 'not_found',
        title: '이 주문을 볼 수 없어요',
        description: '주문이 존재하지 않거나 다른 회원의 주문이에요.',
        actionLabel: '내 주문 목록으로',
        secondaryActionLabel: '홈으로 이동',
      };
    }
    return {
      state: 'error',
      kind: 'error',
      title: '주문 상세를 불러오지 못했어요',
      description: error.message || '잠시 후 다시 시도해 주세요.',
      actionLabel: '다시 시도',
      secondaryActionLabel: '내 주문 목록으로',
    };
  }

  return {
    state: 'error',
    kind: 'error',
    title: '주문 상세를 불러오지 못했어요',
    description: '연결 상태를 확인한 뒤 다시 시도해 주세요.',
    actionLabel: '다시 시도',
    secondaryActionLabel: '내 주문 목록으로',
  };
}

async function handleRecheckResult() {
  const id = orderId.value;
  if (!id || rechecking.value) {
    return;
  }

  clearAutoRecheckTimer();
  if (recheckAbort) {
    recheckAbort.abort();
  }
  const controller = new AbortController();
  recheckAbort = controller;

  rechecking.value = true;
  recheckError.value = null;

  try {
    const response = await recheckOrderPaymentResult(id, controller.signal);
    if (controller.signal.aborted) {
      return;
    }

    order.value = response.data.order;
    serverTime.value = response.serverTime;
    patchCachedOrderSummary(response.data.order);

    const stillUnresolved =
      response.httpStatus === 202 ||
      response.data.result === 'CHECK_REQUIRED' ||
      isOrderUnresolved(response.data.order);

    if (stillUnresolved) {
      const seconds = response.data.next_check_after_seconds;
      nextCheckAfterSeconds.value =
        typeof seconds === 'number' && seconds > 0 ? Math.min(60, Math.max(1, seconds)) : null;

      if (nextCheckAfterSeconds.value !== null && typeof window !== 'undefined') {
        autoRecheckTimer = window.setTimeout(() => {
          void handleRecheckResult();
        }, nextCheckAfterSeconds.value * 1000);
      }
    } else {
      nextCheckAfterSeconds.value = null;
    }
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    if (
      isApiError(error) &&
      (error.status === 401 ||
        error.status === 403 ||
        error.status === 404 ||
        error.code === 'UNAUTHORIZED' ||
        error.code === 'FORBIDDEN' ||
        error.code === 'RESOURCE_NOT_FOUND')
    ) {
      order.value = null;
      errorState.value = classifyDetailError(error);
      return;
    }
    recheckError.value =
      '결과 확인이 잠시 지연되고 있어요. 주문이 실패 처리된 것은 아니니 잠시 후 다시 확인해 주세요.';
  } finally {
    if (recheckAbort === controller) {
      recheckAbort = null;
    }
    rechecking.value = false;
  }
}

async function loadOrderDetail() {
  const id = orderId.value;
  if (!id) {
    errorState.value = {
      state: 'forbidden',
      kind: 'not_found',
      title: '이 주문을 볼 수 없어요',
      description: '올바른 주문 번호인지 확인해 주세요.',
      actionLabel: '내 주문 목록으로',
    };
    loading.value = false;
    return;
  }

  clearAutoRecheckTimer();
  if (detailAbort) {
    detailAbort.abort();
  }
  if (recheckAbort) {
    recheckAbort.abort();
  }

  const controller = new AbortController();
  detailAbort = controller;

  loading.value = true;
  errorState.value = null;
  recheckError.value = null;
  nextCheckAfterSeconds.value = null;

  try {
    const response = await fetchOrderDetail(id, controller.signal);
    if (controller.signal.aborted) {
      return;
    }

    order.value = response.order;
    serverTime.value = response.serverTime;
    patchCachedOrderSummary(response.order);
    loading.value = false;

    if (isOrderUnresolved(response.order)) {
      void handleRecheckResult();
    }
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    order.value = null;
    errorState.value = classifyDetailError(error);
    loading.value = false;
  } finally {
    if (detailAbort === controller) {
      detailAbort = null;
    }
  }
}

function handleErrorPrimaryAction() {
  if (!errorState.value) {
    return;
  }
  if (errorState.value.kind === 'unauthorized') {
    void router.push({
      path: '/login',
      query: { redirect: route.fullPath },
    });
    return;
  }
  if (errorState.value.kind === 'error') {
    void loadOrderDetail();
    return;
  }
  void router.push('/orders');
}

function handleErrorSecondaryAction() {
  if (!errorState.value) {
    return;
  }
  if (errorState.value.kind === 'error') {
    void router.push('/orders');
    return;
  }
  void router.push('/');
}

function handleOpenCancelConfirm() {
  if (!allowedActions.value?.canCancel) {
    return;
  }
  cancelConfirmOpen.value = true;
}

function handleConfirmCancel() {
  if (!order.value) {
    return;
  }
  cancelConfirmOpen.value = false;
  void router.push(`/orders/${encodeURIComponent(order.value.id)}/cancel`);
}

function handleProceedPayment() {
  if (!order.value || !allowedActions.value?.canPay) {
    return;
  }
  void router.push(`/orders/${encodeURIComponent(order.value.id)}/payment`);
}

function handleViewProduct() {
  if (!order.value) {
    return;
  }
  void router.push(`/ticketing/${encodeURIComponent(order.value.sale_id)}`);
}

watch(
  orderId,
  () => {
    void loadOrderDetail();
  },
  { immediate: true },
);

useRevalidateOnReturn(() => {
  if (!loading.value && !rechecking.value) {
    void loadOrderDetail();
  }
});

onBeforeUnmount(() => {
  clearAutoRecheckTimer();
  if (detailAbort) {
    detailAbort.abort();
    detailAbort = null;
  }
  if (recheckAbort) {
    recheckAbort.abort();
    recheckAbort = null;
  }
});
</script>

<template>
  <div class="wm-order-detail" data-testid="order-detail-page">
    <UiStateView
      v-if="loading"
      state="loading"
      title="주문 상세를 불러오는 중"
      description="주문 당시 스냅샷과 최신 결제·취소 상태를 확인하고 있어요."
      :skeleton-count="3"
      compact
      data-testid="order-detail-loading"
    />

    <UiStateView
      v-else-if="errorState"
      :state="errorState.state"
      :title="errorState.title"
      :description="errorState.description"
      :action-label="errorState.actionLabel"
      :secondary-action-label="errorState.secondaryActionLabel"
      compact
      :data-testid="
        errorState.state === 'forbidden' ? 'order-detail-forbidden' : 'order-detail-error'
      "
      @action="handleErrorPrimaryAction"
      @secondary-action="handleErrorSecondaryAction"
    />

    <template v-else-if="order && presentation && allowedActions">
      <section class="wm-order-section wm-order-status" data-testid="order-status-section">
        <div class="wm-order-status__head">
          <h1 class="wm-order-status__title" data-testid="order-status-title">
            {{ presentation.label }}
          </h1>
          <UiBadge
            :label="presentation.processLabel"
            :tone="presentation.processTone"
            variant="soft"
            size="medium"
            data-testid="order-process-badge"
          />
        </div>

        <p class="wm-order-status__meta">주문번호 {{ order.order_number }}</p>
        <p class="wm-order-status__meta">주문 일시 {{ formatOrderDateTime(order.created_at) }}</p>
        <p v-if="order.paid_at" class="wm-order-status__meta">
          결제 완료 {{ formatOrderDateTime(order.paid_at) }}
        </p>
        <p v-if="order.cancelled_at" class="wm-order-status__meta">
          취소 완료 {{ formatOrderDateTime(order.cancelled_at) }}
        </p>
        <p
          v-if="order.status === 'PAYMENT_PENDING' && !presentation.isUnresolved"
          class="wm-order-status__meta"
        >
          결제 기한 {{ formatOrderDateTime(order.expires_at) }}
        </p>

        <div
          v-if="presentation.isUnresolved"
          class="wm-order-banner wm-order-banner--warning"
          role="status"
          aria-live="polite"
          data-testid="order-unresolved-banner"
        >
          <p class="wm-order-banner__title">
            {{
              presentation.unresolvedKind === 'CANCEL'
                ? '취소 결과를 확인하고 있어요'
                : '결제 결과를 확인하고 있어요'
            }}
          </p>
          <p class="wm-order-banner__text">{{ presentation.notice }}</p>
          <p
            v-if="nextCheckAfterSeconds !== null"
            class="wm-order-banner__sub"
            data-testid="order-next-check-hint"
          >
            약 {{ nextCheckAfterSeconds }}초 후 자동으로 다시 확인해요.
          </p>
          <p
            v-if="recheckError"
            class="wm-order-banner__error"
            role="alert"
            data-testid="order-recheck-error"
          >
            {{ recheckError }}
          </p>
        </div>

        <div
          v-else-if="presentation.notice"
          class="wm-order-banner"
          :class="`wm-order-banner--${presentation.noticeVariant}`"
          role="status"
        >
          <p class="wm-order-banner__text">{{ presentation.notice }}</p>
        </div>
      </section>

      <section class="wm-order-section" data-testid="order-snapshot-section">
        <div class="wm-order-product">
          <div class="wm-order-product__thumb" aria-hidden="true">
            <img
              v-if="snapshotThumbUrl"
              :src="snapshotThumbUrl"
              :alt="snapshotName"
              class="wm-order-product__img"
            />
            <span v-else class="wm-order-product__placeholder">상품</span>
          </div>
          <div class="wm-order-product__info">
            <p class="wm-order-product__name" data-testid="order-snapshot-name">
              {{ snapshotName }}
            </p>
            <p v-if="snapshotBrandModel" class="wm-order-product__sub">
              {{ snapshotBrandModel }}
            </p>
            <p class="wm-order-product__sub">수량 {{ order.quantity }}개</p>
            <p class="wm-order-product__price">{{ formatKrw(productSubtotal) }}</p>
          </div>
        </div>

        <p class="wm-order-snapshot-caption">주문 당시 저장된 상품 스냅샷 정보예요.</p>

        <dl
          v-if="snapshotSeller || snapshotNoticeFields.length > 0"
          class="wm-order-dl wm-order-dl--snapshot"
          data-testid="order-snapshot-details"
        >
          <div v-if="snapshotSeller" class="wm-order-dl__row">
            <dt class="wm-order-dl__dt">판매업체</dt>
            <dd class="wm-order-dl__dd">
              {{ snapshotSeller.display_name }}
              <span v-if="snapshotSeller.customer_phone" class="wm-order-dl__sub">
                ({{ snapshotSeller.customer_phone }})
              </span>
            </dd>
          </div>
          <div
            v-for="field in snapshotNoticeFields"
            :key="field.field_key"
            class="wm-order-dl__row"
          >
            <dt class="wm-order-dl__dt">{{ field.label }}</dt>
            <dd class="wm-order-dl__dd">{{ field.value }}</dd>
          </div>
        </dl>
      </section>

      <section class="wm-order-section" data-testid="order-payment-section">
        <h2 class="wm-order-section__title">결제 정보</h2>
        <dl class="wm-order-dl">
          <div class="wm-order-dl__row">
            <dt class="wm-order-dl__dt">상품 금액</dt>
            <dd class="wm-order-dl__dd">{{ formatKrw(productSubtotal) }}</dd>
          </div>
          <div class="wm-order-dl__row">
            <dt class="wm-order-dl__dt">배송비</dt>
            <dd class="wm-order-dl__dd">
              {{ order.delivery_fee === 0 ? '무료' : formatKrw(order.delivery_fee) }}
            </dd>
          </div>
          <div class="wm-order-dl__row wm-order-dl__row--total">
            <dt class="wm-order-dl__dt">총 결제 금액</dt>
            <dd class="wm-order-dl__dd" data-testid="order-total-amount">
              {{ formatKrw(order.total_amount) }}
            </dd>
          </div>
          <div v-if="latestOperationText" class="wm-order-dl__row">
            <dt class="wm-order-dl__dt">최근 처리</dt>
            <dd class="wm-order-dl__dd" data-testid="order-latest-operation">
              {{ latestOperationText }}
            </dd>
          </div>
        </dl>
      </section>

      <section
        v-if="order.address || order.dispatch_notice"
        class="wm-order-section"
        data-testid="order-address-section"
      >
        <h2 class="wm-order-section__title">배송지</h2>
        <dl class="wm-order-dl">
          <template v-if="order.address">
            <div class="wm-order-dl__row">
              <dt class="wm-order-dl__dt">받는 분</dt>
              <dd class="wm-order-dl__dd" data-testid="order-address-recipient">
                {{ order.address.recipient_name }}
              </dd>
            </div>
            <div class="wm-order-dl__row">
              <dt class="wm-order-dl__dt">연락처</dt>
              <dd class="wm-order-dl__dd" data-testid="order-address-phone">
                {{ order.address.phone }}
              </dd>
            </div>
            <div class="wm-order-dl__row">
              <dt class="wm-order-dl__dt">주소</dt>
              <dd class="wm-order-dl__dd" data-testid="order-address-full">
                <span>[{{ order.address.postal_code }}] {{ order.address.road_address }}</span>
                <span v-if="order.address.detail_address" class="wm-order-dl__line">
                  {{ order.address.detail_address }}
                </span>
              </dd>
            </div>
            <div v-if="order.address.delivery_request" class="wm-order-dl__row">
              <dt class="wm-order-dl__dt">요청사항</dt>
              <dd class="wm-order-dl__dd">{{ order.address.delivery_request }}</dd>
            </div>
          </template>
          <div v-if="order.dispatch_notice" class="wm-order-dl__row">
            <dt class="wm-order-dl__dt">출고 안내</dt>
            <dd class="wm-order-dl__dd">{{ order.dispatch_notice }}</dd>
          </div>
        </dl>
      </section>

      <section v-if="allowedActions.canCancel" class="wm-order-section wm-order-cancel-guide">
        <h2 class="wm-order-section__title">전체 취소 안내</h2>
        <p class="wm-order-cancel-guide__text">
          이 주문의 상품 전체를 취소해요.<br />부분 취소는 제공하지 않아요.
        </p>
      </section>

      <UiStickyActionBar data-testid="order-detail-action-bar">
        <UiButton
          v-if="allowedActions.canRecheck"
          variant="solid"
          tone="action"
          full-width
          :loading="rechecking"
          loading-label="결과 확인 중"
          data-testid="order-recheck-button"
          @click="handleRecheckResult"
        >
          결과 다시 확인
        </UiButton>
        <UiButton
          v-else-if="allowedActions.canCancel"
          variant="solid"
          tone="brand"
          full-width
          data-testid="order-cancel-button"
          @click="handleOpenCancelConfirm"
        >
          전체 취소 요청
        </UiButton>
        <UiButton
          v-else-if="allowedActions.canPay"
          variant="solid"
          tone="action"
          full-width
          data-testid="order-pay-button"
          @click="handleProceedPayment"
        >
          결제 진행하기
        </UiButton>
        <UiButton
          v-else
          variant="outlined"
          tone="neutral"
          full-width
          data-testid="order-view-product-button"
          @click="handleViewProduct"
        >
          상품 다시 보기
        </UiButton>
      </UiStickyActionBar>

      <UiDialog
        v-model:open="cancelConfirmOpen"
        title="전체 취소"
        confirm-label="전체 취소"
        cancel-label="돌아가기"
        @confirm="handleConfirmCancel"
      >
        <div class="wm-cancel-dialog">
          <p class="wm-cancel-dialog__headline">이 주문을 취소할까요?</p>
          <p class="wm-cancel-dialog__item">{{ snapshotName }} · 수량 {{ order.quantity }}개</p>
          <p class="wm-cancel-dialog__amount">
            테스트 취소 금액 {{ formatKrw(order.total_amount) }}
          </p>
          <p class="wm-cancel-dialog__notice">
            주문의 모든 상품이 취소됩니다.<br />부분 취소는 제공하지 않아요.
          </p>
        </div>
      </UiDialog>
    </template>
  </div>
</template>

<style scoped>
.wm-order-detail {
  display: flex;
  flex-direction: column;
}

.wm-order-section {
  padding: var(--wm-space-5) 0;
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-order-section:first-child {
  padding-top: var(--wm-space-2);
}

.wm-order-section:last-of-type {
  border-bottom: none;
}

.wm-order-section__title {
  margin: 0 0 var(--wm-space-3);
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-status__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  margin-bottom: var(--wm-space-2);
}

.wm-order-status__title {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-status__meta {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-order-banner {
  margin-top: var(--wm-space-4);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-order-banner--warning {
  background-color: var(--wm-color-brand-surface);
  border-color: var(--wm-color-brand-primary);
}

.wm-order-banner--error {
  background-color: var(--wm-color-error-surface);
  border-color: var(--wm-color-error);
}

.wm-order-banner--info {
  background-color: var(--wm-color-action-surface);
  border-color: var(--wm-color-info);
}

.wm-order-banner__title {
  margin: 0 0 var(--wm-space-1);
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-banner__text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-order-banner__sub {
  margin: var(--wm-space-2) 0 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-order-banner__error {
  margin: var(--wm-space-2) 0 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-error);
  word-break: keep-all;
}

.wm-order-product {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-4);
}

.wm-order-product__thumb {
  width: 84px;
  height: 84px;
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-gray);
  overflow: hidden;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
}

.wm-order-product__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.wm-order-product__placeholder {
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-muted);
}

.wm-order-product__info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-order-product__name {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-order-product__sub {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-order-product__price {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-snapshot-caption {
  margin: var(--wm-space-3) 0 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-muted);
}

.wm-order-dl {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-order-dl--snapshot {
  margin-top: var(--wm-space-4);
  padding-top: var(--wm-space-3);
  border-top: 1px dashed var(--wm-color-line);
}

.wm-order-dl__row {
  display: grid;
  grid-template-columns: 92px 1fr;
  gap: var(--wm-space-3);
  align-items: start;
}

.wm-order-dl__row--total .wm-order-dl__dt,
.wm-order-dl__row--total .wm-order-dl__dd {
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-dl__dt {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-order-dl__dd {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-order-dl__sub {
  color: var(--wm-color-sub);
}

.wm-order-dl__line {
  display: block;
  margin-top: 2px;
}

.wm-order-cancel-guide__text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-cancel-dialog {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cancel-dialog__headline {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cancel-dialog__item {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-cancel-dialog__amount {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cancel-dialog__notice {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}
</style>
