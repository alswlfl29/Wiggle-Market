<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiChip, UiSearchField, UiStateView } from '../components/ui';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import { getOrderStatusPresentation } from '../features/orders/utils/orderState';
import { fetchSellerOrders } from '../features/seller/api/sellerOrderApi';
import SellerSaleCard from '../features/seller/components/SellerSaleCard.vue';
import {
  clearSellerOrderListPosition,
  saveSellerOrderListPosition,
  takeSellerOrderListPosition,
} from '../features/seller/state/sellerOrderListPosition';
import type { OrderCounts } from '../features/orders/types';
import type { ExploreSaleSummary } from '../features/explore/types';
import type { SellerOrderFilters, SellerOrderSummary } from '../features/seller/types';
import { dateRange, sellerListReturnTo } from '../features/seller/utils/sellerListQuery';
import { sellerListError } from '../features/seller/utils/sellerListError';
import {
  ORDER_STATUS_OPTIONS,
  orderFiltersQuery,
  readOrderFilters,
} from '../features/seller/utils/sellerOrderQuery';
import { formatDateTimeShort, formatKrw } from '../features/ticketing/utils/formatters';

const route = useRoute();
const router = useRouter();
const { currentMember } = useAuthSession();
const saleId = computed(() => String(route.params.saleId));
const salesReturnTo = computed(() => sellerListReturnTo(route.query.return_to, 'orders'));
const filters = computed(() => readOrderFilters(route.query));
const keyword = ref('');
const fromDate = ref('');
const toDate = ref('');
const validationError = ref('');
const sale = ref<ExploreSaleSummary | null>(null);
const items = ref<SellerOrderSummary[]>([]);
const counts = ref<OrderCounts | null>(null);
const page = ref(1);
const hasNext = ref(false);
const loading = ref(true);
const loadingMore = ref(false);
const moreError = ref(false);
const error = ref<ReturnType<typeof sellerListError> | null>(null);
let active: AbortController | null = null;
let restoreFrame = 0;
let loadVersion = 0;

const hasFilter = computed(() => Boolean(Object.values(filters.value).some(Boolean)));

async function load(append = false, restorePages = 1, restoreScroll = 0) {
  if (append && (loading.value || loadingMore.value || !hasNext.value)) return;
  const version = ++loadVersion;
  active?.abort();
  cancelAnimationFrame(restoreFrame);
  const controller = new AbortController();
  active = controller;
  moreError.value = false;
  if (append) loadingMore.value = true;
  else {
    loading.value = true;
    loadingMore.value = false;
    error.value = null;
    items.value = [];
    counts.value = null;
    hasNext.value = false;
    // 판매글 문맥은 다른 판매글로 이동할 때만 비운다.
    if (sale.value?.id !== saleId.value) sale.value = null;
  }
  const requested: SellerOrderFilters = { ...filters.value };
  const firstPage = append ? page.value + 1 : 1;
  try {
    for (let target = firstPage; target <= (append ? firstPage : restorePages); target++) {
      const result = await fetchSellerOrders(saleId.value, requested, target, controller.signal);
      if (controller.signal.aborted) return;
      items.value = [
        ...new Map(
          [...(target === 1 ? [] : items.value), ...result.items].map((order) => [order.id, order]),
        ).values(),
      ];
      sale.value = result.sale;
      counts.value = result.counts;
      page.value = result.page;
      hasNext.value = result.has_next;
      if (!hasNext.value) break;
    }
  } catch (cause) {
    if (controller.signal.aborted) return;
    const failure = sellerListError(cause);
    if (append && failure.status !== 401 && failure.status !== 403 && failure.status !== 404) {
      moreError.value = true;
    } else {
      items.value = [];
      counts.value = null;
      hasNext.value = false;
      sale.value = null;
      error.value = failure;
    }
  } finally {
    if (active === controller) {
      loading.value = false;
      loadingMore.value = false;
      active = null;
    }
  }
  if (!append && !controller.signal.aborted && !error.value) {
    await nextTick();
    if (version !== loadVersion) return;
    restoreFrame = requestAnimationFrame(() =>
      window.scrollTo({ top: restoreScroll, behavior: 'auto' }),
    );
  }
}

async function applyFilters(patch: Partial<SellerOrderFilters>) {
  const next = { ...filters.value, ...patch };
  try {
    dateRange(next.from, next.to);
  } catch (cause) {
    validationError.value = (cause as Error).message;
    return;
  }
  validationError.value = '';
  const result = await router.replace({
    path: route.path,
    query: orderFiltersQuery(next, route.query.return_to as string | undefined),
  });
  if (result) void load();
}
function clearFilters() {
  void router.replace({
    path: route.path,
    query: orderFiltersQuery(
      { q: '', status: null, from: '', to: '' },
      route.query.return_to as string | undefined,
    ),
  });
}
function applyPeriod() {
  void applyFilters({ from: fromDate.value, to: toDate.value });
}
function openOrder(order: SellerOrderSummary) {
  void router.push({
    path: `/seller/sales/${encodeURIComponent(saleId.value)}/orders/${encodeURIComponent(order.id)}`,
    query: { return_to: route.fullPath },
  });
}
function goSales() {
  if (window.history.state?.back === salesReturnTo.value) router.back();
  else void router.push(salesReturnTo.value);
}
function errorAction() {
  if (error.value?.status === 401)
    void router.push({ path: '/seller/login', query: { redirect: route.fullPath } });
  else if (error.value?.status === 403) void router.push('/');
  else if (error.value?.status === 404) goSales();
  else void load();
}
function presentation(order: SellerOrderSummary) {
  return getOrderStatusPresentation(order);
}

watch(
  () => route.fullPath,
  () => {
    if (route.name !== 'seller-sale-orders') return;
    keyword.value = filters.value.q;
    fromDate.value = filters.value.from;
    toDate.value = filters.value.to;
    validationError.value = '';
    const position = takeSellerOrderListPosition(route.fullPath);
    if (position) keyword.value = position.draft;
    void load(false, position?.pages ?? 1, position?.scrollY ?? 0);
  },
  { immediate: true },
);
watch(currentMember, () => {
  clearSellerOrderListPosition();
  void load();
});
onBeforeRouteLeave((to) => {
  if (
    to.path.startsWith(`/seller/sales/${saleId.value}/orders/`) &&
    !loading.value &&
    !error.value
  ) {
    saveSellerOrderListPosition({
      path: route.fullPath,
      pages: page.value,
      scrollY: window.scrollY,
      draft: keyword.value,
    });
  } else clearSellerOrderListPosition();
});
onBeforeUnmount(() => {
  loadVersion++;
  active?.abort();
  cancelAnimationFrame(restoreFrame);
});
</script>

<template>
  <section class="seller-orders" aria-labelledby="seller-orders-title">
    <h1 id="seller-orders-title">이 상품의 주문</h1>
    <UiButton variant="text" size="small" @click="goSales">판매글 목록으로</UiButton>
    <UiStateView v-if="loading && !sale" state="loading" title="주문을 불러오는 중" />
    <UiStateView v-else-if="error" v-bind="error" @action="errorAction" />
    <template v-else>
      <SellerSaleCard v-if="sale" :sale="sale" />
      <template v-if="sale">
        <UiSearchField
          v-model="keyword"
          placeholder="주문번호 검색"
          aria-label="주문번호 검색"
          :maxlength="100"
          allow-empty-submit
          :prevent-duplicate-submit="false"
          @search="(value: string) => applyFilters({ q: value })"
          @clear="applyFilters({ q: '' })"
        />
        <form class="seller-orders__period" @submit.prevent="applyPeriod">
          <label
            >주문 시작일<input v-model="fromDate" type="date" aria-label="주문 시작일 이후"
          /></label>
          <label>종료일<input v-model="toDate" type="date" aria-label="주문 종료일 이전" /></label>
          <UiButton type="submit" size="small" variant="outlined">적용</UiButton>
        </form>
        <p v-if="validationError" role="alert" class="seller-orders__validation">
          {{ validationError }}
        </p>
        <div class="seller-orders__filters" role="group" aria-label="주문 상태 필터">
          <UiChip
            v-for="option in ORDER_STATUS_OPTIONS"
            :key="option.value"
            :label="`${option.label}${counts ? ` ${counts[option.count]}` : ''}`"
            :selected="(filters.status ?? '') === option.value"
            :show-checkmark="false"
            size="small"
            :data-status="option.value"
            @click="applyFilters({ status: option.value || null })"
          />
        </div>
        <p v-if="counts" role="status">
          {{ hasFilter ? '조건에 맞는 주문' : '전체 주문' }}
          {{
            counts[ORDER_STATUS_OPTIONS.find((o) => o.value === (filters.status ?? ''))!.count]
          }}건
        </p>
      </template>
      <UiStateView v-if="loading" state="loading" title="주문을 불러오는 중" />
      <template v-else-if="!items.length">
        <UiStateView
          v-if="hasFilter"
          state="empty"
          title="조건에 맞는 주문이 없어요"
          description="주문번호와 기간, 상태를 바꿔 보세요."
          action-label="검색 조건 초기화"
          @action="clearFilters"
        />
        <UiStateView
          v-else
          state="empty"
          title="아직 주문이 없어요"
          description="새로운 주문이 도착하면 여기에 표시돼요."
          action-label="판매글 목록으로"
          @action="goSales"
        />
      </template>
      <template v-else>
        <ul class="seller-orders__list">
          <li v-for="order in items" :key="order.id" :data-order-id="order.id">
            <button type="button" class="seller-orders__order" @click="openOrder(order)">
              <span class="seller-orders__head">
                <strong>{{ order.order_number }}</strong>
                <UiBadge :tone="presentation(order).tone" :label="presentation(order).label" />
              </span>
              <span>{{ order.product_name }}</span>
              <span>주문자 {{ order.buyer_name_masked }} · 수량 {{ order.quantity }}</span>
              <span
                >{{ formatKrw(order.total_amount) }} ·
                {{ formatDateTimeShort(order.created_at) }}</span
              >
            </button>
          </li>
        </ul>
        <div v-if="moreError" role="alert" class="seller-orders__more-error">
          추가 주문을 불러오지 못했어요.
          <UiButton variant="outlined" size="small" @click="load(true)">다시 시도</UiButton>
        </div>
        <UiButton
          v-else-if="hasNext"
          variant="outlined"
          full-width
          :loading="loadingMore"
          @click="load(true)"
          >더 보기</UiButton
        >
      </template>
    </template>
  </section>
</template>

<style scoped>
.seller-orders {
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
p {
  margin: 0;
  color: var(--wm-color-sub);
  font-size: var(--wm-text-label-size);
}
.seller-orders__filters {
  display: flex;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}
.seller-orders__period {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: var(--wm-space-2);
}
.seller-orders__period label {
  flex: 1;
  min-width: 112px;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
}
.seller-orders__period input {
  box-sizing: border-box;
  width: 100%;
  min-width: 0;
  min-height: var(--wm-touch-min);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-sm);
  padding: var(--wm-space-2);
  color: var(--wm-color-ink);
  background: var(--wm-color-white);
  font: inherit;
}
.seller-orders__validation {
  color: var(--wm-color-error);
}
.seller-orders__list {
  padding: 0;
  margin: 0;
  list-style: none;
}
.seller-orders__order {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  padding: var(--wm-space-4) 0;
  border: 0;
  border-bottom: 1px solid var(--wm-color-line);
  background: transparent;
  color: var(--wm-color-ink);
  font: inherit;
  text-align: left;
  cursor: pointer;
  overflow-wrap: anywhere;
}
.seller-orders__order:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}
.seller-orders__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: var(--wm-space-2);
}
.seller-orders__more-error {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  color: var(--wm-color-error);
}
</style>
