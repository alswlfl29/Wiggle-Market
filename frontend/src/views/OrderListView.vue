<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiChip, UiStateView } from '../components/ui';
import { useRevalidateOnReturn } from '../lib/pwa';
import { fetchMyOrders } from '../features/orders/api/orderApi';
import {
  clearOrderListSnapshot,
  consumeOrderListSnapshot,
  saveOrderListSnapshot,
} from '../features/orders/state/orderListCache';
import type { OrderCounts, OrderFilterKey, OrderSummary } from '../features/orders/types';
import {
  ORDER_FILTER_OPTIONS,
  filterKeyToOrderStatus,
  formatKrw,
  formatOrderDateTime,
  getOrderStatusPresentation,
  parseOrderFilterQuery,
} from '../features/orders/utils/orderState';
import { isApiError } from '../types/apiError';

const PAGE_SIZE = 20;

const route = useRoute();
const router = useRouter();

const activeFilter = ref<OrderFilterKey>(parseOrderFilterQuery(route.query.status));
const items = ref<OrderSummary[]>([]);
const counts = ref<OrderCounts | null>(null);
const page = ref(1);
const hasNext = ref(false);
const serverTime = ref<string | null>(null);

const loading = ref(true);
const loadingMore = ref(false);
const loadMoreError = ref<string | null>(null);

type ListErrorState = {
  state: 'forbidden' | 'error';
  kind: 'unauthorized' | 'forbidden' | 'error';
  title: string;
  description: string;
  actionLabel: string;
};

const errorState = ref<ListErrorState | null>(null);

let activeAbort: AbortController | null = null;
let restoringSnapshot = false;

const emptyCopy = computed(() => {
  if (activeFilter.value === 'ALL') {
    return {
      title: '아직 주문 내역이 없어요',
      description: '티켓팅 상품을 둘러보고 주문을 시작해 보세요.',
      actionLabel: '티켓팅 보러 가기',
    };
  }
  const currentOption = ORDER_FILTER_OPTIONS.find((option) => option.key === activeFilter.value);
  const label = currentOption?.label ?? '선택한 상태';
  return {
    title: `${label} 주문이 없어요`,
    description: '다른 상태 필터를 선택하거나 전체 주문 내역을 확인해 보세요.',
    actionLabel: '전체 주문 보기',
  };
});

function getChipLabel(option: (typeof ORDER_FILTER_OPTIONS)[number]): string {
  if (!counts.value) {
    return option.label;
  }
  return `${option.label} ${counts.value[option.countKey]}`;
}

function classifyListError(error: unknown): ListErrorState {
  if (isApiError(error)) {
    if (error.status === 401 || error.code === 'UNAUTHORIZED') {
      return {
        state: 'forbidden',
        kind: 'unauthorized',
        title: '로그인이 필요해요',
        description: '내 주문 내역은 일반 회원으로 로그인한 뒤 확인할 수 있어요.',
        actionLabel: '로그인하러 가기',
      };
    }
    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        state: 'forbidden',
        kind: 'forbidden',
        title: '주문 내역을 볼 수 없어요',
        description: '일반 회원 계정의 본인 주문만 조회할 수 있어요.',
        actionLabel: '홈으로 이동',
      };
    }
    return {
      state: 'error',
      kind: 'error',
      title: '주문 내역을 불러오지 못했어요',
      description: error.message || '잠시 후 다시 시도해 주세요.',
      actionLabel: '다시 시도',
    };
  }

  return {
    state: 'error',
    kind: 'error',
    title: '주문 내역을 불러오지 못했어요',
    description: '연결 상태를 확인한 뒤 다시 시도해 주세요.',
    actionLabel: '다시 시도',
  };
}

async function loadOrders(targetPage = 1, append = false) {
  if (activeAbort) {
    activeAbort.abort();
  }
  const controller = new AbortController();
  activeAbort = controller;

  if (append) {
    loadingMore.value = true;
    loadMoreError.value = null;
  } else {
    loading.value = true;
    errorState.value = null;
    loadMoreError.value = null;
  }

  try {
    const response = await fetchMyOrders(
      {
        status: filterKeyToOrderStatus(activeFilter.value),
        page: targetPage,
        size: PAGE_SIZE,
      },
      controller.signal,
    );

    if (controller.signal.aborted) {
      return;
    }

    counts.value = response.data.counts;
    page.value = response.data.page;
    hasNext.value = response.data.has_next;
    serverTime.value = response.serverTime;
    items.value = append ? [...items.value, ...response.data.items] : response.data.items;
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    if (append) {
      loadMoreError.value = isApiError(error)
        ? error.message
        : '추가 주문을 불러오지 못했어요. 다시 시도해 주세요.';
    } else {
      errorState.value = classifyListError(error);
    }
  } finally {
    if (activeAbort === controller) {
      activeAbort = null;
    }
    loading.value = false;
    loadingMore.value = false;
  }
}

async function selectFilter(nextFilter: OrderFilterKey) {
  if (nextFilter === activeFilter.value && !errorState.value) {
    return;
  }
  clearOrderListSnapshot();
  activeFilter.value = nextFilter;

  const nextQuery = { ...route.query };
  if (nextFilter === 'ALL') {
    delete nextQuery.status;
  } else {
    nextQuery.status = nextFilter;
  }
  await router.replace({ query: nextQuery });
  await loadOrders(1, false);
}

function handleLoadMore() {
  if (loadingMore.value || !hasNext.value) {
    return;
  }
  void loadOrders(page.value + 1, true);
}

function handleErrorAction() {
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
  if (errorState.value.kind === 'forbidden') {
    void router.push('/');
    return;
  }
  void loadOrders(1, false);
}

function handleEmptyAction() {
  if (activeFilter.value === 'ALL') {
    void router.push('/ticketing');
    return;
  }
  void selectFilter('ALL');
}

function captureSnapshotBeforeDetail() {
  if (loading.value || errorState.value || !counts.value) {
    return;
  }
  const scrollY = typeof window !== 'undefined' ? window.scrollY : 0;
  saveOrderListSnapshot({
    filter: activeFilter.value,
    items: items.value,
    counts: counts.value,
    page: page.value,
    hasNext: hasNext.value,
    serverTime: serverTime.value,
    scrollY,
  });
}

function openOrderDetail(orderId: string) {
  captureSnapshotBeforeDetail();
  void router.push(`/orders/${encodeURIComponent(orderId)}`);
}

onBeforeRouteLeave((to) => {
  if (to.name === 'order-detail') {
    captureSnapshotBeforeDetail();
  } else {
    clearOrderListSnapshot();
  }
});

watch(
  () => route.query.status,
  (nextStatus) => {
    if (restoringSnapshot) {
      return;
    }
    const parsed = parseOrderFilterQuery(nextStatus);
    if (parsed !== activeFilter.value) {
      activeFilter.value = parsed;
      void loadOrders(1, false);
    }
  },
);

useRevalidateOnReturn(() => {
  if (!loading.value && !loadingMore.value) {
    void loadOrders(1, false);
  }
});

onMounted(async () => {
  const initialFilter = parseOrderFilterQuery(route.query.status);
  activeFilter.value = initialFilter;

  const snapshot = consumeOrderListSnapshot(initialFilter);
  if (snapshot) {
    restoringSnapshot = true;
    items.value = snapshot.items;
    counts.value = snapshot.counts;
    page.value = snapshot.page;
    hasNext.value = snapshot.hasNext;
    serverTime.value = snapshot.serverTime;
    loading.value = false;
    errorState.value = null;

    await nextTick();
    if (typeof window !== 'undefined') {
      window.scrollTo({ top: snapshot.scrollY, behavior: 'auto' });
      window.requestAnimationFrame(() => {
        window.scrollTo({ top: snapshot.scrollY, behavior: 'auto' });
      });
    }
    restoringSnapshot = false;
    return;
  }

  await loadOrders(1, false);
});

onBeforeUnmount(() => {
  if (activeAbort) {
    activeAbort.abort();
    activeAbort = null;
  }
});
</script>

<template>
  <div class="wm-order-list" data-testid="order-list-page">
    <header class="wm-order-list__header">
      <h1 class="wm-order-list__title">내 주문 내역</h1>
    </header>

    <div
      v-if="errorState?.state !== 'forbidden'"
      class="wm-order-list__filters"
      role="group"
      aria-label="주문 상태 필터"
      data-testid="order-filter-bar"
    >
      <UiChip
        v-for="option in ORDER_FILTER_OPTIONS"
        :key="option.key"
        :label="getChipLabel(option)"
        :value="option.key"
        :selected="activeFilter === option.key"
        :show-checkmark="false"
        size="small"
        tone="brand"
        variant="filled"
        :data-filter-key="option.key"
        @click="selectFilter(option.key)"
      />
    </div>

    <UiStateView
      v-if="loading"
      state="loading"
      title="주문 내역을 불러오는 중"
      description="본인 주문 목록과 최신 처리 상태를 확인하고 있어요."
      :skeleton-count="3"
      compact
      data-testid="order-list-loading"
    />

    <UiStateView
      v-else-if="errorState"
      :state="errorState.state"
      :title="errorState.title"
      :description="errorState.description"
      :action-label="errorState.actionLabel"
      compact
      :data-testid="errorState.state === 'forbidden' ? 'order-list-forbidden' : 'order-list-error'"
      @action="handleErrorAction"
    />

    <UiStateView
      v-else-if="items.length === 0"
      state="empty"
      :title="emptyCopy.title"
      :description="emptyCopy.description"
      :action-label="emptyCopy.actionLabel"
      compact
      data-testid="order-list-empty"
      @action="handleEmptyAction"
    />

    <section v-else class="wm-order-list__content" aria-label="주문 목록">
      <ul class="wm-order-list__items" data-testid="order-list-items">
        <li
          v-for="order in items"
          :key="order.id"
          class="wm-order-card"
          :data-order-id="order.id"
          :data-order-status="order.status"
          :data-payment-status="order.payment_status"
        >
          <button
            type="button"
            class="wm-order-card__button"
            :aria-label="`${order.product_name} 주문 상세 보기`"
            @click="openOrderDetail(order.id)"
          >
            <div class="wm-order-card__top">
              <span class="wm-order-card__number">{{ order.order_number }}</span>
              <span class="wm-order-card__date">{{ formatOrderDateTime(order.created_at) }}</span>
            </div>

            <div class="wm-order-card__badges">
              <UiBadge
                :label="getOrderStatusPresentation(order, serverTime).label"
                :tone="getOrderStatusPresentation(order, serverTime).tone"
                variant="soft"
                size="medium"
              />
              <span class="wm-order-card__process" data-testid="order-process-status">
                {{ getOrderStatusPresentation(order, serverTime).processLabel }}
              </span>
            </div>

            <p class="wm-order-card__product">{{ order.product_name }}</p>
            <p class="wm-order-card__meta">수량 {{ order.quantity }}개</p>
            <p class="wm-order-card__amount">{{ formatKrw(order.total_amount) }}</p>

            <p
              v-if="
                getOrderStatusPresentation(order, serverTime).isUnresolved &&
                getOrderStatusPresentation(order, serverTime).notice
              "
              class="wm-order-card__notice"
              role="status"
              data-testid="order-unresolved-notice"
            >
              {{ getOrderStatusPresentation(order, serverTime).notice }}
            </p>
          </button>
        </li>
      </ul>

      <div v-if="loadMoreError" class="wm-order-list__more-error" role="alert">
        <p class="wm-order-list__more-error-text">{{ loadMoreError }}</p>
        <UiButton variant="outlined" tone="neutral" size="small" @click="handleLoadMore">
          다시 불러오기
        </UiButton>
      </div>

      <div v-if="hasNext" class="wm-order-list__more">
        <UiButton
          variant="outlined"
          tone="neutral"
          full-width
          :loading="loadingMore"
          loading-label="불러오는 중"
          data-testid="order-list-load-more"
          @click="handleLoadMore"
        >
          더 보기
        </UiButton>
      </div>
    </section>
  </div>
</template>

<style scoped>
.wm-order-list {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-order-list__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.wm-order-list__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-list__filters {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  overflow-x: auto;
  padding-bottom: var(--wm-space-1);
  scrollbar-width: none;
}

.wm-order-list__filters::-webkit-scrollbar {
  display: none;
}

.wm-order-list__items {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
}

.wm-order-card {
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-order-card:last-child {
  border-bottom: none;
}

.wm-order-card__button {
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-1);
  padding: var(--wm-space-5) 0;
  border: none;
  background: transparent;
  text-align: left;
  cursor: pointer;
  color: inherit;
  font-family: inherit;
}

.wm-order-card__button:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
  border-radius: var(--wm-radius-sm);
}

.wm-order-card__top {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-order-card__number {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-card__date {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-muted);
  flex-shrink: 0;
}

.wm-order-card__badges {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
  margin-top: var(--wm-space-1);
}

.wm-order-card__process {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-order-card__product {
  margin: var(--wm-space-2) 0 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 500;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-order-card__meta {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-order-card__amount {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-order-card__notice {
  width: 100%;
  box-sizing: border-box;
  margin: var(--wm-space-3) 0 0;
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  word-break: keep-all;
}

.wm-order-list__more {
  margin-top: var(--wm-space-4);
}

.wm-order-list__more-error {
  margin-top: var(--wm-space-3);
  padding: var(--wm-space-3);
  border: 1px solid var(--wm-color-error);
  border-radius: var(--wm-radius-sm);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-order-list__more-error-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-error);
}
</style>
