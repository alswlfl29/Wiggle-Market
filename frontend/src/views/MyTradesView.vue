<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { onBeforeRouteLeave, RouterLink, useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiChip, UiStateView } from '../components/ui';
import { fetchMyProfile } from '../features/auth/api/authApi';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import { fetchMyTrades } from '../features/mypage/api/myTradeApi';
import type {
  MyTradeHistoryItem,
  TradePerspective,
  TradeReservationStatus,
} from '../features/mypage/types';
import {
  formatMyDateTime,
  getReservationStatusBadge,
  getTradeHistoryConversationPath,
  MY_TRADE_PERSPECTIVE_TABS,
  MY_TRADE_STATUS_FILTERS,
  parseMyTradesQuery,
  resolveMyTradeListError,
  type MyPageLoadErrorState,
} from '../features/mypage/utils/mypageState';
import {
  buildLoginRedirectPath,
  formatTradePrice,
  formatTradeRegion,
  getTradeTypeLabel,
  isSafeTradeImageUrl,
} from '../features/trade/utils/tradeDetailState';
import {
  clearListScrollPosition,
  consumeListScrollPosition,
  restoreWindowScroll,
  saveListScrollPosition,
} from '../lib/navigation';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();
const { setAuthenticatedMember, clearAuthSession } = useAuthSession();

const initialQuery = parseMyTradesQuery(route.query);
const perspective = ref<TradePerspective>(initialQuery.perspective);
const selectedStatus = ref<'' | TradeReservationStatus>(initialQuery.status);

const items = ref<MyTradeHistoryItem[]>([]);
const page = ref(1);
const hasNext = ref(false);
const loading = ref(true);
const loadingMore = ref(false);
const loadError = ref<MyPageLoadErrorState | null>(null);
const loadMoreError = ref<string | null>(null);
const isAuthorizedMember = ref(false);

let activeController: AbortController | null = null;

const hasStatusFilter = computed(() => selectedStatus.value !== '');

function syncRouteQuery() {
  const nextQuery: Record<string, string> = {
    perspective: perspective.value,
  };
  if (selectedStatus.value) {
    nextQuery.status = selectedStatus.value;
  }
  const current = parseMyTradesQuery(route.query);
  const hasPerspectiveParam = typeof route.query.perspective === 'string';
  if (
    hasPerspectiveParam &&
    current.perspective === perspective.value &&
    current.status === selectedStatus.value
  ) {
    return;
  }
  void router.replace({ path: '/my/trades', query: nextQuery });
}

async function fetchTradesPage(targetPage: number, append: boolean, signal: AbortSignal) {
  const result = await fetchMyTrades(
    {
      perspective: perspective.value,
      status: selectedStatus.value || undefined,
      page: targetPage,
      size: 20,
    },
    signal,
  );
  if (signal.aborted) {
    return;
  }
  items.value = append ? [...items.value, ...result.items] : result.items;
  page.value = result.page;
  hasNext.value = result.has_next;
}

async function loadInitial() {
  activeController?.abort();
  const controller = new AbortController();
  activeController = controller;

  loading.value = true;
  loadError.value = null;
  loadMoreError.value = null;

  try {
    const profile = await fetchMyProfile(controller.signal);
    if (controller.signal.aborted) {
      return;
    }
    setAuthenticatedMember(profile);

    if (profile.role !== 'MEMBER') {
      isAuthorizedMember.value = false;
      items.value = [];
      hasNext.value = false;
      loadError.value = {
        kind: 'forbidden',
        title: '일반 회원 전용 메뉴예요',
        description: '나의 거래 이력은 일반 회원 계정에서만 조회할 수 있어요.',
      };
      return;
    }

    isAuthorizedMember.value = true;
    await fetchTradesPage(1, false, controller.signal);
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    const resolved = resolveMyTradeListError(error, '나의 거래');
    if (resolved.kind === 'unauthenticated') {
      clearAuthSession();
      isAuthorizedMember.value = false;
    }
    items.value = [];
    hasNext.value = false;
    loadError.value = resolved;
  } finally {
    if (!controller.signal.aborted) {
      loading.value = false;
    }
  }
}

async function reloadList() {
  if (!isAuthorizedMember.value) {
    await loadInitial();
    return;
  }
  activeController?.abort();
  const controller = new AbortController();
  activeController = controller;

  loading.value = true;
  loadError.value = null;
  loadMoreError.value = null;

  try {
    await fetchTradesPage(1, false, controller.signal);
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    const resolved = resolveMyTradeListError(error, '나의 거래');
    if (resolved.kind === 'unauthenticated') {
      clearAuthSession();
      isAuthorizedMember.value = false;
    }
    items.value = [];
    hasNext.value = false;
    loadError.value = resolved;
  } finally {
    if (!controller.signal.aborted) {
      loading.value = false;
    }
  }
}

async function loadMore() {
  if (loadingMore.value || !hasNext.value || !isAuthorizedMember.value) {
    return;
  }
  const controller = new AbortController();
  activeController = controller;
  loadingMore.value = true;
  loadMoreError.value = null;

  try {
    await fetchTradesPage(page.value + 1, true, controller.signal);
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    const resolved = resolveMyTradeListError(error, '나의 거래');
    if (resolved.kind === 'unauthenticated') {
      clearAuthSession();
      isAuthorizedMember.value = false;
      loadError.value = resolved;
      return;
    }
    loadMoreError.value = resolved.description;
  } finally {
    if (!controller.signal.aborted) {
      loadingMore.value = false;
    }
  }
}

function selectPerspective(nextPerspective: TradePerspective) {
  if (perspective.value === nextPerspective) {
    return;
  }
  perspective.value = nextPerspective;
  syncRouteQuery();
  void reloadList();
}

function selectStatus(nextStatus: '' | TradeReservationStatus) {
  if (selectedStatus.value === nextStatus) {
    return;
  }
  selectedStatus.value = nextStatus;
  syncRouteQuery();
  void reloadList();
}

function resetStatusFilter() {
  selectedStatus.value = '';
  syncRouteQuery();
  void reloadList();
}

function goToLogin() {
  void router.push(buildLoginRedirectPath(route.fullPath || '/my/trades'));
}

function goToMyPage() {
  void router.push('/my');
}

function goToEmptyAction() {
  if (hasStatusFilter.value) {
    resetStatusFilter();
    return;
  }
  if (perspective.value === 'AUTHOR') {
    void router.push('/my/posts');
    return;
  }
  void router.push('/trades');
}

function getSafePostThumbnail(item: MyTradeHistoryItem): string | null {
  if (item.post.deleted) {
    return null;
  }
  const url = item.post.representative_image?.content_url;
  return isSafeTradeImageUrl(url) ? url!.trim() : null;
}

watch(
  () => route.query,
  (nextQuery) => {
    const parsed = parseMyTradesQuery(nextQuery);
    if (parsed.perspective !== perspective.value || parsed.status !== selectedStatus.value) {
      perspective.value = parsed.perspective;
      selectedStatus.value = parsed.status;
      if (isAuthorizedMember.value) {
        void reloadList();
      }
    }
  },
);

onBeforeRouteLeave((to) => {
  if (to.name === 'trade-detail' || to.name === 'message-detail') {
    saveListScrollPosition(route.fullPath);
  } else {
    clearListScrollPosition(route.fullPath);
  }
});

onMounted(async () => {
  const savedScrollY = consumeListScrollPosition(route.fullPath);
  await loadInitial();
  if (savedScrollY !== null && !loadError.value) {
    await nextTick();
    restoreWindowScroll(savedScrollY);
  }
});

onBeforeUnmount(() => {
  activeController?.abort();
});
</script>

<template>
  <div class="wm-my-trades" data-testid="my-trades-view">
    <template v-if="isAuthorizedMember || (!loading && !loadError)">
      <section class="wm-my-trades__controls" aria-label="거래 이력 필터">
        <div class="wm-my-trades__tabs" role="tablist" aria-label="거래 기준 선택">
          <button
            v-for="tab in MY_TRADE_PERSPECTIVE_TABS"
            :key="tab.value"
            type="button"
            role="tab"
            :aria-selected="perspective === tab.value"
            :class="[
              'wm-my-trades__tab',
              { 'wm-my-trades__tab--active': perspective === tab.value },
            ]"
            :data-testid="`my-trades-tab-${tab.value}`"
            @click="selectPerspective(tab.value)"
          >
            {{ tab.label }}
          </button>
        </div>

        <div class="wm-my-trades__chips" role="group" aria-label="예약 상태 필터">
          <UiChip
            v-for="filter in MY_TRADE_STATUS_FILTERS"
            :key="filter.value || 'ALL'"
            :label="filter.label"
            :selected="selectedStatus === filter.value"
            tone="brand"
            size="small"
            :data-testid="`my-trades-status-${filter.value || 'ALL'}`"
            @click="selectStatus(filter.value)"
          />
        </div>
      </section>
    </template>

    <UiStateView
      v-if="loading"
      state="loading"
      title="거래 이력을 불러오고 있어요"
      :skeleton-count="3"
    />

    <UiStateView
      v-else-if="loadError && loadError.kind === 'unauthenticated'"
      state="empty"
      :title="loadError.title"
      :description="loadError.description"
      action-label="로그인하기"
      action-tone="brand"
      data-testid="my-trades-unauthenticated"
      @action="goToLogin"
    />

    <UiStateView
      v-else-if="loadError && loadError.kind === 'forbidden'"
      state="forbidden"
      :title="loadError.title"
      :description="loadError.description"
      action-label="마이페이지로 돌아가기"
      action-tone="brand"
      data-testid="my-trades-forbidden"
      @action="goToMyPage"
    />

    <UiStateView
      v-else-if="loadError"
      state="error"
      :title="loadError.title"
      :description="loadError.description"
      action-label="다시 시도"
      action-tone="brand"
      data-testid="my-trades-error"
      @action="reloadList"
    />

    <UiStateView
      v-else-if="items.length === 0"
      state="empty"
      :title="
        hasStatusFilter
          ? '조건에 맞는 거래 이력이 없어요'
          : perspective === 'AUTHOR'
            ? '확정한 거래 이력이 없어요'
            : '예약한 거래 이력이 없어요'
      "
      :description="
        hasStatusFilter
          ? '다른 예약 상태를 선택하거나 필터를 초기화해 보세요.'
          : perspective === 'AUTHOR'
            ? '내 게시글에서 쪽지로 약속을 확정하면 이력이 여기에 쌓여요.'
            : '나눔·중고 게시글에서 쪽지로 거래를 확정하면 이력이 표시돼요.'
      "
      :action-label="
        hasStatusFilter
          ? '필터 초기화'
          : perspective === 'AUTHOR'
            ? '내 게시글 보기'
            : '나눔·중고 둘러보기'
      "
      action-tone="brand"
      data-testid="my-trades-empty"
      @action="goToEmptyAction"
    />

    <template v-else>
      <ul class="wm-my-trades__list" data-testid="my-trades-list">
        <li
          v-for="item in items"
          :key="item.reservation.id"
          class="wm-my-trades__card"
          :class="{ 'wm-my-trades__card--deleted': item.post.deleted }"
          data-testid="my-trade-card"
          :data-reservation-id="item.reservation.id"
        >
          <div class="wm-my-trades__card-top">
            <div v-if="!item.post.deleted" class="wm-my-trades__thumb" aria-hidden="true">
              <img
                v-if="getSafePostThumbnail(item)"
                :src="getSafePostThumbnail(item)!"
                :alt="item.post.title"
                class="wm-my-trades__thumb-img"
              />
              <span v-else class="wm-my-trades__thumb-placeholder">사진 없음</span>
            </div>

            <div class="wm-my-trades__card-body">
              <div class="wm-my-trades__badges">
                <UiBadge
                  :label="getReservationStatusBadge(item.reservation.status).label"
                  :tone="getReservationStatusBadge(item.reservation.status).tone"
                  :variant="getReservationStatusBadge(item.reservation.status).variant"
                  size="small"
                  data-testid="my-trade-reservation-status"
                />
                <UiBadge
                  v-if="item.post.deleted"
                  label="삭제된 게시글"
                  tone="neutral"
                  variant="outlined"
                  size="small"
                  data-testid="my-trade-deleted-badge"
                />
                <UiBadge
                  v-else
                  :label="getTradeTypeLabel(item.post.trade_type)"
                  tone="neutral"
                  variant="soft"
                  size="small"
                />
              </div>

              <h3 class="wm-my-trades__title">{{ item.post.title }}</h3>
              <p class="wm-my-trades__price">
                {{ formatTradePrice(item.post.trade_type, item.post.price) }}
              </p>

              <p
                v-if="item.post.deleted"
                class="wm-my-trades__deleted-notice"
                data-testid="my-trade-deleted-notice"
              >
                삭제된 게시글이에요. 본문은 볼 수 없지만 참여했던 거래 이력은 유지돼요.
              </p>
              <p v-else class="wm-my-trades__region">
                {{ formatTradeRegion(item.post.region) }}
              </p>
            </div>
          </div>

          <dl class="wm-my-trades__history-meta">
            <div class="wm-my-trades__meta-row">
              <dt>거래 구분</dt>
              <dd v-if="item.perspective === 'AUTHOR'" data-testid="my-trade-partner-info">
                확정 상대: {{ item.reservation.reserved_member.nickname }}
              </dd>
              <dd v-else data-testid="my-trade-partner-info">내가 예약한 거래</dd>
            </div>
            <div class="wm-my-trades__meta-row">
              <dt>예약 확정</dt>
              <dd>{{ formatMyDateTime(item.reservation.created_at) }}</dd>
            </div>
            <div
              v-if="item.reservation.status === 'CANCELLED' && item.reservation.ended_at"
              class="wm-my-trades__meta-row"
            >
              <dt>예약 취소</dt>
              <dd>{{ formatMyDateTime(item.reservation.ended_at) }}</dd>
            </div>
            <div
              v-else-if="item.reservation.status === 'COMPLETED' && item.reservation.ended_at"
              class="wm-my-trades__meta-row"
            >
              <dt>거래 완료</dt>
              <dd>{{ formatMyDateTime(item.reservation.ended_at) }}</dd>
            </div>
          </dl>

          <div class="wm-my-trades__actions">
            <RouterLink
              v-if="!item.post.deleted"
              :to="`/trades/${encodeURIComponent(item.post.id)}`"
              class="wm-my-trades__action-link"
              data-testid="my-trade-detail-link"
            >
              상세 보기
            </RouterLink>
            <RouterLink
              :to="getTradeHistoryConversationPath(item)"
              class="wm-my-trades__action-link wm-my-trades__action-link--primary"
              data-testid="my-trade-message-link"
            >
              대화 보기
            </RouterLink>
          </div>
        </li>
      </ul>

      <div v-if="loadMoreError" class="wm-my-trades__more-error" role="alert">
        <p>{{ loadMoreError }}</p>
        <UiButton variant="outlined" tone="neutral" size="small" @click="loadMore">
          다시 시도
        </UiButton>
      </div>

      <div v-if="hasNext" class="wm-my-trades__more">
        <UiButton
          variant="outlined"
          tone="neutral"
          size="medium"
          full-width
          :loading="loadingMore"
          data-testid="my-trades-load-more"
          @click="loadMore"
        >
          더 보기
        </UiButton>
      </div>
    </template>
  </div>
</template>

<style scoped>
.wm-my-trades {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.wm-my-trades__controls {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.wm-my-trades__tabs {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  border-radius: 10px;
  padding: 4px;
  background-color: #f5f5f5;
  gap: 4px;
}

.wm-my-trades__tab {
  min-height: 44px;
  border: 0;
  border-radius: 8px;
  background-color: transparent;
  color: #616161;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

.wm-my-trades__tab--active {
  background-color: #ffffff;
  color: #222222;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.06);
}

.wm-my-trades__tab:focus-visible {
  outline: 2px solid #067dfd;
  outline-offset: 2px;
}

.wm-my-trades__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.wm-my-trades__list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.wm-my-trades__card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
  border-radius: 12px;
  border: 1px solid #eeeeee;
  background-color: #ffffff;
}

.wm-my-trades__card--deleted {
  background-color: #fafafa;
}

.wm-my-trades__card-top {
  display: flex;
  gap: 12px;
}

.wm-my-trades__thumb {
  flex-shrink: 0;
  width: 72px;
  height: 72px;
  border-radius: 10px;
  background-color: #f5f5f5;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
}

.wm-my-trades__thumb-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.wm-my-trades__thumb-placeholder {
  font-size: 11px;
  color: #9e9e9e;
}

.wm-my-trades__card-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-my-trades__badges {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.wm-my-trades__title {
  margin: 0;
  font-size: 15px;
  line-height: 22px;
  font-weight: 600;
  color: #222222;
  word-break: break-word;
}

.wm-my-trades__price {
  margin: 0;
  font-size: 15px;
  line-height: 22px;
  font-weight: 700;
  color: #222222;
}

.wm-my-trades__region {
  margin: 0;
  font-size: 12px;
  line-height: 18px;
  color: #616161;
}

.wm-my-trades__deleted-notice {
  margin: 2px 0 0;
  font-size: 12px;
  line-height: 18px;
  color: #616161;
}

.wm-my-trades__history-meta {
  margin: 0;
  padding-top: 10px;
  border-top: 1px solid #eeeeee;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-my-trades__meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 12px;
  line-height: 18px;
}

.wm-my-trades__meta-row dt {
  color: #9e9e9e;
}

.wm-my-trades__meta-row dd {
  margin: 0;
  color: #616161;
  text-align: right;
}

.wm-my-trades__actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  padding-top: 4px;
}

.wm-my-trades__action-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 36px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid #eeeeee;
  background-color: #ffffff;
  color: #222222;
  font-size: 13px;
  font-weight: 600;
  text-decoration: none;
}

.wm-my-trades__action-link--primary {
  border-color: #ffb16e;
  background-color: #fff5b8;
  color: #222222;
}

.wm-my-trades__action-link:focus-visible {
  outline: 2px solid #067dfd;
  outline-offset: 2px;
}

.wm-my-trades__more-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid #ef2b2a;
  background-color: #fff5f5;
  color: #222222;
  font-size: 13px;
}

.wm-my-trades__more-error p {
  margin: 0;
}

.wm-my-trades__more {
  padding-top: 4px;
}
</style>
