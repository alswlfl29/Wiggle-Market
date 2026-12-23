<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router';
import {
  UiBadge,
  UiButton,
  UiDialog,
  UiStateView,
  UiTextField,
  UiTextArea,
  UiCheckbox,
} from '../components/ui';
import {
  releaseOrderReservation,
  releaseOrderReservationKeepalive,
} from '../features/ticketing/api/orderReservationApi';
import {
  clearActiveOrderReservation,
  getActiveOrderReservationForSale,
  getServerNowMs,
} from '../features/ticketing/store/orderReservationStore';
import type { ActiveOrderReservationSession } from '../features/ticketing/types';
import {
  formatDateTimeShort,
  formatDeliveryFee,
  formatKrw,
} from '../features/ticketing/utils/formatters';
import {
  calculateOrderTotal,
  formatRemainingCountdown,
} from '../features/ticketing/utils/reservationPolicy';

import { loadKakaoPostcodeScript } from '../features/auth/utils/addressSearch';
import ShippingAddressSearch from '../features/orders/components/ShippingAddressSearch.vue';
import {
  useOrderCheckout,
  clearCheckoutDraft,
} from '../features/orders/composables/useOrderCheckout';
import { saveLastOrderRequestId } from '../features/orders/state/paymentSessionStore';
import type { OrderResult } from '../features/orders/types';
import { markSaleOrderConsumed } from '../lib/navigation';

const route = useRoute();
const router = useRouter();

const saleId = computed(() => String(route.params.id ?? ''));

const session = ref<ActiveOrderReservationSession | null>(null);
const nowMs = ref<number>(Date.now());
const leaveDialogOpen = ref(false);
const pendingLeaveTarget = ref<string | null>(null);
const releasing = ref(false);
const allowLeaveWithoutPrompt = ref(false);

const confirming = computed(() => route.name === 'ticketing-order-confirm');
const addressSearchOpen = ref(false);
syncSession();
const checkout = ref(useOrderCheckout(session.value?.reservation.id ?? 'missing', finishOrder));

async function finishOrder(result: OrderResult) {
  const order = result?.order;
  if (
    !order ||
    !/^[1-9][0-9]*$/.test(order.id) ||
    !Number.isSafeInteger(order.total_amount) ||
    order.total_amount < 0 ||
    !Number.isFinite(Date.parse(order.expires_at)) ||
    order.quantity !== session.value?.reservation.quantity ||
    order.sale_id !== saleId.value
  )
    throw new Error('Invalid order result');
  const paymentReady =
    result.result === 'READY' &&
    order.status === 'PAYMENT_PENDING' &&
    order.payment_status === 'READY' &&
    order.total_amount > 0;
  allowLeaveWithoutPrompt.value = true;
  if (checkout.value.state.requestId) {
    saveLastOrderRequestId(checkout.value.state.requestId);
  }
  const reservationId = session.value?.reservation.id;
  if (reservationId) {
    clearActiveOrderReservation(reservationId);
    clearCheckoutDraft(reservationId);
  }
  markSaleOrderConsumed(saleId.value);
  await router.replace(`/orders/${encodeURIComponent(order.id)}${paymentReady ? '/payment' : ''}`);
}
function continueToConfirmation() {
  if (!checkout.value.validate() || !hasActiveHeldReservation.value) return;
  void router.replace(`/ticketing/${encodeURIComponent(saleId.value)}/order/confirm`);
}
let timerId: number | null = null;

function syncSession() {
  session.value = saleId.value ? getActiveOrderReservationForSale(saleId.value) : null;
  nowMs.value = session.value ? getServerNowMs(session.value) : Date.now();
}

const countdown = computed(() => {
  if (!session.value) {
    return { remainingMs: 0, isExpired: true, formatted: '00:00' };
  }
  return formatRemainingCountdown(session.value.reservation.expires_at, nowMs.value);
});

const hasActiveHeldReservation = computed(
  () =>
    Boolean(session.value) &&
    session.value?.reservation.state === 'HELD' &&
    !countdown.value.isExpired,
);

const priceSummary = computed(() => {
  if (!session.value) {
    return null;
  }
  return calculateOrderTotal(
    session.value.sale.unit_price,
    session.value.reservation.quantity,
    session.value.sale.delivery_fee,
  );
});

const expiresAtFormatted = computed(() =>
  session.value ? formatDateTimeShort(session.value.reservation.expires_at) : '-',
);

function startTimer() {
  stopTimer();
  if (typeof window === 'undefined') {
    return;
  }
  timerId = window.setInterval(() => {
    if (!session.value) {
      return;
    }
    nowMs.value = getServerNowMs(session.value);
  }, 1000);
}

function stopTimer() {
  if (timerId !== null && typeof window !== 'undefined') {
    window.clearInterval(timerId);
    timerId = null;
  }
}

function handlePageHide() {
  if (
    !hasActiveHeldReservation.value ||
    !session.value ||
    allowLeaveWithoutPrompt.value ||
    checkout.value.busy ||
    checkout.value.state.uncertain
  ) {
    return;
  }
  const reservationId = session.value.reservation.id;
  releaseOrderReservationKeepalive(reservationId);
  clearActiveOrderReservation(reservationId);
}

function requestChangeQuantity() {
  void router.push(`/ticketing/${encodeURIComponent(saleId.value)}?openQuantity=1`);
}

function goBackToDetail() {
  if (session.value && countdown.value.isExpired) {
    clearCheckoutDraft(session.value.reservation.id);
    clearActiveOrderReservation(session.value.reservation.id);
    session.value = null;
  }
  markSaleOrderConsumed(saleId.value);
  allowLeaveWithoutPrompt.value = true;
  void router.replace(`/ticketing/${encodeURIComponent(saleId.value)}`);
}

function cancelLeave() {
  if (releasing.value) {
    return;
  }
  leaveDialogOpen.value = false;
  pendingLeaveTarget.value = null;
}

async function confirmLeaveAndRelease() {
  if (releasing.value) {
    return;
  }

  const target = pendingLeaveTarget.value ?? `/ticketing/${encodeURIComponent(saleId.value)}`;
  const reservationId = session.value?.reservation.id ?? null;

  releasing.value = true;
  try {
    if (reservationId) {
      await releaseOrderReservation(reservationId);
    }
  } catch {
    // 해제 응답이 실패하거나 이미 해제/만료된 경우에도 로컬 확보를 비우고 이탈한다.
    // 미해제 건은 서버 30분 만료 워커가 회수한다.
  } finally {
    if (reservationId) {
      clearActiveOrderReservation(reservationId);
      clearCheckoutDraft(reservationId);
    }
    markSaleOrderConsumed(saleId.value);
    session.value = null;
    releasing.value = false;
    leaveDialogOpen.value = false;
    pendingLeaveTarget.value = null;
    allowLeaveWithoutPrompt.value = true;
  }

  await router.replace(target);
}

function guardActiveReservationNavigation(to: { name?: unknown; fullPath: string }): boolean {
  if (allowLeaveWithoutPrompt.value) {
    return true;
  }

  if (checkout.value.busy) return false;
  if (addressSearchOpen.value) {
    addressSearchOpen.value = false;
    return false;
  }
  // B04 ↔ B05 주문 작성 흐름 내 이동은 이탈로 간주하지 않고 기존 HELD 확보를 유지한다.
  if (
    (to.name === 'ticketing-order-confirm' || to.name === 'ticketing-order') &&
    to.fullPath.split('/')[2] === encodeURIComponent(saleId.value)
  ) {
    return true;
  }

  if (!hasActiveHeldReservation.value) {
    if (session.value) {
      clearActiveOrderReservation(session.value.reservation.id);
      session.value = null;
    }
    return true;
  }

  pendingLeaveTarget.value = to.fullPath;
  leaveDialogOpen.value = true;
  return false;
}

onBeforeRouteLeave((to) => guardActiveReservationNavigation(to));

onBeforeRouteUpdate((to) => guardActiveReservationNavigation(to));

watch(
  saleId,
  () => {
    allowLeaveWithoutPrompt.value = false;
    leaveDialogOpen.value = false;
    pendingLeaveTarget.value = null;
    syncSession();
    if (session.value) checkout.value = useOrderCheckout(session.value.reservation.id, finishOrder);
  },
  { immediate: true },
);

onMounted(() => {
  void loadKakaoPostcodeScript().catch(() => {});
  startTimer();
  if (checkout.value.state.uncertain) void checkout.value.recover();
  if (typeof window !== 'undefined') {
    window.addEventListener('pagehide', handlePageHide);
  }
});

onBeforeUnmount(() => {
  stopTimer();
  if (typeof window !== 'undefined') {
    window.removeEventListener('pagehide', handlePageHide);
  }
});
</script>

<template>
  <div class="wm-order-entry" data-testid="ticketing-order-entry-view">
    <UiStateView
      v-if="!session"
      state="empty"
      title="확보된 재고가 없어요"
      description="상품 상세에서 수량을 선택한 뒤 구매하기를 눌러 재고를 확보해 주세요."
      action-label="상품 상세로 이동"
      data-testid="order-entry-missing"
      @action="goBackToDetail"
    />

    <template v-else>
      <!-- 단계 표시 (B04: 1 배송지 / 2 주문 확인 / 3 결제) -->
      <ol class="wm-order-steps" aria-label="주문 진행 단계">
        <li
          class="wm-order-steps__item"
          :class="{ 'wm-order-steps__item--active': !confirming }"
          :aria-current="!confirming ? 'step' : undefined"
        >
          1 배송지
        </li>
        <li
          class="wm-order-steps__item"
          :class="{ 'wm-order-steps__item--active': confirming }"
          :aria-current="confirming ? 'step' : undefined"
        >
          2 주문 확인
        </li>
        <li class="wm-order-steps__item">3 결제</li>
      </ol>

      <!-- 만료 안내 (기한 연장 금지) -->
      <section
        v-if="countdown.isExpired"
        class="wm-order-expired"
        role="alert"
        data-testid="reservation-expired-banner"
      >
        <h1 class="wm-order-expired__title">재고 확보 기한이 만료됐어요</h1>
        <p class="wm-order-expired__desc">
          최초 확보 기한({{ expiresAtFormatted }})이 지나 확보가 종료됐어요. 확보 기한은 연장되지
          않으며 상품 상세에서 다시 재고를 확보해야 해요.
        </p>
        <UiButton
          tone="brand"
          variant="solid"
          size="large"
          full-width
          data-testid="expired-back-to-detail"
          @click="goBackToDetail"
        >
          상품 상세로 돌아가기
        </UiButton>
      </section>

      <!-- 만료 뒤에도 입력과 UUID 복구 경로를 보존한다. -->
      <div class="wm-order-content">
        <section class="wm-order-card" aria-labelledby="reservation-summary-heading">
          <div class="wm-order-card__head">
            <h1 id="reservation-summary-heading" class="wm-order-card__title">재고가 확보됐어요</h1>
            <UiBadge
              :label="`남은 시간 ${countdown.formatted}`"
              tone="brand"
              variant="solid"
              size="small"
              data-testid="reservation-countdown"
            />
          </div>

          <dl class="wm-order-dl">
            <div class="wm-order-dl__row">
              <dt class="wm-order-dl__term">확보 번호</dt>
              <dd class="wm-order-dl__value" data-testid="reservation-id">
                {{ session.reservation.id }}
              </dd>
            </div>
            <div class="wm-order-dl__row">
              <dt class="wm-order-dl__term">확보 기한</dt>
              <dd class="wm-order-dl__value" data-testid="reservation-expires-at">
                {{ expiresAtFormatted }} (최초 30분 고정 · 연장 불가)
              </dd>
            </div>
            <div class="wm-order-dl__row">
              <dt class="wm-order-dl__term">상품</dt>
              <dd class="wm-order-dl__value" data-testid="reservation-sale-title">
                {{ session.sale.title }} · {{ session.reservation.quantity }}개
              </dd>
            </div>
            <div v-if="priceSummary" class="wm-order-dl__row">
              <dt class="wm-order-dl__term">결제 예정</dt>
              <dd
                class="wm-order-dl__value wm-order-dl__value--strong"
                data-testid="reservation-total"
              >
                {{ formatKrw(priceSummary.totalAmount) }}
                <span class="wm-order-dl__sub">
                  상품가 {{ formatKrw(priceSummary.itemTotal) }} + 배송비
                  {{ formatDeliveryFee(priceSummary.deliveryFee) }}
                </span>
              </dd>
            </div>
          </dl>

          <div class="wm-order-card__actions">
            <UiButton
              tone="neutral"
              variant="outlined"
              size="small"
              data-testid="change-quantity-btn"
              @click="requestChangeQuantity"
            >
              수량 변경하기
            </UiButton>
          </div>
        </section>

        <!-- 이탈 시 즉시 해제 정책 안내 -->
        <section
          class="wm-order-policy"
          aria-label="재고 확보 이탈 안내"
          data-testid="leave-policy-notice"
        >
          <p class="wm-order-policy__title">화면 이탈 시 확보된 재고가 즉시 해제돼요</p>
          <p class="wm-order-policy__desc">
            뒤로 가기나 다른 화면으로 이동하면 확보가 해제되어 재고 보장이 풀리며, 다시 들어올 때
            품절·판매 종료로 재확보에 실패할 수 있어요.
          </p>
        </section>

        <section
          v-if="!confirming"
          class="wm-order-shipping"
          aria-labelledby="shipping-entry-heading"
        >
          <h2 id="shipping-entry-heading" class="wm-order-shipping__title">어디로 보내드릴까요?</h2>
          <p class="wm-order-shipping__desc">상품을 받을 분의 정보를 입력해 주세요.</p>
          <fieldset
            :disabled="checkout.busy || checkout.state.uncertain || !!checkout.state.pending"
            class="wm-order-form"
          >
            <UiTextField
              v-model="checkout.state.address.recipient_name"
              label="받는 분"
              autocomplete="shipping name"
              required
              :maxlength="100"
              :error="checkout.fields.recipient_name"
            />
            <UiTextField
              v-model="checkout.state.address.phone"
              label="휴대전화"
              type="tel"
              autocomplete="shipping tel"
              required
              :error="checkout.fields.phone"
            />
            <UiButton variant="outlined" @click="addressSearchOpen = true"
              >도로명 주소 검색</UiButton
            >
            <UiTextField
              v-model="checkout.state.address.postal_code"
              label="우편번호"
              readonly
              required
              :error="checkout.fields.postal_code"
            />
            <UiTextField
              v-model="checkout.state.address.road_address"
              label="기본 주소"
              readonly
              required
              :error="checkout.fields.road_address"
            />
            <UiTextField
              v-model="checkout.state.address.detail_address"
              label="상세 주소 (선택)"
              :maxlength="200"
              :error="checkout.fields.detail_address"
            />
            <UiTextArea
              v-model="checkout.state.address.delivery_request"
              label="배송 요청사항 (선택)"
              :maxlength="500"
              :rows="2"
              :error="checkout.fields.delivery_request"
            />
          </fieldset>
          <UiButton
            :disabled="!hasActiveHeldReservation || checkout.busy || checkout.state.uncertain"
            data-testid="shipping-next"
            @click="continueToConfirmation"
            >주문 확인하기</UiButton
          >
        </section>
        <section v-else class="wm-order-card" aria-label="주문 확인">
          <h2 class="wm-order-card__title">주문 내용을 확인해 주세요</h2>
          <p>{{ checkout.state.address.recipient_name }} · {{ checkout.state.address.phone }}</p>
          <p>
            {{ checkout.state.address.postal_code }} {{ checkout.state.address.road_address }}
            {{ checkout.state.address.detail_address }}
          </p>
          <p v-if="checkout.state.address.delivery_request">
            {{ checkout.state.address.delivery_request }}
          </p>
          <p v-if="session.sale.dispatch_notice">{{ session.sale.dispatch_notice }}</p>
          <UiButton
            variant="outlined"
            :disabled="checkout.busy || checkout.state.uncertain || !!checkout.state.pending"
            @click="router.replace(`/ticketing/${encodeURIComponent(saleId)}/order`)"
            >배송지 수정</UiButton
          >
          <p class="wm-order-policy__desc">
            테스트 결제 안내: 실제 출금·배송·정산은 진행되지 않아요.
          </p>
          <UiCheckbox
            v-model="checkout.state.agreed"
            label="주문 내용 확인 및 필수 동의"
            required
            :disabled="checkout.busy || checkout.state.uncertain || !!checkout.state.pending"
            :error="checkout.fields.order_agreed"
          />
          <UiButton
            tone="action"
            size="large"
            full-width
            data-testid="order-submit"
            :loading="checkout.busy"
            :disabled="
              !hasActiveHeldReservation ||
              !checkout.valid ||
              !checkout.state.agreed ||
              checkout.blocked ||
              checkout.state.uncertain
            "
            @click="checkout.submit(saleId, session.reservation.quantity, hasActiveHeldReservation)"
          >
            {{
              priceSummary?.totalAmount === 0
                ? '0원 주문 완료하기'
                : `${formatKrw(priceSummary?.totalAmount ?? 0)} 결제하기`
            }}
          </UiButton>
        </section>
        <p v-if="checkout.error" role="alert" data-testid="checkout-error">{{ checkout.error }}</p>
        <UiButton
          v-if="checkout.state.uncertain"
          :loading="checkout.busy"
          data-testid="recover-order"
          @click="checkout.recover"
          >기존 주문 확인</UiButton
        >
        <ShippingAddressSearch
          v-model:open="addressSearchOpen"
          @select="Object.assign(checkout.state.address, $event)"
        />
      </div>

      <!-- 이탈 확인 다이얼로그 -->
      <UiDialog
        v-model:open="leaveDialogOpen"
        title="배송지 입력을 나가시겠어요?"
        description="지금 나가면 확보된 재고가 즉시 해제되어 보장이 풀려요. 다시 들어오면 품절되거나 판매가 종료되어 재확보하지 못할 수 있어요."
        confirm-label="나가고 재고 해제"
        cancel-label="계속 진행하기"
        confirm-tone="danger"
        :loading="releasing"
        loading-label="재고 해제 중"
        @confirm="confirmLeaveAndRelease"
        @cancel="cancelLeave"
        @close="cancelLeave"
      />
    </template>
  </div>
</template>

<style scoped>
.wm-order-form {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
  border: 0;
  padding: 0;
  margin: 0;
  min-width: 0;
}
.wm-order-entry,
.wm-order-content {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-order-steps {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
}

.wm-order-steps__item {
  padding: var(--wm-space-1) var(--wm-space-3);
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-soft);
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
}

.wm-order-steps__item--active {
  background-color: var(--wm-color-brand-primary);
  color: var(--wm-color-brand-on-primary);
  font-weight: 700;
}

.wm-order-card {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-order-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-order-card__title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-dl {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-order-dl__row {
  display: grid;
  grid-template-columns: 76px minmax(0, 1fr);
  gap: var(--wm-space-3);
  align-items: start;
}

.wm-order-dl__term {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-order-dl__value {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-order-dl__value--strong {
  font-weight: 700;
}

.wm-order-dl__sub {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 400;
  color: var(--wm-color-sub);
}

.wm-order-card__actions {
  display: flex;
  justify-content: flex-end;
}

.wm-order-policy {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-brand-primary);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-brand-surface);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-order-policy__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-policy__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-order-shipping {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-order-shipping__title {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-shipping__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-order-expired {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-error);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-error-surface);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-order-expired__title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-error);
}

.wm-order-expired__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}
</style>
