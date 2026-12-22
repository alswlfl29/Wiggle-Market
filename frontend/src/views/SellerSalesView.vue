<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router';
import { UiButton, UiChip, UiDialog, UiSearchField, UiStateView } from '../components/ui';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import { fetchSellerSales } from '../features/seller/api/sellerSaleApi';
import SellerSaleCard from '../features/seller/components/SellerSaleCard.vue';
import {
  clearSellerListPosition,
  saveSellerListPosition,
  takeSellerListPosition,
} from '../features/seller/state/sellerListPosition';
import type {
  SellerSale,
  SellerSaleCounts,
  SellerSaleFilters,
  SellerTab,
} from '../features/seller/types';
import {
  QUESTION_FILTERS,
  SALE_STATUS_FILTERS,
  SELLER_TABS,
  dateRange,
  readSellerFilters,
  sellerFiltersQuery,
} from '../features/seller/utils/sellerListQuery';
import { sellerListError } from '../features/seller/utils/sellerListError';

const route = useRoute();
const router = useRouter();
const { currentMember } = useAuthSession();
const tab = computed<SellerTab>(() =>
  route.path === '/seller/questions'
    ? 'questions'
    : route.path === '/seller/orders'
      ? 'orders'
      : 'products',
);
const title = computed(() => SELLER_TABS.find((item) => item.key === tab.value)!.title);
const filters = computed(() => readSellerFilters(route.query, tab.value));
const keyword = ref('');
const fromDate = ref('');
const toDate = ref('');
const validationError = ref('');
const items = ref<SellerSale[]>([]);
const counts = ref<SellerSaleCounts | null>(null);
const page = ref(1);
const hasNext = ref(false);
const loading = ref(true);
const loadingMore = ref(false);
const moreError = ref(false);
const error = ref<ReturnType<typeof sellerListError> | null>(null);
const notice = ref('');
let active: AbortController | null = null;
let restoreFrame = 0;
let loadVersion = 0;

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
  }
  // 요청 당시 조건을 고정하고, 취소된 요청은 새 목록에 반영하지 않는다.
  const requestedFilters = { ...filters.value };
  const firstPage = append ? page.value + 1 : 1;
  try {
    for (let target = firstPage; target <= (append ? firstPage : restorePages); target++) {
      const result = await fetchSellerSales(requestedFilters, target, controller.signal);
      if (controller.signal.aborted) return;
      items.value = [
        ...new Map(
          [...(target === 1 ? [] : items.value), ...result.items].map((sale) => [sale.id, sale]),
        ).values(),
      ];
      counts.value = result.counts;
      page.value = result.page;
      hasNext.value = result.has_next;
      if (!hasNext.value) break;
    }
  } catch (cause) {
    if (controller.signal.aborted) return;
    if (append) {
      const failure = sellerListError(cause);
      if (failure.status === 401 || failure.status === 403) {
        items.value = [];
        counts.value = null;
        hasNext.value = false;
        error.value = failure;
      } else moreError.value = true;
    } else {
      items.value = [];
      counts.value = null;
      error.value = sellerListError(cause);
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

async function applyFilters(patch: Partial<SellerSaleFilters>) {
  const next = { ...filters.value, ...patch };
  try {
    dateRange(next.from, next.to);
  } catch (cause) {
    validationError.value = (cause as Error).message;
    return;
  }
  validationError.value = '';
  const result = await router.replace({ path: route.path, query: sellerFiltersQuery(next) });
  // 같은 조건으로 재검색할 때에도 오류 복구가 가능하다.
  if (result) void load();
}
function search(value: string) {
  void applyFilters({ q: value });
}
function applyPeriod() {
  void applyFilters({ from: fromDate.value, to: toDate.value });
}
function clearFilters() {
  void router.replace({ path: route.path, query: {} });
}
function changeTab(next: (typeof SELLER_TABS)[number]) {
  if (next.key === tab.value) return;
  void router.push({
    path: next.path,
    query: sellerFiltersQuery({ ...filters.value, question_filter: 'ALL' }),
  });
}
function openSale(sale: SellerSale) {
  if (tab.value === 'products') {
    if (sale.display_status !== 'SCHEDULED' || sale.order_counts.all > 0) {
      notice.value =
        '상품은 판매 시작 전이며 주문이 없는 경우에만 수정할 수 있어요. 주문·Q&A 탭에서 판매 내역과 문의를 확인해 주세요.';
      return;
    }
    void router.push({
      path: `/seller/sales/${encodeURIComponent(sale.id)}/edit`,
      query: { return_to: route.fullPath },
    });
    return;
  }
  void router.push({
    path: `/seller/sales/${encodeURIComponent(sale.id)}/${tab.value}`,
    query: { return_to: route.fullPath },
  });
}
function errorAction() {
  if (error.value?.status === 401)
    void router.push({ path: '/seller/login', query: { redirect: route.fullPath } });
  else if (error.value?.status === 403) void router.push('/');
  else void load();
}

watch(
  () => route.fullPath,
  () => {
    if (!['/seller', '/seller/orders', '/seller/questions'].includes(route.path)) return;
    keyword.value = filters.value.q;
    fromDate.value = filters.value.from;
    toDate.value = filters.value.to;
    validationError.value = '';
    notice.value = '';
    const position = takeSellerListPosition(route.fullPath);
    if (position) keyword.value = position.draft;
    void load(false, position?.pages ?? 1, position?.scrollY ?? 0);
  },
  { immediate: true },
);
watch(currentMember, () => {
  clearSellerListPosition();
  void load();
});
onBeforeRouteLeave((to) => {
  if (to.path.startsWith('/seller/sales/') && !loading.value && !error.value) {
    saveSellerListPosition({
      path: route.fullPath,
      pages: page.value,
      scrollY: window.scrollY,
      draft: keyword.value,
    });
  } else clearSellerListPosition();
});
onBeforeUnmount(() => {
  loadVersion++;
  active?.abort();
  cancelAnimationFrame(restoreFrame);
});
</script>

<template>
  <section class="seller-sales" aria-labelledby="seller-sales-title">
    <nav class="seller-sales__tabs" aria-label="업체 관리 메뉴">
      <UiChip
        v-for="item in SELLER_TABS"
        :key="item.key"
        :label="item.label"
        :selected="tab === item.key"
        :show-checkmark="false"
        :aria-current="tab === item.key ? 'page' : undefined"
        @click="changeTab(item)"
      />
      <UiChip
        label="업체 정보"
        :selected="false"
        :show-checkmark="false"
        @click="router.push('/seller/profile')"
      />
    </nav>
    <h1 id="seller-sales-title">{{ title }}</h1>
    <template v-if="error?.state !== 'forbidden'">
      <UiSearchField
        v-model="keyword"
        placeholder="상품명·판매글 번호 검색"
        aria-label="상품명·판매글 번호 검색"
        :maxlength="100"
        allow-empty-submit
        :prevent-duplicate-submit="false"
        @search="search"
        @clear="search('')"
      />
      <form class="seller-sales__period" @submit.prevent="applyPeriod">
        <label
          >판매 시작일<input v-model="fromDate" type="date" aria-label="판매 시작일 이후"
        /></label>
        <label>종료일<input v-model="toDate" type="date" aria-label="판매 시작일 이전" /></label>
        <UiButton type="submit" size="small" variant="outlined">적용</UiButton>
      </form>
      <p v-if="validationError" role="alert" class="seller-sales__validation">
        {{ validationError }}
      </p>
      <div class="seller-sales__filters" role="group" aria-label="판매 상태 필터">
        <UiChip
          v-for="option in SALE_STATUS_FILTERS"
          :key="option.value"
          :label="`${option.label}${counts ? ` ${counts[option.count]}` : ''}`"
          :selected="(filters.display_status ?? '') === option.value"
          :show-checkmark="false"
          size="small"
          :data-status="option.value"
          @click="applyFilters({ display_status: option.value || null })"
        />
      </div>
      <div
        v-if="tab === 'questions'"
        class="seller-sales__filters"
        role="group"
        aria-label="질문 필터"
      >
        <UiChip
          v-for="option in QUESTION_FILTERS"
          :key="option.value"
          :label="option.label"
          :selected="filters.question_filter === option.value"
          :show-checkmark="false"
          size="small"
          :data-question-filter="option.value"
          @click="applyFilters({ question_filter: option.value })"
        />
      </div>
      <p v-if="tab === 'questions'" class="seller-sales__hint">
        한 판매글에 답변 대기와 답변 완료 문의가 함께 있을 수 있어요.
      </p>
    </template>
    <UiStateView v-if="loading" state="loading" title="판매글을 불러오는 중" />
    <UiStateView v-else-if="error" v-bind="error" @action="errorAction" />
    <UiStateView
      v-else-if="!items.length"
      state="empty"
      title="조건에 맞는 판매글이 없어요"
      description="검색어와 판매 시작 기간, 필터를 바꿔 보세요."
      action-label="검색 조건 초기화"
      @action="clearFilters"
    />
    <template v-else>
      <p class="seller-sales__hint">
        {{
          tab === 'products'
            ? '수정할 판매글을 선택해 주세요.'
            : `선택한 판매글의 ${tab === 'orders' ? '주문' : 'Q&A'}로 이동해요.`
        }}
      </p>
      <ul class="seller-sales__list">
        <li v-for="sale in items" :key="sale.id" :data-sale-id="sale.id">
          <button type="button" class="seller-sales__sale" @click="openSale(sale)">
            <SellerSaleCard :sale="sale">
              <p v-if="tab === 'orders'" class="seller-sales__counts">
                <span>주문 {{ sale.order_counts.all }}건</span> ·
                <span>결제 완료 {{ sale.order_counts.paid }}건</span> ·
                <span>결제 대기 {{ sale.order_counts.payment_pending }}건</span>
              </p>
              <p v-if="tab === 'questions'" class="seller-sales__counts">
                <span>Q&A {{ sale.question_counts.all }}건</span> ·
                <span>답변 대기 {{ sale.question_counts.waiting }}건</span> ·
                <span>답변 완료 {{ sale.question_counts.answered }}건</span>
              </p>
              <p
                v-if="
                  tab === 'products' &&
                  (sale.display_status !== 'SCHEDULED' || sale.order_counts.all > 0)
                "
                class="seller-sales__hint"
              >
                수정 불가 · 판매 시작 전·주문 없는 판매글만 수정 가능
              </p>
            </SellerSaleCard>
          </button>
        </li>
      </ul>
      <div v-if="moreError" role="alert" class="seller-sales__more-error">
        추가 판매글을 불러오지 못했어요.<UiButton
          variant="outlined"
          size="small"
          @click="load(true)"
          >다시 시도</UiButton
        >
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
    <UiButton
      v-if="tab === 'products' && !error && !loading"
      tone="action"
      full-width
      @click="router.push('/seller/products/new')"
      >상품 등록하기</UiButton
    >
    <UiDialog
      :open="Boolean(notice)"
      title="상품 수정 안내"
      :description="notice"
      variant="alert"
      @update:open="notice = ''"
      @confirm="notice = ''"
    />
  </section>
</template>
<style scoped>
.seller-sales {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}
.seller-sales__tabs,
.seller-sales__filters {
  display: flex;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}
h1 {
  margin: var(--wm-space-5) 0 0;
  font-weight: 700;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
}
.seller-sales__period {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: var(--wm-space-2);
}
.seller-sales__period label {
  flex: 1;
  min-width: 112px;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
}
.seller-sales__period input {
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
.seller-sales__hint {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}
.seller-sales__validation {
  margin: 0;
  color: var(--wm-color-error);
  font-size: var(--wm-text-label-size);
}
.seller-sales__list {
  padding: 0;
  margin: 0;
  list-style: none;
}
.seller-sales__sale {
  width: 100%;
  padding: var(--wm-space-4) 0;
  border: 0;
  background: transparent;
  font: inherit;
  cursor: pointer;
}
.seller-sales__sale:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
  border-radius: var(--wm-radius-sm);
}
.seller-sales__counts {
  margin: var(--wm-space-2) 0 0;
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
}
.seller-sales__counts span {
  display: inline-block;
  white-space: nowrap;
}
.seller-sales__more-error {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  color: var(--wm-color-error);
}
</style>
