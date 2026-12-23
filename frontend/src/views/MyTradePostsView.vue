<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { onBeforeRouteLeave, RouterLink, useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiChip, UiSearchField, UiStateView } from '../components/ui';
import { fetchMyProfile } from '../features/auth/api/authApi';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import { fetchMyTradePosts } from '../features/mypage/api/myTradeApi';
import {
  getMyPostConversationPath,
  MY_POST_STATUS_FILTERS,
  parseMyPostsQuery,
  resolveMyTradeListError,
  type MyPageLoadErrorState,
} from '../features/mypage/utils/mypageState';
import type { MyTradePostItem, TradeStatus } from '../features/trade/types';
import {
  buildLoginRedirectPath,
  formatTradePrice,
  formatTradeRegion,
  formatTradeTimestamp,
  getTradeStatusBadge,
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

const initialQuery = parseMyPostsQuery(route.query);
const selectedStatus = ref<'' | TradeStatus>(initialQuery.status);
const searchInput = ref(initialQuery.q);
const appliedSearch = ref(initialQuery.q);

const items = ref<MyTradePostItem[]>([]);
const page = ref(1);
const hasNext = ref(false);
const loading = ref(true);
const loadingMore = ref(false);
const loadError = ref<MyPageLoadErrorState | null>(null);
const loadMoreError = ref<string | null>(null);
const isAuthorizedMember = ref(false);

let activeController: AbortController | null = null;

const hasActiveFilters = computed(
  () => selectedStatus.value !== '' || appliedSearch.value.trim().length > 0,
);

function syncRouteQuery() {
  const nextQuery: Record<string, string> = {};
  if (selectedStatus.value) {
    nextQuery.status = selectedStatus.value;
  }
  const trimmedQ = appliedSearch.value.trim();
  if (trimmedQ) {
    nextQuery.q = trimmedQ;
  }
  const current = parseMyPostsQuery(route.query);
  if (current.status === selectedStatus.value && current.q === trimmedQ) {
    return;
  }
  void router.replace({ path: '/my/posts', query: nextQuery });
}

async function fetchPostsPage(targetPage: number, append: boolean, signal: AbortSignal) {
  const result = await fetchMyTradePosts(
    {
      status: selectedStatus.value || undefined,
      q: appliedSearch.value.trim() || undefined,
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
        description: '내 게시글은 일반 회원 계정에서만 조회할 수 있어요.',
      };
      return;
    }

    isAuthorizedMember.value = true;
    await fetchPostsPage(1, false, controller.signal);
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    const resolved = resolveMyTradeListError(error, '내 게시글');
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
    await fetchPostsPage(1, false, controller.signal);
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    const resolved = resolveMyTradeListError(error, '내 게시글');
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
    await fetchPostsPage(page.value + 1, true, controller.signal);
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    const resolved = resolveMyTradeListError(error, '내 게시글');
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

function selectStatus(nextStatus: '' | TradeStatus) {
  if (selectedStatus.value === nextStatus) {
    return;
  }
  selectedStatus.value = nextStatus;
  syncRouteQuery();
  void reloadList();
}

function submitSearch() {
  const normalized = searchInput.value.trim().slice(0, 100);
  searchInput.value = normalized;
  appliedSearch.value = normalized;
  syncRouteQuery();
  void reloadList();
}

function resetFilters() {
  selectedStatus.value = '';
  searchInput.value = '';
  appliedSearch.value = '';
  syncRouteQuery();
  void reloadList();
}

function goToLogin() {
  void router.push(buildLoginRedirectPath(route.fullPath || '/my/posts'));
}

function goToMyPage() {
  void router.push('/my');
}

function goToWriteTrade() {
  void router.push('/trades/new');
}

function getThumbnailUrl(item: MyTradePostItem): string | null {
  const url = item.representative_image?.content_url;
  return isSafeTradeImageUrl(url) ? url!.trim() : null;
}

watch(
  () => route.query,
  (nextQuery) => {
    const parsed = parseMyPostsQuery(nextQuery);
    if (parsed.status !== selectedStatus.value || parsed.q !== appliedSearch.value) {
      selectedStatus.value = parsed.status;
      searchInput.value = parsed.q;
      appliedSearch.value = parsed.q;
      if (isAuthorizedMember.value) {
        void reloadList();
      }
    }
  },
);

onBeforeRouteLeave((to) => {
  if (to.name === 'trade-detail' || to.name === 'trade-edit' || to.name === 'message-detail') {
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
  <div class="wm-my-posts" data-testid="my-posts-view">
    <template v-if="isAuthorizedMember || (!loading && !loadError)">
      <section class="wm-my-posts__controls" aria-label="내 게시글 필터">
        <form class="wm-my-posts__search-form" @submit.prevent="submitSearch">
          <UiSearchField
            v-model="searchInput"
            placeholder="내 게시글 제목으로 검색"
            aria-label="내 게시글 검색"
            :maxlength="100"
            data-testid="my-posts-search-input"
            @clear="submitSearch"
          />
          <UiButton type="submit" variant="outlined" tone="neutral" size="small">검색</UiButton>
        </form>

        <div class="wm-my-posts__chips" role="group" aria-label="게시글 상태 필터">
          <UiChip
            v-for="filter in MY_POST_STATUS_FILTERS"
            :key="filter.value || 'ALL'"
            :label="filter.label"
            :selected="selectedStatus === filter.value"
            tone="brand"
            size="small"
            :data-testid="`my-posts-status-${filter.value || 'ALL'}`"
            @click="selectStatus(filter.value)"
          />
        </div>
      </section>
    </template>

    <UiStateView
      v-if="loading"
      state="loading"
      title="내 게시글을 불러오고 있어요"
      :skeleton-count="3"
    />

    <UiStateView
      v-else-if="loadError && loadError.kind === 'unauthenticated'"
      state="empty"
      :title="loadError.title"
      :description="loadError.description"
      action-label="로그인하기"
      action-tone="brand"
      data-testid="my-posts-unauthenticated"
      @action="goToLogin"
    />

    <UiStateView
      v-else-if="loadError && loadError.kind === 'forbidden'"
      state="forbidden"
      :title="loadError.title"
      :description="loadError.description"
      action-label="마이페이지로 돌아가기"
      action-tone="brand"
      data-testid="my-posts-forbidden"
      @action="goToMyPage"
    />

    <UiStateView
      v-else-if="loadError"
      state="error"
      :title="loadError.title"
      :description="loadError.description"
      action-label="다시 시도"
      action-tone="brand"
      data-testid="my-posts-error"
      @action="reloadList"
    />

    <UiStateView
      v-else-if="items.length === 0"
      state="empty"
      :title="hasActiveFilters ? '조건에 맞는 게시글이 없어요' : '등록한 판매·나눔 글이 없어요'"
      :description="
        hasActiveFilters
          ? '검색어나 상태 필터를 바꾸어 다시 확인해 보세요.'
          : '우리 동네 이웃과 나눌 육아용품을 등록해 보세요.'
      "
      :action-label="hasActiveFilters ? '필터 초기화' : '글 작성하기'"
      action-tone="brand"
      data-testid="my-posts-empty"
      @action="hasActiveFilters ? resetFilters() : goToWriteTrade()"
    />

    <template v-else>
      <ul class="wm-my-posts__list" data-testid="my-posts-list">
        <li
          v-for="item in items"
          :key="item.id"
          class="wm-my-posts__card"
          data-testid="my-post-card"
        >
          <div class="wm-my-posts__card-top">
            <div class="wm-my-posts__thumb" aria-hidden="true">
              <img
                v-if="getThumbnailUrl(item)"
                :src="getThumbnailUrl(item)!"
                :alt="item.title"
                class="wm-my-posts__thumb-img"
              />
              <span v-else class="wm-my-posts__thumb-placeholder">사진 없음</span>
            </div>

            <div class="wm-my-posts__card-body">
              <div class="wm-my-posts__badges">
                <UiBadge
                  :label="getTradeStatusBadge(item.status).label"
                  :tone="getTradeStatusBadge(item.status).tone"
                  :variant="getTradeStatusBadge(item.status).variant"
                  size="small"
                />
                <UiBadge
                  :label="getTradeTypeLabel(item.trade_type)"
                  tone="neutral"
                  variant="soft"
                  size="small"
                />
              </div>

              <h3 class="wm-my-posts__title">{{ item.title }}</h3>
              <p class="wm-my-posts__price">{{ formatTradePrice(item.trade_type, item.price) }}</p>
              <p class="wm-my-posts__meta">
                <span>{{ formatTradeRegion(item.region) }}</span>
                <span aria-hidden="true">·</span>
                <span>{{ formatTradeTimestamp(item.created_at) }}</span>
              </p>
            </div>
          </div>

          <div class="wm-my-posts__card-footer">
            <div class="wm-my-posts__chat-summary">
              <span>대화 {{ item.conversation_count ?? 0 }}건</span>
              <UiBadge
                v-if="(item.new_message_count ?? 0) > 0"
                :label="`새 쪽지 ${item.new_message_count}`"
                tone="error"
                variant="soft"
                size="small"
                data-testid="my-post-new-message-badge"
              />
            </div>

            <div class="wm-my-posts__actions">
              <RouterLink
                :to="`/trades/${encodeURIComponent(item.id)}`"
                class="wm-my-posts__action-link"
                data-testid="my-post-detail-link"
              >
                상세 보기
              </RouterLink>
              <RouterLink
                :to="getMyPostConversationPath(item.id)"
                class="wm-my-posts__action-link wm-my-posts__action-link--primary"
                data-testid="my-post-message-link"
              >
                대화 보기
              </RouterLink>
            </div>
          </div>
        </li>
      </ul>

      <div v-if="loadMoreError" class="wm-my-posts__more-error" role="alert">
        <p>{{ loadMoreError }}</p>
        <UiButton variant="outlined" tone="neutral" size="small" @click="loadMore">
          다시 시도
        </UiButton>
      </div>

      <div v-if="hasNext" class="wm-my-posts__more">
        <UiButton
          variant="outlined"
          tone="neutral"
          size="medium"
          full-width
          :loading="loadingMore"
          data-testid="my-posts-load-more"
          @click="loadMore"
        >
          더 보기
        </UiButton>
      </div>
    </template>
  </div>
</template>

<style scoped>
.wm-my-posts {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.wm-my-posts__controls {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.wm-my-posts__search-form {
  display: flex;
  align-items: center;
  gap: 8px;
}

.wm-my-posts__search-form > :first-child {
  flex: 1;
}

.wm-my-posts__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.wm-my-posts__list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.wm-my-posts__card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
  border-radius: 12px;
  border: 1px solid #eeeeee;
  background-color: #ffffff;
}

.wm-my-posts__card-top {
  display: flex;
  gap: 12px;
}

.wm-my-posts__thumb {
  flex-shrink: 0;
  width: 76px;
  height: 76px;
  border-radius: 10px;
  background-color: #f5f5f5;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
}

.wm-my-posts__thumb-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.wm-my-posts__thumb-placeholder {
  font-size: 11px;
  color: #9e9e9e;
}

.wm-my-posts__card-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-my-posts__badges {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.wm-my-posts__title {
  margin: 0;
  font-size: 15px;
  line-height: 22px;
  font-weight: 600;
  color: #222222;
  word-break: break-word;
}

.wm-my-posts__price {
  margin: 0;
  font-size: 15px;
  line-height: 22px;
  font-weight: 700;
  color: #222222;
}

.wm-my-posts__meta {
  margin: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 12px;
  line-height: 18px;
  color: #616161;
}

.wm-my-posts__card-footer {
  padding-top: 12px;
  border-top: 1px solid #eeeeee;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.wm-my-posts__chat-summary {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  line-height: 18px;
  color: #616161;
}

.wm-my-posts__actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.wm-my-posts__action-link {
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

.wm-my-posts__action-link--primary {
  border-color: #ffb16e;
  background-color: #fff5b8;
  color: #222222;
}

.wm-my-posts__action-link:focus-visible {
  outline: 2px solid #067dfd;
  outline-offset: 2px;
}

.wm-my-posts__more-error {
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

.wm-my-posts__more-error p {
  margin: 0;
}

.wm-my-posts__more {
  padding-top: 4px;
}
</style>
