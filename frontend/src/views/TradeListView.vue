<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router';
import { UiButton, UiChip, UiSearchField, UiStateView } from '../components/ui';
import { fetchExploreCategories, fetchTradePosts } from '../features/explore/api/exploreApi';
import TradeFilterSheet, {
  type TradeFilterApplyPayload,
} from '../features/explore/components/TradeFilterSheet.vue';
import TradeListCard from '../features/explore/components/TradeListCard.vue';
import { tradeListCache } from '../features/explore/state/exploreListCache';
import type {
  ExploreCategoryItem,
  ExploreTradeSort,
  ExploreTradeSummary,
  ExploreTradeType,
  TradeListFilters,
} from '../features/explore/types';
import {
  EXPLORE_PAGE_SIZE,
  MAX_SEARCH_QUERY_LENGTH,
  TRADE_SORT_OPTIONS,
  TRADE_TYPE_FILTER_OPTIONS,
  buildTradeFilterKey,
  createDefaultTradeFilters,
  findCategoryName,
  formatPriceRangeLabel,
  mergeUniqueById,
  parseTradeFiltersFromQuery,
  serializeTradeFiltersToQuery,
} from '../features/explore/utils/listQuery';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();

const filters = ref<TradeListFilters>(parseTradeFiltersFromQuery(route.query));
const searchInput = ref(filters.value.q);
const selectedRegionLabel = ref<string | null>(null);
const categories = ref<ExploreCategoryItem[]>([]);
const filterSheetOpen = ref(false);

const items = ref<ExploreTradeSummary[]>([]);
const page = ref(1);
const hasNext = ref(false);
const serverTime = ref<string | null>(null);

const loading = ref(true);
const loadingMore = ref(false);
const errorState = ref<{ title: string; description: string } | null>(null);
const loadMoreError = ref<string | null>(null);

const sentinelRef = ref<HTMLElement | null>(null);

let activeAbort: AbortController | null = null;
let categoriesAbort: AbortController | null = null;
let requestToken = 0;
let syncingRouteQuery = false;
let intersectionObserver: IntersectionObserver | null = null;

const activeDetailFilterCount = computed(() => {
  let count = 0;
  if (filters.value.categoryId) count += 1;
  if (filters.value.regionId) count += 1;
  if (filters.value.minPrice !== null || filters.value.maxPrice !== null) count += 1;
  if (filters.value.excludeCompleted) count += 1;
  return count;
});

const hasAnyFilter = computed(
  () =>
    filters.value.q.trim().length > 0 ||
    filters.value.tradeType !== null ||
    activeDetailFilterCount.value > 0 ||
    filters.value.sort !== 'LATEST',
);

const activeCategoryName = computed(
  () =>
    findCategoryName(categories.value, filters.value.categoryId) ??
    (filters.value.categoryId ? `카테고리 #${filters.value.categoryId}` : null),
);

const activeRegionTagLabel = computed(() => {
  if (!filters.value.regionId) {
    return null;
  }
  return selectedRegionLabel.value ?? `지역 #${filters.value.regionId}`;
});

const activePriceRangeLabel = computed(() =>
  formatPriceRangeLabel(filters.value.minPrice, filters.value.maxPrice),
);

function setupIntersectionObserver() {
  if (intersectionObserver) {
    intersectionObserver.disconnect();
    intersectionObserver = null;
  }
  if (typeof window === 'undefined' || typeof IntersectionObserver === 'undefined') {
    return;
  }
  const target = sentinelRef.value;
  if (!target) {
    return;
  }
  intersectionObserver = new IntersectionObserver(
    (entries) => {
      if (entries.some((entry) => entry.isIntersecting)) {
        handleLoadMore();
      }
    },
    { rootMargin: '200px 0px' },
  );
  intersectionObserver.observe(target);
}

watch(sentinelRef, () => {
  setupIntersectionObserver();
});

async function loadCategories() {
  categoriesAbort?.abort();
  categoriesAbort = new AbortController();
  try {
    categories.value = await fetchExploreCategories(categoriesAbort.signal);
  } catch {
    // 카테고리 기준정보 실패는 목록 탐색 자체를 막지 않는다.
  }
}

async function loadPage(targetPage: number, append: boolean) {
  if (!append) {
    activeAbort?.abort();
  }
  const controller = new AbortController();
  activeAbort = controller;
  const token = ++requestToken;

  if (append) {
    loadingMore.value = true;
    loadMoreError.value = null;
  } else {
    loading.value = true;
    loadingMore.value = false;
    errorState.value = null;
    loadMoreError.value = null;
  }

  try {
    const result = await fetchTradePosts(
      filters.value,
      targetPage,
      EXPLORE_PAGE_SIZE,
      controller.signal,
    );

    if (token !== requestToken || controller.signal.aborted) {
      return;
    }

    page.value = result.data.page;
    hasNext.value = result.data.has_next;
    serverTime.value = result.serverTime;
    items.value = append
      ? mergeUniqueById(items.value, result.data.items)
      : mergeUniqueById([], result.data.items);
  } catch (error) {
    if (
      token !== requestToken ||
      controller.signal.aborted ||
      (isApiError(error) && error.isCanceled)
    ) {
      return;
    }

    const message =
      isApiError(error) && error.message
        ? error.message
        : '네트워크 상태를 확인한 뒤 다시 시도해 주세요.';

    if (append) {
      loadMoreError.value = message;
    } else {
      errorState.value = {
        title: '나눔·중고 목록을 불러오지 못했어요',
        description: message,
      };
    }
  } finally {
    if (token === requestToken) {
      if (activeAbort === controller) {
        activeAbort = null;
      }
      loading.value = false;
      loadingMore.value = false;
    }
  }
}

async function applyFilters(nextFilters: TradeListFilters, forceReload = false) {
  const prevKey = buildTradeFilterKey(filters.value);
  const nextKey = buildTradeFilterKey(nextFilters);
  if (!forceReload && prevKey === nextKey && !errorState.value) {
    return;
  }

  tradeListCache.clear();
  filters.value = { ...nextFilters };
  searchInput.value = nextFilters.q;
  page.value = 1;
  hasNext.value = false;

  syncingRouteQuery = true;
  try {
    await router.replace({ query: serializeTradeFiltersToQuery(nextFilters) });
  } finally {
    syncingRouteQuery = false;
  }

  if (typeof window !== 'undefined') {
    window.scrollTo({ top: 0, behavior: 'auto' });
  }

  await loadPage(1, false);
}

function handleSearch(keyword: string) {
  const normalized = keyword.trim().slice(0, MAX_SEARCH_QUERY_LENGTH);
  void applyFilters({ ...filters.value, q: normalized }, true);
}

function handleClearSearch() {
  searchInput.value = '';
  if (filters.value.q !== '') {
    void applyFilters({ ...filters.value, q: '' });
  }
}

function handleSelectTradeType(tradeType: ExploreTradeType | null) {
  void applyFilters({ ...filters.value, tradeType });
}

function handleSelectSort(sort: ExploreTradeSort) {
  void applyFilters({ ...filters.value, sort });
}

function handleApplyDetailFilters(payload: TradeFilterApplyPayload) {
  selectedRegionLabel.value = payload.regionLabel;
  void applyFilters({
    ...filters.value,
    categoryId: payload.categoryId,
    regionId: payload.regionId,
    minPrice: payload.minPrice,
    maxPrice: payload.maxPrice,
    excludeCompleted: payload.excludeCompleted,
  });
}

function handleRemoveCategory() {
  void applyFilters({ ...filters.value, categoryId: null });
}

function handleRemoveRegion() {
  selectedRegionLabel.value = null;
  void applyFilters({ ...filters.value, regionId: null });
}

function handleRemovePriceRange() {
  void applyFilters({ ...filters.value, minPrice: null, maxPrice: null });
}

function handleRemoveExcludeCompleted() {
  void applyFilters({ ...filters.value, excludeCompleted: false });
}

function handleResetAllFilters() {
  selectedRegionLabel.value = null;
  void applyFilters(createDefaultTradeFilters(), true);
}

function handleLoadMore() {
  if (loading.value || loadingMore.value || !hasNext.value || errorState.value) {
    return;
  }
  void loadPage(page.value + 1, true);
}

function handleRetryInitial() {
  void loadPage(1, false);
}

function handleRetryLoadMore() {
  if (loading.value || loadingMore.value || !hasNext.value) {
    return;
  }
  void loadPage(page.value + 1, true);
}

function captureSnapshot() {
  if (loading.value || errorState.value) {
    return;
  }
  const scrollY = typeof window !== 'undefined' ? window.scrollY : 0;
  tradeListCache.save({
    filterKey: buildTradeFilterKey(filters.value),
    items: items.value,
    page: page.value,
    hasNext: hasNext.value,
    serverTime: serverTime.value,
    scrollY,
    selectedRegionLabel: selectedRegionLabel.value,
  });
}

onBeforeRouteLeave((to) => {
  if (to.name === 'trade-detail') {
    captureSnapshot();
  } else {
    tradeListCache.clear();
  }
});

watch(
  () => route.query,
  (nextQuery) => {
    if (syncingRouteQuery || route.name !== 'trades') {
      return;
    }
    const parsed = parseTradeFiltersFromQuery(nextQuery);
    if (buildTradeFilterKey(parsed) !== buildTradeFilterKey(filters.value)) {
      if (!parsed.regionId) {
        selectedRegionLabel.value = null;
      }
      filters.value = parsed;
      searchInput.value = parsed.q;
      page.value = 1;
      hasNext.value = false;
      tradeListCache.clear();
      void loadPage(1, false);
    }
  },
);

onMounted(async () => {
  void loadCategories();

  const initialFilters = parseTradeFiltersFromQuery(route.query);
  filters.value = initialFilters;
  searchInput.value = initialFilters.q;

  const filterKey = buildTradeFilterKey(initialFilters);
  const snapshot = tradeListCache.consume(filterKey);
  if (snapshot) {
    items.value = snapshot.items;
    page.value = snapshot.page;
    hasNext.value = snapshot.hasNext;
    serverTime.value = snapshot.serverTime;
    selectedRegionLabel.value = snapshot.selectedRegionLabel ?? null;
    loading.value = false;
    errorState.value = null;

    await nextTick();
    if (typeof window !== 'undefined') {
      window.scrollTo({ top: snapshot.scrollY, behavior: 'auto' });
      window.requestAnimationFrame(() => {
        window.scrollTo({ top: snapshot.scrollY, behavior: 'auto' });
      });
    }
    return;
  }

  await loadPage(1, false);
});

onBeforeUnmount(() => {
  activeAbort?.abort();
  categoriesAbort?.abort();
  intersectionObserver?.disconnect();
});
</script>

<template>
  <div class="wm-explore-list" data-testid="trade-list-page">
    <header class="wm-explore-list__header">
      <h1 class="wm-explore-list__title">우리 동네 나눔·중고</h1>
      <UiButton
        variant="solid"
        tone="brand"
        size="small"
        data-testid="trade-list-write-button"
        @click="router.push('/trades/new')"
      >
        글쓰기
      </UiButton>
    </header>

    <UiSearchField
      v-model="searchInput"
      placeholder="상품명 검색"
      aria-label="나눔·중고 검색"
      :maxlength="MAX_SEARCH_QUERY_LENGTH"
      :allow-empty-submit="true"
      :prevent-duplicate-submit="false"
      data-testid="trade-search-field"
      @search="handleSearch"
      @clear="handleClearSearch"
    />

    <div class="wm-explore-list__toolbar">
      <div
        class="wm-explore-list__chips"
        role="group"
        aria-label="거래 유형 필터"
        data-testid="trade-type-filter-bar"
      >
        <UiChip
          v-for="option in TRADE_TYPE_FILTER_OPTIONS"
          :key="option.label"
          :label="option.label"
          :value="option.key ?? 'ALL'"
          size="small"
          tone="brand"
          variant="filled"
          :selected="filters.tradeType === option.key"
          :show-checkmark="false"
          :data-trade-type-filter="option.key ?? 'ALL'"
          @click="handleSelectTradeType(option.key)"
        />
        <UiChip
          :label="
            activeDetailFilterCount > 0 ? `상세 필터 ${activeDetailFilterCount}` : '상세 필터'
          "
          size="small"
          tone="brand"
          variant="outlined"
          :selected="activeDetailFilterCount > 0"
          :show-checkmark="false"
          data-testid="trade-open-filter-sheet"
          @click="filterSheetOpen = true"
        />
      </div>

      <div class="wm-explore-list__sort-row" role="group" aria-label="정렬 기준">
        <button
          v-for="option in TRADE_SORT_OPTIONS"
          :key="option.key"
          type="button"
          class="wm-explore-list__sort-btn"
          :class="{ 'wm-explore-list__sort-btn--active': filters.sort === option.key }"
          :aria-pressed="filters.sort === option.key ? 'true' : 'false'"
          :data-trade-sort="option.key"
          @click="handleSelectSort(option.key)"
        >
          {{ option.label }}
        </button>
      </div>
    </div>

    <div
      v-if="activeDetailFilterCount > 0"
      class="wm-explore-list__active-filters"
      aria-label="적용된 상세 필터"
      data-testid="trade-active-filters"
    >
      <UiChip
        v-if="activeCategoryName"
        :label="activeCategoryName"
        size="small"
        tone="brand"
        variant="outlined"
        selected
        removable
        :show-checkmark="false"
        @remove="handleRemoveCategory"
      />
      <UiChip
        v-if="activeRegionTagLabel"
        :label="activeRegionTagLabel"
        size="small"
        tone="brand"
        variant="outlined"
        selected
        removable
        :show-checkmark="false"
        @remove="handleRemoveRegion"
      />
      <UiChip
        v-if="activePriceRangeLabel"
        :label="activePriceRangeLabel"
        size="small"
        tone="brand"
        variant="outlined"
        selected
        removable
        :show-checkmark="false"
        @remove="handleRemovePriceRange"
      />
      <UiChip
        v-if="filters.excludeCompleted"
        label="거래 완료 제외"
        size="small"
        tone="brand"
        variant="outlined"
        selected
        removable
        :show-checkmark="false"
        @remove="handleRemoveExcludeCompleted"
      />
    </div>

    <UiStateView
      v-if="loading"
      state="loading"
      title="나눔·중고 목록을 불러오는 중"
      description="우리 동네에 올라온 물품을 확인하고 있어요."
      :skeleton-count="4"
      compact
      data-testid="trade-list-loading"
    />

    <UiStateView
      v-else-if="errorState"
      state="error"
      :title="errorState.title"
      :description="errorState.description"
      action-label="다시 시도"
      compact
      data-testid="trade-list-error"
      @action="handleRetryInitial"
    />

    <UiStateView
      v-else-if="items.length === 0"
      state="empty"
      :title="
        hasAnyFilter ? '조건에 맞는 나눔·중고 글이 없어요' : '아직 등록된 나눔·중고 글이 없어요'
      "
      :description="
        hasAnyFilter
          ? '검색어나 필터 조건을 변경하거나 초기화해 보세요.'
          : '우리 동네 첫 번째 나눔·중고 물품을 기다리고 있어요.'
      "
      :action-label="hasAnyFilter ? '필터 초기화' : undefined"
      compact
      data-testid="trade-list-empty"
      @action="handleResetAllFilters"
    />

    <section v-else class="wm-explore-list__content" aria-label="나눔·중고 목록">
      <div class="wm-explore-list__items" data-testid="trade-list-items">
        <TradeListCard
          v-for="trade in items"
          :key="trade.id"
          :trade="trade"
          @open="captureSnapshot"
        />
      </div>

      <div
        v-if="loadMoreError"
        class="wm-explore-list__more-error"
        role="alert"
        data-testid="trade-load-more-error"
      >
        <p class="wm-explore-list__more-error-text">{{ loadMoreError }}</p>
        <UiButton
          variant="outlined"
          tone="neutral"
          size="small"
          data-testid="trade-load-more-retry"
          @click="handleRetryLoadMore"
        >
          다시 불러오기
        </UiButton>
      </div>

      <div v-if="hasNext" class="wm-explore-list__more">
        <div ref="sentinelRef" class="wm-explore-list__sentinel" aria-hidden="true" />
        <UiButton
          variant="outlined"
          tone="neutral"
          full-width
          :loading="loadingMore"
          loading-label="불러오는 중"
          data-testid="trade-list-load-more"
          @click="handleLoadMore"
        >
          더 보기
        </UiButton>
      </div>
    </section>

    <TradeFilterSheet
      v-model:open="filterSheetOpen"
      :filters="filters"
      :categories="categories"
      :selected-region-label="selectedRegionLabel"
      @apply="handleApplyDetailFilters"
    />
  </div>
</template>

<style scoped>
.wm-explore-list {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-explore-list__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.wm-explore-list__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-explore-list__toolbar {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-explore-list__chips {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  overflow-x: auto;
  padding-bottom: 2px;
  scrollbar-width: none;
}

.wm-explore-list__chips::-webkit-scrollbar {
  display: none;
}

.wm-explore-list__sort-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: var(--wm-space-2);
}

.wm-explore-list__sort-btn {
  flex-shrink: 0;
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-3);
  border: 0;
  background: transparent;
  font-family: var(--wm-font-sans);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 500;
  white-space: nowrap;
  color: var(--wm-color-muted);
  cursor: pointer;
  border-radius: var(--wm-radius-sm);
}

.wm-explore-list__sort-btn--active {
  color: var(--wm-color-ink);
  font-weight: 700;
}

.wm-explore-list__sort-btn:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-explore-list__active-filters {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
}

.wm-explore-list__items {
  display: flex;
  flex-direction: column;
}

.wm-explore-list__more {
  margin-top: var(--wm-space-4);
}

.wm-explore-list__sentinel {
  height: 1px;
  width: 100%;
}

.wm-explore-list__more-error {
  margin-top: var(--wm-space-3);
  padding: var(--wm-space-3);
  border: 1px solid var(--wm-color-error);
  border-radius: var(--wm-radius-sm);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-explore-list__more-error-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-error);
}
</style>
