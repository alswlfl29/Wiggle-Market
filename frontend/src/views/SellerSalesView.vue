<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router';
import logoSvg from '../assets/Logo.svg';
import {
  UiButton,
  UiChip,
  UiDialog,
  UiIconButton,
  UiSearchField,
  UiStateView,
  UiTopNavigation,
} from '../components/ui';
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
const isScrolled = ref(false);
const tab = computed<SellerTab>(() =>
  route.path === '/seller/questions'
    ? 'questions'
    : route.path === '/seller/orders'
      ? 'orders'
      : 'products',
);
const isProductsTab = computed(() => tab.value === 'products');
const title = computed(() => SELLER_TABS.find((item) => item.key === tab.value)!.title);
const sellerRegionName = computed(() => {
  const region = currentMember.value?.region?.trim();
  return region && region.length > 0 ? region : null;
});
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

const displayedProductCount = computed(() => {
  if (!counts.value) {
    return items.value.length;
  }
  const activeOption = SALE_STATUS_FILTERS.find(
    (option) => option.value === (filters.value.display_status ?? ''),
  );
  return activeOption ? counts.value[activeOption.count] : counts.value.all;
});

function updateScrollState() {
  if (typeof window === 'undefined') {
    return;
  }
  isScrolled.value = window.scrollY > 4;
}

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
function openQuestionsTab() {
  if (tab.value === 'questions') return;
  void router.push('/seller/questions');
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
onMounted(() => {
  updateScrollState();
  window.addEventListener('scroll', updateScrollState, { passive: true });
});
onBeforeUnmount(() => {
  window.removeEventListener('scroll', updateScrollState);
  loadVersion++;
  active?.abort();
  cancelAnimationFrame(restoreFrame);
});
</script>

<template>
  <section
    class="seller-sales"
    :class="{ 'seller-sales--with-fab': isProductsTab }"
    :aria-label="title"
  >
    <div class="seller-sales__header-bleed">
      <UiTopNavigation align="left" :elevated="isScrolled" aria-label="판매업체 상단 내비게이션">
        <template #title>
          <span class="seller-sales__brand" data-testid="seller-brand">
            <img :src="logoSvg" alt="꼬물장터" class="seller-sales__brand-logo" />
          </span>
        </template>
        <template #trailing>
          <span
            v-if="sellerRegionName"
            class="seller-sales__region-pill"
            data-testid="seller-member-region"
          >
            {{ sellerRegionName }}
          </span>
          <UiIconButton
            variant="ghost"
            tone="neutral"
            size="medium"
            v-bind="{ ariaLabel: 'Q&A 관리' }"
            data-testid="seller-header-questions"
            @click="openQuestionsTab"
          >
            <svg viewBox="0 0 24 24" width="22" height="22" fill="none" aria-hidden="true">
              <path
                d="M4 5.5C4 4.67157 4.67157 4 5.5 4H18.5C19.3284 4 20 4.67157 20 5.5V15.5C20 16.3284 19.3284 17 18.5 17H9L5 20V17H5.5C4.67157 17 4 16.3284 4 15.5V5.5Z"
                fill="currentColor"
              />
              <line
                x1="8"
                y1="9"
                x2="16"
                y2="9"
                stroke="#FFFFFF"
                stroke-width="1.6"
                stroke-linecap="round"
              />
              <line
                x1="8"
                y1="12.5"
                x2="13.5"
                y2="12.5"
                stroke="#FFFFFF"
                stroke-width="1.6"
                stroke-linecap="round"
              />
            </svg>
          </UiIconButton>
        </template>
      </UiTopNavigation>
    </div>

    <h1 v-if="!isProductsTab" id="seller-sales-title" class="seller-sales__title">{{ title }}</h1>

    <template v-if="error?.state !== 'forbidden'">
      <UiSearchField
        v-model="keyword"
        placeholder="상품명·게시글 번호 검색"
        aria-label="상품명·게시글 번호 검색"
        :maxlength="100"
        allow-empty-submit
        :prevent-duplicate-submit="false"
        @search="search"
        @clear="search('')"
      />

      <form v-if="!isProductsTab" class="seller-sales__period" @submit.prevent="applyPeriod">
        <label
          >판매 시작일<input v-model="fromDate" type="date" aria-label="판매 시작일 이후"
        /></label>
        <label>종료일<input v-model="toDate" type="date" aria-label="판매 시작일 이전" /></label>
        <UiButton type="submit" size="small" variant="outlined">적용</UiButton>
      </form>
      <p v-if="validationError" role="alert" class="seller-sales__validation">
        {{ validationError }}
      </p>

      <div
        class="seller-sales__filters"
        :class="{ 'seller-sales__filters--scroll': isProductsTab }"
        role="group"
        aria-label="판매 상태 필터"
      >
        <UiChip
          v-for="option in SALE_STATUS_FILTERS"
          :key="option.value"
          :label="
            isProductsTab
              ? option.shortLabel
              : `${option.label}${counts ? ` ${counts[option.count]}` : ''}`
          "
          variant="filled"
          tone="brand"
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
      description="검색어와 필터를 바꿔 보세요."
      action-label="검색 조건 초기화"
      @action="clearFilters"
    />
    <template v-else>
      <p v-if="isProductsTab" class="seller-sales__total" data-testid="seller-product-count">
        등록 상품 <strong>{{ displayedProductCount }}</strong>건
      </p>
      <p v-else class="seller-sales__hint">
        {{ `선택한 판매글의 ${tab === 'orders' ? '주문' : 'Q&A'}로 이동해요.` }}
      </p>

      <ul class="seller-sales__list">
        <li
          v-for="sale in items"
          :key="sale.id"
          class="seller-sales__list-item"
          :data-sale-id="sale.id"
        >
          <button type="button" class="seller-sales__sale" @click="openSale(sale)">
            <SellerSaleCard :sale="sale" :compact="isProductsTab">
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

    <button
      v-if="isProductsTab && !error && !loading"
      type="button"
      class="seller-sales__fab"
      data-testid="seller-register-fab"
      @click="router.push('/seller/products/new')"
    >
      <span class="seller-sales__fab-plus" aria-hidden="true">+</span>
      <span>상품 등록</span>
    </button>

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
.seller-sales--with-fab {
  padding-bottom: 72px;
}
.seller-sales__header-bleed {
  margin: calc(var(--wm-space-4) * -1) calc(var(--wm-gutter) * -1) 0;
}
.seller-sales__brand {
  display: inline-flex;
  align-items: center;
}
.seller-sales__brand-logo {
  display: block;
  height: 26px;
  width: auto;
}
.seller-sales__region-pill {
  display: inline-flex;
  align-items: center;
  min-height: 32px;
  padding: 0 var(--wm-space-2);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-sub);
}
.seller-sales__title {
  margin: var(--wm-space-1) 0 0;
  font-weight: 700;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  color: var(--wm-color-ink);
}
.seller-sales__filters {
  display: flex;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}
.seller-sales__filters--scroll {
  flex-wrap: nowrap;
  overflow-x: auto;
  padding-bottom: 2px;
  scrollbar-width: none;
}
.seller-sales__filters--scroll::-webkit-scrollbar {
  display: none;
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
.seller-sales__total {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}
.seller-sales__total strong {
  font-weight: 700;
  color: var(--wm-color-ink);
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
.seller-sales__list-item + .seller-sales__list-item {
  border-top: 1px solid var(--wm-color-line);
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
.seller-sales__fab {
  position: fixed;
  bottom: calc(var(--wm-bottom-nav-height) + var(--wm-safe-area-bottom) + var(--wm-space-4));
  right: max(var(--wm-gutter), calc(50% - var(--wm-shell-max-width) / 2 + var(--wm-gutter)));
  z-index: 20;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--wm-space-2);
  min-height: 48px;
  padding: 0 var(--wm-space-5);
  border: 0;
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-brand-primary);
  color: var(--wm-color-on-brand);
  font: inherit;
  font-size: var(--wm-text-body-size);
  line-height: 1;
  font-weight: 700;
  box-shadow: 0 4px 12px rgba(34, 34, 34, 0.14);
  cursor: pointer;
  transition: background-color var(--wm-transition-fast);
}
.seller-sales__fab:hover,
.seller-sales__fab:active {
  background-color: var(--wm-color-brand-secondary);
}
.seller-sales__fab:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}
.seller-sales__fab-plus {
  font-size: 20px;
  line-height: 1;
  font-weight: 700;
}
@media (max-width: 359px) {
  .seller-sales__header-bleed {
    margin: calc(var(--wm-space-4) * -1) calc(var(--wm-gutter-narrow) * -1) 0;
  }
}
</style>
