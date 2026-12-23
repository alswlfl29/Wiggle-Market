<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter, type LocationQueryRaw } from 'vue-router';
import { UiBadge, UiButton, UiIconButton, UiSearchField, UiStateView } from '../components/ui';
import { fetchMyProfile } from '../features/auth/api/authApi';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import {
  fetchConversationDetail,
  fetchMyConversations,
  fetchMyTradePosts,
} from '../features/messages/api/messageListApi';
import MessageConversationCard from '../features/messages/components/MessageConversationCard.vue';
import MessagePostCard from '../features/messages/components/MessagePostCard.vue';
import type {
  ConversationPerspective,
  ConversationPostSummary,
  ConversationSummary,
  MessageListErrorState,
  MyTradePostItem,
  ReservationScopeMap,
} from '../features/messages/types';
import {
  clearMessagesScrollPositions,
  formatMessageTradePrice,
  normalizePerspective,
  normalizePositiveId,
  normalizeSearchQuery,
  readMessagesScrollPosition,
  resolveMessageListError,
  saveMessagesScrollPosition,
  sortConversationsWithReservationPriority,
} from '../features/messages/utils/messageListState';
import {
  buildLoginRedirectPath,
  getTradeStatusBadge,
  isSafeTradeImageUrl,
} from '../features/trade/utils/tradeDetailState';
import { isApiError } from '../types/apiError';

const PAGE_SIZE = 20;
const MAX_RESERVATION_DETAIL_LOOKUPS = 10;

const route = useRoute();
const router = useRouter();
const { currentMember, logoutVersion, setAuthenticatedMember, clearAuthSession } = useAuthSession();

const isAuthChecking = ref(true);
const authError = ref<MessageListErrorState | null>(null);

const isLoading = ref(false);
const isLoadingMore = ref(false);
const isRefreshing = ref(false);
const listError = ref<MessageListErrorState | null>(null);
const loadMoreError = ref<string | null>(null);

const myPosts = ref<MyTradePostItem[]>([]);
const conversations = ref<ConversationSummary[]>([]);
const reservationScopes = ref<ReservationScopeMap>({});
const page = ref(1);
const hasNext = ref(false);

const selectedPostCache = ref<Record<string, ConversationPostSummary>>({});
const searchInput = ref('');
const hasTopNavTrailingTarget = ref(false);

let authController: AbortController | null = null;
let listController: AbortController | null = null;
let detailController: AbortController | null = null;
let activeRequestToken = 0;

const perspective = computed<ConversationPerspective>(() =>
  normalizePerspective(route.query.perspective),
);

const rawPostId = computed<string | null>(() => {
  const raw = Array.isArray(route.query.post_id) ? route.query.post_id[0] : route.query.post_id;
  if (typeof raw !== 'string') {
    return null;
  }
  const trimmed = raw.trim();
  return trimmed.length > 0 ? trimmed : null;
});

const selectedPostId = computed<string | null>(() => {
  if (perspective.value !== 'AUTHOR') {
    return null;
  }
  return normalizePositiveId(rawPostId.value);
});

const hasInvalidPostId = computed<boolean>(
  () => perspective.value === 'AUTHOR' && rawPostId.value !== null && selectedPostId.value === null,
);

const activeQuery = computed<string>(() => normalizeSearchQuery(route.query.q));

const viewMode = computed<'author-posts' | 'author-post-conversations' | 'requester-conversations'>(
  () => {
    if (perspective.value === 'REQUESTER') {
      return 'requester-conversations';
    }
    if (rawPostId.value !== null) {
      return 'author-post-conversations';
    }
    return 'author-posts';
  },
);

const sortedConversations = computed(() =>
  sortConversationsWithReservationPriority(conversations.value, reservationScopes.value),
);

const selectedPostSummary = computed<ConversationPostSummary | null>(() => {
  if (!selectedPostId.value) {
    return null;
  }
  const fromConversation = conversations.value[0]?.post;
  if (fromConversation && fromConversation.id === selectedPostId.value) {
    return fromConversation;
  }
  return selectedPostCache.value[selectedPostId.value] ?? null;
});

const selectedPostThumbnail = computed(() => {
  const url = selectedPostSummary.value?.representative_image?.content_url;
  return isSafeTradeImageUrl(url) ? url : null;
});

const selectedPostStatusBadge = computed(() =>
  selectedPostSummary.value ? getTradeStatusBadge(selectedPostSummary.value.status) : null,
);

const selectedPostPriceLabel = computed(() =>
  selectedPostSummary.value
    ? formatMessageTradePrice(selectedPostSummary.value.trade_type, selectedPostSummary.value.price)
    : null,
);

const searchPlaceholder = computed(() =>
  viewMode.value === 'author-posts' ? '내 판매글 검색' : '대화 검색',
);

const sectionSubtitle = computed(() => {
  if (viewMode.value === 'author-posts') {
    return '게시글을 선택해 대화를 확인해요';
  }
  if (viewMode.value === 'requester-conversations') {
    return '관심 물품의 대화를 이어가요';
  }
  return '이 게시글에 도착한 대화를 확인해요';
});

function abortAllRequests() {
  authController?.abort();
  authController = null;
  listController?.abort();
  listController = null;
  detailController?.abort();
  detailController = null;
}

function resetPrivateData() {
  myPosts.value = [];
  conversations.value = [];
  reservationScopes.value = {};
  selectedPostCache.value = {};
  page.value = 1;
  hasNext.value = false;
  listError.value = null;
  loadMoreError.value = null;
}

function restoreScrollIfSaved() {
  const savedY = readMessagesScrollPosition(route.fullPath);
  if (savedY !== null && typeof window !== 'undefined') {
    void nextTick(() => {
      window.scrollTo({ top: savedY, behavior: 'auto' });
    });
  }
}

async function resolveReservationScopes(
  targetItems: ConversationSummary[],
  token: number,
  mode: 'author-post-conversations' | 'requester-conversations',
) {
  detailController?.abort();
  const controller = new AbortController();
  detailController = controller;

  const reservedItems = targetItems.filter(
    (item) => item.post.status === 'RESERVED' && !reservationScopes.value[item.id],
  );
  if (reservedItems.length === 0) {
    return;
  }

  // E01L에서는 서버가 활성 예약 상대를 최우선 정렬하므로 첫 항목 포함 소수만 조회, E01B는 현재 페이지 내 예약 항목 조회
  const targets =
    mode === 'author-post-conversations'
      ? reservedItems.slice(0, Math.min(3, MAX_RESERVATION_DETAIL_LOOKUPS))
      : reservedItems.slice(0, MAX_RESERVATION_DETAIL_LOOKUPS);

  const results = await Promise.allSettled(
    targets.map((item) => fetchConversationDetail(item.id, controller.signal)),
  );

  if (token !== activeRequestToken || controller.signal.aborted) {
    return;
  }

  const nextScopes: ReservationScopeMap = { ...reservationScopes.value };
  for (let i = 0; i < results.length; i += 1) {
    const result = results[i];
    const target = targets[i];
    if (!target || result?.status !== 'fulfilled') {
      continue;
    }
    const scope = result.value.reservation?.scope;
    if (scope === 'THIS_CONVERSATION' || scope === 'OTHER') {
      nextScopes[target.id] = scope;
    }
  }
  reservationScopes.value = nextScopes;
}

async function loadCurrentView(options: { nextPage?: number; silentRefresh?: boolean } = {}) {
  const targetPage = options.nextPage ?? 1;
  const isAppend = targetPage > 1;

  if (authError.value || isAuthChecking.value || currentMember.value?.role !== 'MEMBER') {
    return;
  }

  if (hasInvalidPostId.value) {
    listController?.abort();
    detailController?.abort();
    conversations.value = [];
    hasNext.value = false;
    isLoading.value = false;
    isLoadingMore.value = false;
    isRefreshing.value = false;
    listError.value = {
      kind: 'NOT_FOUND',
      title: '게시글을 찾을 수 없어요',
      description:
        '본인이 작성한 글의 쪽지만 확인할 수 있어요. 내 판매·나눔 글 목록으로 돌아가 주세요.',
      actionLabel: '판매·나눔 목록으로',
    };
    return;
  }

  listController?.abort();
  detailController?.abort();
  const controller = new AbortController();
  listController = controller;
  activeRequestToken += 1;
  const token = activeRequestToken;

  if (isAppend) {
    isLoadingMore.value = true;
    loadMoreError.value = null;
  } else if (options.silentRefresh) {
    isRefreshing.value = true;
    listError.value = null;
    loadMoreError.value = null;
  } else {
    isLoading.value = true;
    listError.value = null;
    loadMoreError.value = null;
  }

  try {
    if (viewMode.value === 'author-posts') {
      const result = await fetchMyTradePosts(
        {
          q: activeQuery.value || undefined,
          page: targetPage,
          size: PAGE_SIZE,
        },
        controller.signal,
      );
      if (token !== activeRequestToken) {
        return;
      }
      myPosts.value = isAppend ? [...myPosts.value, ...result.items] : result.items;
      page.value = result.page;
      hasNext.value = result.has_next;
      if (!isAppend) {
        restoreScrollIfSaved();
      }
      return;
    }

    const result = await fetchMyConversations(
      {
        perspective: perspective.value,
        post_id:
          viewMode.value === 'author-post-conversations'
            ? (selectedPostId.value ?? undefined)
            : undefined,
        q: activeQuery.value || undefined,
        page: targetPage,
        size: PAGE_SIZE,
      },
      controller.signal,
    );
    if (token !== activeRequestToken) {
      return;
    }

    if (!isAppend) {
      reservationScopes.value = {};
    }
    conversations.value = isAppend ? [...conversations.value, ...result.items] : result.items;
    page.value = result.page;
    hasNext.value = result.has_next;

    const firstPost = result.items[0]?.post;
    if (viewMode.value === 'author-post-conversations' && firstPost) {
      selectedPostCache.value = {
        ...selectedPostCache.value,
        [firstPost.id]: firstPost,
      };
    }

    if (!isAppend) {
      restoreScrollIfSaved();
    }

    void resolveReservationScopes(result.items, token, viewMode.value);
  } catch (error) {
    if (token !== activeRequestToken || (isApiError(error) && error.isCanceled)) {
      return;
    }

    const resolved = resolveMessageListError(error, viewMode.value);
    if (resolved.kind === 'UNAUTHENTICATED') {
      clearAuthSession();
      resetPrivateData();
      clearMessagesScrollPositions();
      authError.value = resolved;
      return;
    }
    if (resolved.kind === 'FORBIDDEN') {
      resetPrivateData();
      authError.value = resolved;
      return;
    }

    if (isAppend) {
      loadMoreError.value = '추가 목록을 불러오지 못했어요. 다시 시도해 주세요.';
      return;
    }

    listError.value = resolved;
  } finally {
    if (token === activeRequestToken) {
      isLoading.value = false;
      isLoadingMore.value = false;
      isRefreshing.value = false;
    }
  }
}

async function verifyMemberAccess() {
  authController?.abort();
  const controller = new AbortController();
  authController = controller;

  isAuthChecking.value = true;
  authError.value = null;

  try {
    const profile = await fetchMyProfile(controller.signal);
    if (controller.signal.aborted) {
      return;
    }
    setAuthenticatedMember(profile);
    if (profile.role !== 'MEMBER') {
      resetPrivateData();
      authError.value = {
        kind: 'FORBIDDEN',
        title: '이 화면을 볼 수 없어요',
        description: '나눔·중고 쪽지는 일반 회원 계정에서만 이용할 수 있어요.',
        actionLabel: '홈으로 이동',
      };
      return;
    }
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    const resolved = resolveMessageListError(error, 'profile');
    if (resolved.kind === 'UNAUTHENTICATED') {
      clearAuthSession();
      clearMessagesScrollPositions();
    }
    resetPrivateData();
    authError.value = resolved;
  } finally {
    if (!controller.signal.aborted) {
      isAuthChecking.value = false;
    }
  }

  if (!authError.value && currentMember.value?.role === 'MEMBER') {
    await loadCurrentView();
  }
}

function updateRouteQuery(nextQuery: LocationQueryRaw, replace = false) {
  const cleaned: LocationQueryRaw = {};
  for (const [key, value] of Object.entries(nextQuery)) {
    if (value !== undefined && value !== null && value !== '') {
      cleaned[key] = value;
    }
  }
  const navigation = replace
    ? router.replace({ name: 'messages', query: cleaned })
    : router.push({ name: 'messages', query: cleaned });
  void navigation;
}

function handleSwitchPerspective(nextPerspective: ConversationPerspective) {
  if (perspective.value === nextPerspective && !rawPostId.value) {
    return;
  }
  if (typeof window !== 'undefined') {
    saveMessagesScrollPosition(route.fullPath, window.scrollY);
  }
  updateRouteQuery({ perspective: nextPerspective }, true);
}

function handleSearchSubmit(value: string) {
  const trimmed = value.trim().slice(0, 100);
  const nextQuery: LocationQueryRaw = {
    perspective: perspective.value,
  };
  if (viewMode.value === 'author-post-conversations' && selectedPostId.value) {
    nextQuery.post_id = selectedPostId.value;
  }
  if (trimmed) {
    nextQuery.q = trimmed;
  }
  updateRouteQuery(nextQuery, true);
}

function handleSearchClear() {
  searchInput.value = '';
  if (activeQuery.value) {
    handleSearchSubmit('');
  }
}

function handleSelectPost(post: MyTradePostItem) {
  if (typeof window !== 'undefined') {
    saveMessagesScrollPosition(route.fullPath, window.scrollY);
  }
  selectedPostCache.value = {
    ...selectedPostCache.value,
    [post.id]: {
      id: post.id,
      title: post.title,
      trade_type: post.trade_type,
      price: post.price,
      status: post.status,
      deleted: false,
      representative_image: post.representative_image ?? null,
    },
  };
  updateRouteQuery({
    perspective: 'AUTHOR',
    post_id: post.id,
  });
}

function handleBackToAuthorPosts() {
  const historyBack =
    typeof window !== 'undefined'
      ? (window.history.state as { back?: string | null } | null)?.back
      : null;

  if (
    typeof historyBack === 'string' &&
    historyBack.startsWith('/messages') &&
    !historyBack.includes('post_id=') &&
    !historyBack.includes('perspective=REQUESTER')
  ) {
    router.back();
    return;
  }

  updateRouteQuery({ perspective: 'AUTHOR' });
}

function handleSelectConversation(conversation: ConversationSummary) {
  if (typeof window !== 'undefined') {
    saveMessagesScrollPosition(route.fullPath, window.scrollY);
  }
  void router.push({
    name: 'message-detail',
    params: { conversationId: conversation.id },
  });
}

function handleRefresh() {
  if (authError.value) {
    void verifyMemberAccess();
    return;
  }
  void loadCurrentView({ silentRefresh: true });
}

function handleLoadMore() {
  if (isLoadingMore.value || !hasNext.value) {
    return;
  }
  void loadCurrentView({ nextPage: page.value + 1 });
}

function handleAuthErrorAction() {
  if (!authError.value) {
    return;
  }
  if (authError.value.kind === 'UNAUTHENTICATED') {
    void router.push(buildLoginRedirectPath(route.fullPath));
    return;
  }
  if (authError.value.kind === 'FORBIDDEN') {
    void router.push('/');
    return;
  }
  void verifyMemberAccess();
}

function handleListErrorAction() {
  if (!listError.value) {
    return;
  }
  if (listError.value.kind === 'NOT_FOUND') {
    handleBackToAuthorPosts();
    return;
  }
  void loadCurrentView();
}

async function syncTopNavTrailingTarget() {
  await nextTick();
  hasTopNavTrailingTarget.value =
    typeof document !== 'undefined' && Boolean(document.getElementById('wm-top-nav-trailing'));
}

watch(
  viewMode,
  () => {
    void syncTopNavTrailingTarget();
  },
  { immediate: true },
);

watch(
  () => [route.query.perspective, route.query.post_id, route.query.q],
  () => {
    searchInput.value = activeQuery.value;
    if (!isAuthChecking.value && !authError.value && currentMember.value?.role === 'MEMBER') {
      void loadCurrentView();
    }
  },
  { immediate: true },
);

watch(logoutVersion, () => {
  abortAllRequests();
  resetPrivateData();
  clearMessagesScrollPositions();
  authError.value = {
    kind: 'UNAUTHENTICATED',
    title: '로그인이 필요해요',
    description: '나눔·중고 쪽지를 확인하려면 일반 회원으로 로그인해 주세요.',
    actionLabel: '로그인하기',
  };
});

onMounted(() => {
  void syncTopNavTrailingTarget();
  void verifyMemberAccess();
});

onBeforeUnmount(() => {
  abortAllRequests();
});
</script>

<template>
  <section class="wm-messages-view" data-testid="messages-view">
    <header v-if="viewMode !== 'author-post-conversations'" class="wm-messages-view__header">
      <h1 class="wm-messages-view__title">쪽지</h1>
    </header>

    <UiStateView
      v-if="isAuthChecking"
      state="loading"
      title="불러오는 중"
      description="쪽지 정보를 확인하고 있어요."
      :skeleton-count="4"
    />

    <UiStateView
      v-else-if="authError"
      :state="authError.kind === 'FORBIDDEN' ? 'forbidden' : 'error'"
      :title="authError.title"
      :description="authError.description"
      :action-label="authError.actionLabel"
      :action-tone="authError.kind === 'UNAUTHENTICATED' ? 'action' : 'brand'"
      data-testid="messages-auth-state"
      @action="handleAuthErrorAction"
    />

    <template v-else>
      <template v-if="viewMode === 'author-post-conversations'">
        <Teleport v-if="hasTopNavTrailingTarget" to="#wm-top-nav-trailing">
          <UiIconButton
            v-bind="{ ariaLabel: '새로고침' }"
            variant="ghost"
            tone="neutral"
            size="medium"
            :loading="isRefreshing"
            loading-label="새로고침 중"
            data-testid="messages-refresh-button"
            @click="handleRefresh"
          >
            <svg width="24" height="24" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
              <path
                d="M17.65 6.35A7.958 7.958 0 0 0 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08A5.99 5.99 0 0 1 12 18c-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35Z"
              />
            </svg>
          </UiIconButton>
        </Teleport>
        <div v-else class="wm-messages-subbar" data-testid="post-conversations-header">
          <UiIconButton
            v-bind="{ ariaLabel: '새로고침' }"
            variant="ghost"
            tone="neutral"
            size="medium"
            :loading="isRefreshing"
            loading-label="새로고침 중"
            data-testid="messages-refresh-button"
            @click="handleRefresh"
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
              <path
                d="M17.65 6.35A7.958 7.958 0 0 0 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08A5.99 5.99 0 0 1 12 18c-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35Z"
              />
            </svg>
          </UiIconButton>
        </div>

        <div
          v-if="selectedPostSummary"
          class="wm-selected-post-card"
          data-testid="selected-post-summary"
        >
          <div class="wm-selected-post-card__thumb" aria-hidden="true">
            <img
              v-if="selectedPostThumbnail"
              :src="selectedPostThumbnail"
              :alt="`${selectedPostSummary.title} 대표 이미지`"
              class="wm-selected-post-card__img"
            />
            <span v-else class="wm-selected-post-card__placeholder">사진 없음</span>
          </div>
          <div class="wm-selected-post-card__body">
            <div class="wm-selected-post-card__top">
              <p class="wm-selected-post-card__title">{{ selectedPostSummary.title }}</p>
              <UiBadge
                v-if="selectedPostStatusBadge"
                :label="selectedPostStatusBadge.label"
                :tone="selectedPostStatusBadge.tone"
                :variant="selectedPostStatusBadge.variant"
                size="small"
              />
              <UiBadge
                v-if="selectedPostSummary.deleted"
                label="삭제된 글"
                tone="neutral"
                variant="soft"
                size="small"
              />
            </div>
            <p v-if="selectedPostPriceLabel" class="wm-selected-post-card__price">
              {{ selectedPostPriceLabel }}
            </p>
          </div>
        </div>
      </template>

      <div v-else class="wm-messages-tabs-row" role="tablist" aria-label="쪽지 역할 선택">
        <div class="wm-messages-tabs">
          <button
            type="button"
            role="tab"
            class="wm-messages-tab"
            :class="{ 'wm-messages-tab--active': perspective === 'REQUESTER' }"
            :aria-selected="perspective === 'REQUESTER'"
            data-testid="tab-requester"
            @click="handleSwitchPerspective('REQUESTER')"
          >
            구매 쪽지
          </button>
          <button
            type="button"
            role="tab"
            class="wm-messages-tab"
            :class="{ 'wm-messages-tab--active': perspective === 'AUTHOR' }"
            :aria-selected="perspective === 'AUTHOR'"
            data-testid="tab-author"
            @click="handleSwitchPerspective('AUTHOR')"
          >
            판매·나눔 쪽지
          </button>
        </div>

        <UiIconButton
          v-bind="{ ariaLabel: '새로고침' }"
          variant="ghost"
          tone="neutral"
          size="medium"
          :loading="isRefreshing"
          loading-label="새로고침 중"
          data-testid="messages-refresh-button"
          @click="handleRefresh"
        >
          <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
            <path
              d="M17.65 6.35A7.958 7.958 0 0 0 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08A5.99 5.99 0 0 1 12 18c-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35Z"
            />
          </svg>
        </UiIconButton>
      </div>

      <div class="wm-messages-search">
        <UiSearchField
          v-model="searchInput"
          :placeholder="searchPlaceholder"
          :disabled="isLoading && !isRefreshing"
          allow-empty-submit
          clearable
          :maxlength="100"
          data-testid="messages-search-field"
          @search="handleSearchSubmit"
          @clear="handleSearchClear"
        />
      </div>

      <p class="wm-messages-subtitle">{{ sectionSubtitle }}</p>

      <UiStateView
        v-if="isLoading"
        state="loading"
        title="불러오는 중"
        description="쪽지 목록을 가져오고 있어요."
        :skeleton-count="4"
        compact
        data-testid="messages-loading-state"
      />

      <UiStateView
        v-else-if="listError"
        :state="listError.kind === 'FORBIDDEN' ? 'forbidden' : 'error'"
        :title="listError.title"
        :description="listError.description"
        :action-label="listError.actionLabel"
        action-tone="brand"
        compact
        data-testid="messages-error-state"
        @action="handleListErrorAction"
      />

      <template v-else-if="viewMode === 'author-posts'">
        <UiStateView
          v-if="myPosts.length === 0"
          state="empty"
          :title="activeQuery ? '검색 결과가 없어요' : '등록한 판매·나눔 글이 없어요'"
          :description="
            activeQuery
              ? `'${activeQuery}'에 해당하는 판매·나눔 글을 찾지 못했어요.`
              : '사용하지 않는 육아용품을 올리고 이웃과 쪽지로 거래해 보세요.'
          "
          :action-label="activeQuery ? '검색 초기화' : '나눔·중고 보러가기'"
          action-tone="brand"
          compact
          data-testid="messages-empty-state"
          @action="activeQuery ? handleSearchClear() : void router.push('/trades')"
        />

        <ul v-else class="wm-messages-list" data-testid="author-posts-list">
          <li v-for="post in myPosts" :key="post.id">
            <MessagePostCard :post="post" @select="handleSelectPost" />
          </li>
        </ul>
      </template>

      <template v-else>
        <UiStateView
          v-if="sortedConversations.length === 0"
          state="empty"
          :title="
            activeQuery
              ? '검색 결과가 없어요'
              : viewMode === 'author-post-conversations'
                ? '아직 받은 쪽지가 없어요'
                : '진행 중인 구매 쪽지가 없어요'
          "
          :description="
            activeQuery
              ? `'${activeQuery}'에 해당하는 대화를 찾지 못했어요.`
              : viewMode === 'author-post-conversations'
                ? '이 게시글에 도착한 문의 대화가 생기면 이곳에 표시돼요.'
                : '관심 있는 나눔·중고 물품에서 쪽지를 보내 대화를 시작해 보세요.'
          "
          :action-label="
            activeQuery
              ? '검색 초기화'
              : viewMode === 'author-post-conversations'
                ? '판매·나눔 목록으로'
                : '나눔·중고 보러가기'
          "
          action-tone="brand"
          compact
          data-testid="messages-empty-state"
          @action="
            activeQuery
              ? handleSearchClear()
              : viewMode === 'author-post-conversations'
                ? handleBackToAuthorPosts()
                : void router.push('/trades')
          "
        />

        <ul
          v-else
          class="wm-messages-list"
          :data-testid="
            viewMode === 'author-post-conversations'
              ? 'author-post-conversations-list'
              : 'requester-conversations-list'
          "
        >
          <li v-for="conversation in sortedConversations" :key="conversation.id">
            <MessageConversationCard
              :conversation="conversation"
              :mode="viewMode === 'author-post-conversations' ? 'author-post' : 'requester'"
              :reservation-scope="reservationScopes[conversation.id]"
              @select="handleSelectConversation"
            />
          </li>
        </ul>
      </template>

      <div v-if="loadMoreError" class="wm-messages-more-error" role="alert">
        <p class="wm-messages-more-error__text">{{ loadMoreError }}</p>
        <UiButton variant="outlined" tone="neutral" size="small" @click="handleLoadMore">
          다시 시도
        </UiButton>
      </div>

      <div v-else-if="hasNext && !isLoading && !listError" class="wm-messages-more">
        <UiButton
          variant="outlined"
          tone="neutral"
          size="medium"
          full-width
          :loading="isLoadingMore"
          loading-label="불러오는 중"
          data-testid="messages-load-more"
          @click="handleLoadMore"
        >
          더 보기
        </UiButton>
      </div>
    </template>
  </section>
</template>

<style scoped>
.wm-messages-view {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-messages-view__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.wm-messages-view__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-messages-tabs-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-messages-tabs {
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-messages-tab {
  min-height: 40px;
  padding: 8px 16px;
  border: 1px solid var(--wm-color-line);
  border-radius: 999px;
  background-color: var(--wm-color-soft);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  cursor: pointer;
  transition:
    background-color 0.15s ease,
    border-color 0.15s ease;
}

.wm-messages-tab--active {
  border-color: var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-primary);
  color: var(--wm-color-ink);
}

.wm-messages-tab:hover:not(.wm-messages-tab--active) {
  background-color: var(--wm-color-gray);
}

.wm-messages-tab:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-messages-subbar {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--wm-space-2);
  /* padding-bottom: var(--wm-space-2); */
  /* border-bottom: 1px solid var(--wm-color-line); */
}

.wm-messages-back-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-height: 44px;
  padding: 0 4px;
  border: none;
  background: transparent;
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  font-weight: 600;
  cursor: pointer;
}

.wm-messages-back-link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-messages-subbar__title {
  font-size: var(--wm-text-label-size);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-selected-post-card {
  display: flex;
  align-items: center;
  gap: var(--wm-space-3);
  padding: var(--wm-space-3);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-soft);
}

.wm-selected-post-card__thumb {
  flex: 0 0 56px;
  width: 56px;
  height: 56px;
  border-radius: var(--wm-radius-sm);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  display: flex;
  align-items: center;
  justify-content: center;
}

.wm-selected-post-card__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.wm-selected-post-card__placeholder {
  font-size: 11px;
  color: var(--wm-color-muted);
}

.wm-selected-post-card__body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-selected-post-card__top {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.wm-selected-post-card__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wm-selected-post-card__price {
  margin: 0;
  font-size: var(--wm-text-label-size);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-messages-search {
  width: 100%;
}

.wm-messages-subtitle {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
  color: var(--wm-color-sub);
}

.wm-messages-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-messages-more {
  margin-top: var(--wm-space-2);
}

.wm-messages-more-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  padding: var(--wm-space-3);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-soft);
}

.wm-messages-more-error__text {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-error);
}
</style>
