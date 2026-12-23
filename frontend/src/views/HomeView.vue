<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { RouterLink, useRoute, useRouter } from 'vue-router';
import logoSvg from '../assets/Logo.svg';
import {
  UiButton,
  UiChip,
  UiIconButton,
  UiSearchField,
  UiStateView,
  UiTopNavigation,
} from '../components/ui';
import { fetchHome, fetchHomeCategories, fetchViewerProfile } from '../features/home/api/homeApi';
import HomeHeroBanner from '../features/home/components/HomeHeroBanner.vue';
import HomeSaleCard from '../features/home/components/HomeSaleCard.vue';
import HomeTradeCard from '../features/home/components/HomeTradeCard.vue';
import HomeUpcomingSaleCard from '../features/home/components/HomeUpcomingSaleCard.vue';
import type {
  HomeCategoryItem,
  HomeData,
  HomeTradeFilter,
  HomeViewerProfile,
} from '../features/home/types';
import {
  buildLoginRedirectPath,
  extractViewerRegionName,
  resolveProtectedPath,
} from '../features/home/utils/homeFormatters';
import { isApiError } from '../types/apiError';

const TRADE_FILTER_OPTIONS: readonly { key: HomeTradeFilter; label: string }[] = [
  { key: 'ALL', label: '전체' },
  { key: 'SHARE', label: '나눔' },
  { key: 'USED', label: '중고거래' },
];

const route = useRoute();
const router = useRouter();

const isScrolled = ref(false);
const searchQuery = ref('');
const selectedCategoryId = ref<string | null>(parseOptionalQueryString(route.query.category_id));
const selectedTradeFilter = ref<HomeTradeFilter>('ALL');

const viewer = ref<HomeViewerProfile | null>(null);
const categories = ref<HomeCategoryItem[]>([]);
const homeData = ref<HomeData | null>(null);
const serverTime = ref<string | null>(null);

const loading = ref(true);
const errorState = ref<{ title: string; description: string } | null>(null);

let homeAbort: AbortController | null = null;
let metaAbort: AbortController | null = null;

function parseOptionalQueryString(raw: unknown): string | null {
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (typeof value !== 'string') {
    return null;
  }
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : null;
}

const isAuthenticated = computed(() => viewer.value !== null);
const viewerRegionName = computed(() => extractViewerRegionName(viewer.value));
const nearbyRegionLabel = computed(() => viewerRegionName.value ?? '전체 지역');

const loginLinkTo = computed(() => buildLoginRedirectPath(route.fullPath || '/'));

const todaySales = computed(() => homeData.value?.today_sales ?? []);
const upcomingSales = computed(() => homeData.value?.upcoming_sales ?? []);
const nearbyTrades = computed(() => homeData.value?.nearby_trades ?? []);

const activeParentCategory = computed(() => {
  if (!selectedCategoryId.value) {
    return null;
  }
  return (
    categories.value.find(
      (cat) =>
        cat.id === selectedCategoryId.value ||
        (cat.children ?? []).some((child) => child.id === selectedCategoryId.value),
    ) ?? null
  );
});

const subCategories = computed(() => activeParentCategory.value?.children ?? []);

const filteredNearbyTrades = computed(() => {
  if (selectedTradeFilter.value === 'ALL') {
    return nearbyTrades.value;
  }
  return nearbyTrades.value.filter((item) => item.trade_type === selectedTradeFilter.value);
});

const isAllEmpty = computed(
  () =>
    !loading.value &&
    !errorState.value &&
    homeData.value !== null &&
    todaySales.value.length === 0 &&
    upcomingSales.value.length === 0 &&
    nearbyTrades.value.length === 0,
);

function updateScrollState() {
  if (typeof window === 'undefined') {
    return;
  }
  isScrolled.value = window.scrollY > 4;
}

async function loadHomeData() {
  homeAbort?.abort();
  homeAbort = new AbortController();
  loading.value = true;
  errorState.value = null;

  try {
    const result = await fetchHome(
      {
        categoryId: selectedCategoryId.value,
      },
      homeAbort.signal,
    );
    homeData.value = result.data;
    serverTime.value = result.serverTime;
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    homeData.value = null;
    errorState.value = {
      title: '홈 정보를 불러오지 못했어요',
      description:
        isApiError(error) && error.message
          ? error.message
          : '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
    };
  } finally {
    loading.value = false;
  }
}

async function loadViewerAndCategories() {
  metaAbort?.abort();
  metaAbort = new AbortController();
  const signal = metaAbort.signal;

  const [viewerResult, categoryResult] = await Promise.allSettled([
    fetchViewerProfile(signal),
    fetchHomeCategories(signal),
  ]);

  if (viewerResult.status === 'fulfilled') {
    viewer.value = viewerResult.value;
  } else {
    viewer.value = null;
  }

  if (categoryResult.status === 'fulfilled') {
    categories.value = categoryResult.value;
  }
}

function handleSearch(keyword: string) {
  const trimmed = keyword.trim();
  if (!trimmed) {
    return;
  }
  void router.push({ path: '/ticketing', query: { keyword: trimmed } });
}

function handleExploreTicketing() {
  void router.push('/ticketing');
}

function handleSelectCategory(categoryId: string | null) {
  if (selectedCategoryId.value === categoryId) {
    return;
  }
  selectedCategoryId.value = categoryId;
  const nextQuery = { ...route.query };
  if (categoryId) {
    nextQuery.category_id = categoryId;
  } else {
    delete nextQuery.category_id;
  }
  void router.replace({ query: nextQuery });
  void loadHomeData();
}

function handleSelectTradeFilter(filter: HomeTradeFilter) {
  selectedTradeFilter.value = filter;
}

function handleOpenMessages() {
  void router.push(resolveProtectedPath('/messages', isAuthenticated.value));
}

function handleCreateTrade() {
  void router.push(resolveProtectedPath('/trades/new', isAuthenticated.value));
}

function handleEmptyAction() {
  if (selectedCategoryId.value) {
    handleSelectCategory(null);
    return;
  }
  void router.push('/ticketing');
}

function handleRetry() {
  void loadHomeData();
  if (!viewer.value) {
    void loadViewerAndCategories();
  }
}

onMounted(() => {
  updateScrollState();
  window.addEventListener('scroll', updateScrollState, { passive: true });
  void Promise.all([loadHomeData(), loadViewerAndCategories()]);
});

onBeforeUnmount(() => {
  window.removeEventListener('scroll', updateScrollState);
  homeAbort?.abort();
  metaAbort?.abort();
});
</script>

<template>
  <div class="wm-home">
    <div class="wm-home__header-bleed">
      <UiTopNavigation align="left" :elevated="isScrolled" aria-label="홈 상단 내비게이션">
        <template #title>
          <span class="wm-home__brand" data-testid="home-brand">
            <img :src="logoSvg" alt="꼬물장터" class="wm-home__brand-logo" />
          </span>
        </template>
        <template #trailing>
          <template v-if="isAuthenticated">
            <span
              v-if="viewerRegionName"
              class="wm-home__region-pill"
              data-testid="home-member-region"
            >
              {{ viewerRegionName }}
            </span>
            <UiIconButton
              variant="ghost"
              tone="neutral"
              size="medium"
              v-bind="{ ariaLabel: '쪽지함' }"
              data-testid="home-header-messages"
              @click="handleOpenMessages"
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
          <RouterLink
            v-else
            :to="loginLinkTo"
            class="wm-home__login-link"
            data-testid="home-header-login"
          >
            로그인
          </RouterLink>
        </template>
      </UiTopNavigation>
    </div>

    <div class="wm-home__search">
      <UiSearchField
        v-model="searchQuery"
        placeholder="필요한 육아용품을 찾아보세요"
        aria-label="육아용품 검색"
        :prevent-duplicate-submit="false"
        @search="handleSearch"
      />
    </div>

    <HomeHeroBanner @explore="handleExploreTicketing" />

    <div v-if="categories.length > 0" class="wm-home__category-filter">
      <div class="wm-home__categories" role="group" aria-label="카테고리 필터">
        <UiChip
          label="전체"
          variant="filled"
          tone="brand"
          size="small"
          :show-checkmark="false"
          :selected="selectedCategoryId === null"
          data-testid="home-category-all"
          @click="handleSelectCategory(null)"
        />
        <UiChip
          v-for="category in categories"
          :key="category.id"
          :label="category.name"
          :value="category.id"
          variant="filled"
          tone="brand"
          size="small"
          :show-checkmark="false"
          :selected="activeParentCategory?.id === category.id"
          :data-testid="`home-category-${category.id}`"
          @click="handleSelectCategory(category.id)"
        />
      </div>

      <div
        v-if="activeParentCategory && subCategories.length > 0"
        class="wm-home__sub-categories"
        role="group"
        aria-label="하위 카테고리 필터"
        data-testid="home-sub-categories"
      >
        <UiChip
          :label="`${activeParentCategory.name} 전체`"
          :value="activeParentCategory.id"
          variant="outlined"
          tone="brand"
          size="xsmall"
          :show-checkmark="false"
          :selected="selectedCategoryId === activeParentCategory.id"
          :data-testid="`home-subcategory-all-${activeParentCategory.id}`"
          @click="handleSelectCategory(activeParentCategory.id)"
        />
        <UiChip
          v-for="child in subCategories"
          :key="child.id"
          :label="child.name"
          :value="child.id"
          variant="outlined"
          tone="brand"
          size="xsmall"
          :show-checkmark="false"
          :selected="selectedCategoryId === child.id"
          :data-testid="`home-category-${child.id}`"
          @click="handleSelectCategory(child.id)"
        />
      </div>
    </div>

    <UiStateView
      v-if="loading"
      state="loading"
      title="홈 화면을 불러오는 중"
      description="현재 판매 중인 티켓팅과 우리 동네 나눔·중고 소식을 준비하고 있어요."
      :skeleton-count="4"
      data-testid="home-loading"
    />

    <UiStateView
      v-else-if="errorState"
      state="error"
      :title="errorState.title"
      :description="errorState.description"
      action-label="다시 시도"
      data-testid="home-error"
      @action="handleRetry"
    />

    <UiStateView
      v-else-if="isAllEmpty"
      state="empty"
      title="아직 등록된 상품과 거래가 없어요"
      :description="
        selectedCategoryId
          ? '선택한 카테고리에 등록된 항목이 없어요. 전체 목록을 확인해 보세요.'
          : '새로운 육아용품 티켓팅과 동네 거래가 곧 올라올 예정이에요.'
      "
      :action-label="selectedCategoryId ? '전체 보기' : '티켓팅 둘러보기'"
      data-testid="home-empty"
      @action="handleEmptyAction"
    />

    <template v-else>
      <!-- 현재 판매 중인 티켓팅 -->
      <section class="wm-home__section" aria-labelledby="home-today-sales-heading">
        <div class="wm-home__section-header">
          <h2 id="home-today-sales-heading" class="wm-home__section-title">
            현재 판매 중인 티켓팅
          </h2>
          <RouterLink
            to="/ticketing?display_status=ON_SALE"
            class="wm-home__section-more"
            data-testid="home-today-sales-more"
          >
            전체보기
          </RouterLink>
        </div>

        <div v-if="todaySales.length > 0" class="wm-home__sales-grid">
          <HomeSaleCard
            v-for="sale in todaySales"
            :key="sale.id"
            :sale="sale"
            :server-time="serverTime"
          />
        </div>
        <div v-else class="wm-home__section-empty" data-testid="home-today-sales-empty">
          <p class="wm-home__section-empty-text">현재 판매 중인 티켓팅 상품이 아직 없어요.</p>
          <RouterLink to="/ticketing" class="wm-home__section-empty-link">
            전체 티켓팅 보기
          </RouterLink>
        </div>
      </section>

      <hr class="wm-home__divider" aria-hidden="true" />

      <!-- 우리 동네 나눔·중고 -->
      <section class="wm-home__section" aria-labelledby="home-nearby-trades-heading">
        <div class="wm-home__section-header">
          <h2 id="home-nearby-trades-heading" class="wm-home__section-title">
            우리 동네 나눔·중고
          </h2>
          <RouterLink to="/trades" class="wm-home__section-more" data-testid="home-trades-more">
            더보기
          </RouterLink>
        </div>

        <div class="wm-home__trade-toolbar">
          <div class="wm-home__trade-chips" role="group" aria-label="거래 유형 필터">
            <UiChip
              v-for="option in TRADE_FILTER_OPTIONS"
              :key="option.key"
              :label="option.label"
              variant="filled"
              tone="brand"
              size="small"
              :show-checkmark="false"
              :selected="selectedTradeFilter === option.key"
              :data-testid="`home-trade-filter-${option.key.toLowerCase()}`"
              @click="handleSelectTradeFilter(option.key)"
            />
          </div>
          <span class="wm-home__trade-region" data-testid="home-trade-region">
            {{ nearbyRegionLabel }}
          </span>
        </div>

        <div v-if="filteredNearbyTrades.length > 0" class="wm-home__trade-list">
          <HomeTradeCard
            v-for="trade in filteredNearbyTrades"
            :key="trade.id"
            :trade="trade"
            :server-time="serverTime"
          />
        </div>
        <div v-else class="wm-home__section-empty" data-testid="home-trades-empty">
          <p class="wm-home__section-empty-text">
            {{
              nearbyTrades.length === 0
                ? '우리 동네에 등록된 나눔·중고 물품이 아직 없어요.'
                : '선택한 유형의 동네 물품이 아직 없어요.'
            }}
          </p>
          <RouterLink to="/trades" class="wm-home__section-empty-link">나눔·중고 더보기</RouterLink>
        </div>

        <div class="wm-home__register-banner" data-testid="home-register-banner">
          <div class="wm-home__register-copy">
            <p class="wm-home__register-title">나눔·중고 물품 등록</p>
            <p class="wm-home__register-desc">사용하지 않는 육아용품을 등록하세요.</p>
          </div>
          <UiButton
            tone="brand"
            variant="solid"
            size="small"
            data-testid="home-register-cta"
            @click="handleCreateTrade"
          >
            물품 등록
          </UiButton>
        </div>
      </section>

      <!-- 판매 예정 상품 -->
      <section class="wm-home__section" aria-labelledby="home-upcoming-sales-heading">
        <div class="wm-home__section-header">
          <h2 id="home-upcoming-sales-heading" class="wm-home__section-title">판매 예정 상품</h2>
          <RouterLink
            to="/ticketing?display_status=SCHEDULED"
            class="wm-home__section-more"
            data-testid="home-upcoming-sales-more"
          >
            판매 일정
          </RouterLink>
        </div>

        <div v-if="upcomingSales.length > 0" class="wm-home__upcoming-list">
          <HomeUpcomingSaleCard v-for="sale in upcomingSales" :key="sale.id" :sale="sale" />
        </div>
        <div v-else class="wm-home__section-empty" data-testid="home-upcoming-sales-empty">
          <p class="wm-home__section-empty-text">예정된 판매 상품이 아직 없어요.</p>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.wm-home {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-home__header-bleed {
  margin: calc(var(--wm-space-4) * -1) calc(var(--wm-gutter) * -1) 0;
}

.wm-home__brand {
  display: inline-flex;
  align-items: center;
}

.wm-home__brand-logo {
  display: block;
  height: 26px;
  width: auto;
}

.wm-home__region-pill {
  display: inline-flex;
  align-items: center;
  min-height: 32px;
  padding: 0 var(--wm-space-2);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-sub);
}

.wm-home__login-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-2);
  border-radius: var(--wm-radius-sm);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-sub);
  text-decoration: none;
  transition: color var(--wm-transition-fast);
}

.wm-home__login-link:hover {
  color: var(--wm-color-ink);
}

.wm-home__login-link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-home__search {
  width: 100%;
}

.wm-home__category-filter {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-home__categories,
.wm-home__sub-categories {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  overflow-x: auto;
  padding-bottom: 2px;
  scrollbar-width: none;
}

.wm-home__categories::-webkit-scrollbar,
.wm-home__sub-categories::-webkit-scrollbar {
  display: none;
}

.wm-home__sub-categories {
  padding: var(--wm-space-2);
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-soft);
}

.wm-home__section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-home__section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-home__section-title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-home__section-more {
  display: inline-flex;
  align-items: center;
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-1);
  margin: -10px -4px -10px 0;
  border-radius: var(--wm-radius-sm);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 500;
  color: var(--wm-color-sub);
  text-decoration: none;
}

.wm-home__section-more:hover {
  color: var(--wm-color-ink);
}

.wm-home__section-more:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-home__sales-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--wm-space-3);
}

.wm-home__divider {
  border: 0;
  height: 8px;
  margin: var(--wm-space-1) calc(var(--wm-gutter) * -1);
  background-color: var(--wm-color-gray);
}

.wm-home__trade-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-home__trade-chips {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-home__trade-region {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-sub);
}

.wm-home__trade-list {
  display: flex;
  flex-direction: column;
}

.wm-home__register-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-3);
  padding: var(--wm-space-4);
  margin-top: var(--wm-space-1);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-brand-surface);
}

.wm-home__register-copy {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  min-width: 0;
}

.wm-home__register-title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-home__register-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-home__upcoming-list {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-home__section-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--wm-space-2);
  padding: var(--wm-space-5) var(--wm-space-4);
  border: 1px dashed var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  text-align: center;
}

.wm-home__section-empty-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-home__section-empty-link {
  display: inline-flex;
  align-items: center;
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-2);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-action);
  text-decoration: none;
}

.wm-home__section-empty-link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

@media (max-width: 359px) {
  .wm-home__header-bleed {
    margin: calc(var(--wm-space-4) * -1) calc(var(--wm-gutter-narrow) * -1) 0;
  }

  .wm-home__divider {
    margin-inline: calc(var(--wm-gutter-narrow) * -1);
  }
}
</style>
