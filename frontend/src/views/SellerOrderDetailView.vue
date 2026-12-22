<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiStateView } from '../components/ui';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import { getOrderStatusPresentation } from '../features/orders/utils/orderState';
import { fetchSellerOrderDetail } from '../features/seller/api/sellerOrderApi';
import type { SellerOrderDetail } from '../features/seller/types';
import { sellerListError } from '../features/seller/utils/sellerListError';
import { orderListReturnTo } from '../features/seller/utils/sellerOrderQuery';
import { isSafeImageUrl } from '../features/ticketing/utils/formatters';
import { formatDateTimeShort, formatKrw } from '../features/ticketing/utils/formatters';

const route = useRoute();
const router = useRouter();
const { currentMember } = useAuthSession();
const saleId = computed(() => String(route.params.saleId));
const returnTo = computed(() => orderListReturnTo(route.query.return_to, saleId.value));
const order = ref<SellerOrderDetail | null>(null);
const error = ref<ReturnType<typeof sellerListError> | null>(null);
const loading = ref(true);
let active: AbortController | null = null;

const presentation = computed(() => (order.value ? getOrderStatusPresentation(order.value) : null));
const image = computed(() => {
  const url = order.value?.product_snapshot?.gallery?.[0]?.content_url;
  return isSafeImageUrl(url) ? url : null;
});

async function load() {
  active?.abort();
  const controller = new AbortController();
  active = controller;
  loading.value = true;
  order.value = null;
  error.value = null;
  try {
    const result = await fetchSellerOrderDetail(
      saleId.value,
      String(route.params.orderId),
      controller.signal,
    );
    if (!controller.signal.aborted) order.value = result;
  } catch (cause) {
    if (!controller.signal.aborted) error.value = sellerListError(cause);
  } finally {
    if (active === controller) {
      loading.value = false;
      active = null;
    }
  }
}
function goBack() {
  if (window.history.state?.back === returnTo.value) router.back();
  else void router.push(returnTo.value);
}
function errorAction() {
  if (error.value?.status === 401)
    void router.push({ path: '/seller/login', query: { redirect: route.fullPath } });
  else if (error.value?.status === 403) void router.push('/');
  else if (error.value?.status === 404) goBack();
  else void load();
}
watch(
  () => [route.params.saleId, route.params.orderId],
  () => void load(),
  { immediate: true },
);
watch(currentMember, () => void load());
onBeforeUnmount(() => active?.abort());
</script>

<template>
  <section class="seller-order" aria-labelledby="seller-order-title">
    <h1 id="seller-order-title">주문 상세</h1>
    <UiButton variant="text" size="small" @click="goBack">주문 목록으로</UiButton>
    <UiStateView v-if="loading" state="loading" title="주문을 불러오는 중" />
    <UiStateView v-else-if="error" v-bind="error" @action="errorAction" />
    <template v-else-if="order && presentation">
      <div class="seller-order__summary">
        <strong>{{ order.order_number }}</strong>
        <UiBadge :tone="presentation.tone" :label="presentation.label" />
        <p>주문 일시 {{ formatDateTimeShort(order.created_at) }}</p>
        <p>처리 상태 {{ presentation.processLabel }}</p>
      </div>
      <section aria-labelledby="seller-order-product">
        <h2 id="seller-order-product">상품 정보</h2>
        <div class="seller-order__product">
          <img v-if="image" :src="image" alt="" width="72" height="72" />
          <div>
            <p class="seller-order__name">
              {{ order.product_snapshot?.name ?? order.product_name }}
            </p>
            <p>판매글 {{ order.sale_id }}</p>
            <p>수량 {{ order.quantity }}개</p>
          </div>
        </div>
      </section>
      <section aria-labelledby="seller-order-payment">
        <h2 id="seller-order-payment">결제 정보</h2>
        <dl>
          <dt>상품 금액</dt>
          <dd>{{ formatKrw(order.unit_price * order.quantity) }}</dd>
          <dt>배송비</dt>
          <dd>{{ formatKrw(order.delivery_fee) }}</dd>
          <dt>총 결제 금액</dt>
          <dd>{{ formatKrw(order.total_amount) }}</dd>
        </dl>
      </section>
      <section aria-labelledby="seller-order-recipient">
        <h2 id="seller-order-recipient">수령 정보</h2>
        <p class="seller-order__hint">개인정보 보호를 위해 일부가 가려져 표시돼요.</p>
        <dl>
          <dt>받는 분</dt>
          <dd>{{ order.recipient_masked.name }}</dd>
          <dt>연락처</dt>
          <dd>{{ order.recipient_masked.phone }}</dd>
          <dt>주소</dt>
          <dd>
            {{ order.recipient_masked.region_path }}
            {{ order.recipient_masked.road_address_masked }}
            {{ order.recipient_masked.detail_address_masked }}
          </dd>
          <template v-if="order.dispatch_notice">
            <dt>출고 안내</dt>
            <dd>{{ order.dispatch_notice }}</dd>
          </template>
        </dl>
      </section>
      <section aria-labelledby="seller-order-cancel">
        <h2 id="seller-order-cancel">취소 상태</h2>
        <p class="seller-order__cancel-status">{{ presentation.label }}</p>
        <p v-if="order.cancelled_at">취소 일시 {{ formatDateTimeShort(order.cancelled_at) }}</p>
        <p v-if="presentation.notice && order.status === 'CANCELLED'">{{ presentation.notice }}</p>
        <p v-else-if="presentation.unresolvedKind === 'CANCEL'">{{ presentation.notice }}</p>
        <p class="seller-order__hint">업체는 취소 상태만 확인할 수 있어요.</p>
      </section>
    </template>
  </section>
</template>

<style scoped>
.seller-order {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: var(--wm-space-4);
}
h1 {
  margin: 0;
  font-weight: 700;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
}
h2 {
  margin: 0 0 var(--wm-space-2);
  font-size: var(--wm-text-title-size);
}
p,
dl,
dd {
  margin: 0;
  color: var(--wm-color-sub);
  font-size: var(--wm-text-label-size);
  overflow-wrap: anywhere;
}
.seller-order__summary {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-1);
}
.seller-order__product {
  display: flex;
  gap: var(--wm-space-3);
}
.seller-order__product img {
  width: 72px;
  height: 72px;
  object-fit: cover;
  border-radius: var(--wm-radius-card);
}
.seller-order__name {
  color: var(--wm-color-ink);
  font-weight: 700;
}
dl {
  display: grid;
  grid-template-columns: 96px 1fr;
  gap: var(--wm-space-2);
}
dt {
  color: var(--wm-color-sub);
  font-size: var(--wm-text-label-size);
}
dd {
  color: var(--wm-color-ink);
}
.seller-order__hint {
  font-size: var(--wm-text-caption-size);
}
</style>
