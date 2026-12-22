<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { UiBadge, UiButton, UiChip, UiStateView } from '../../../components/ui';
import { isApiError } from '../../../types/apiError';
import { fetchMyProductQuestions } from '../api/saleQnaApi';
import type {
  ProductQuestion,
  ProductQuestionCounts,
  QuestionAnswerStatus,
  SaleViewerContext,
} from '../types';
import { formatDateYmd } from '../utils/formatters';
import { getQuestionAnswerStatusBadge } from '../utils/qnaValidation';

export type QuestionFilterValue = 'ALL' | QuestionAnswerStatus;

export interface SaleQnaPanelProps {
  saleId: string;
  sellerName: string;
  viewer?: SaleViewerContext | null;
  active: boolean;
  noticeMessage?: string | null;
}

const props = withDefaults(defineProps<SaleQnaPanelProps>(), {
  viewer: null,
  noticeMessage: null,
});

const emit = defineEmits<{
  'require-login': [];
  'create-question': [];
  'select-question': [questionId: string];
}>();

const PAGE_SIZE = 20;

const selectedFilter = ref<QuestionFilterValue>('ALL');
const items = ref<ProductQuestion[]>([]);
const counts = ref<ProductQuestionCounts>({ all: 0, waiting: 0, answered: 0 });
const page = ref(1);
const hasNext = ref(false);
const loading = ref(false);
const loadingMore = ref(false);
const loadedOnce = ref(false);
const errorMessage = ref<string | null>(null);
const authRequired = ref(false);
const roleBlocked = ref(false);

let abortController: AbortController | null = null;

const isGuest = computed(() => !props.viewer || authRequired.value);
const isNonMemberRole = computed(
  () => roleBlocked.value || Boolean(props.viewer?.role && props.viewer.role !== 'MEMBER'),
);

const filterOptions = computed<{ value: QuestionFilterValue; label: string; count: number }[]>(
  () => [
    { value: 'ALL', label: '전체', count: counts.value.all },
    { value: 'WAITING', label: '답변 대기', count: counts.value.waiting },
    { value: 'ANSWERED', label: '답변 완료', count: counts.value.answered },
  ],
);

async function loadQuestions(options: { reset?: boolean } = {}) {
  if (!props.saleId || isGuest.value || isNonMemberRole.value) {
    return;
  }

  const reset = options.reset ?? true;
  const targetPage = reset ? 1 : page.value + 1;

  abortController?.abort();
  abortController = new AbortController();

  if (reset) {
    loading.value = true;
    errorMessage.value = null;
  } else {
    loadingMore.value = true;
  }

  try {
    const result = await fetchMyProductQuestions(
      props.saleId,
      {
        answer_status: selectedFilter.value === 'ALL' ? undefined : selectedFilter.value,
        page: targetPage,
        size: PAGE_SIZE,
      },
      abortController.signal,
    );

    if (reset) {
      items.value = result.items;
    } else {
      const existingIds = new Set(items.value.map((item) => item.id));
      const appended = result.items.filter((item) => !existingIds.has(item.id));
      items.value = [...items.value, ...appended];
    }

    counts.value = result.counts;
    page.value = result.page;
    hasNext.value = result.has_next;
    loadedOnce.value = true;
    authRequired.value = false;
    roleBlocked.value = false;
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    if (isApiError(error) && error.isUnauthorized) {
      authRequired.value = true;
      items.value = [];
      return;
    }
    if (isApiError(error) && error.status === 403) {
      roleBlocked.value = true;
      items.value = [];
      return;
    }
    errorMessage.value =
      isApiError(error) && error.message
        ? error.message
        : '내 문의 목록을 불러오지 못했어요. 잠시 후 다시 시도해 주세요.';
  } finally {
    loading.value = false;
    loadingMore.value = false;
  }
}

function selectFilter(nextFilter: QuestionFilterValue) {
  if (selectedFilter.value === nextFilter && loadedOnce.value) {
    return;
  }
  selectedFilter.value = nextFilter;
  void loadQuestions({ reset: true });
}

watch(
  () => props.saleId,
  () => {
    selectedFilter.value = 'ALL';
    items.value = [];
    counts.value = { all: 0, waiting: 0, answered: 0 };
    page.value = 1;
    hasNext.value = false;
    loadedOnce.value = false;
    errorMessage.value = null;
    authRequired.value = false;
    roleBlocked.value = false;

    if (props.active && !isGuest.value && !isNonMemberRole.value) {
      void loadQuestions({ reset: true });
    }
  },
);

watch(
  [() => props.active, () => props.viewer],
  ([active]) => {
    if (props.viewer) {
      authRequired.value = false;
    }
    if (active && !isGuest.value && !isNonMemberRole.value && !loadedOnce.value && !loading.value) {
      void loadQuestions({ reset: true });
    }
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  abortController?.abort();
});

defineExpose({
  reload: () => loadQuestions({ reset: true }),
});
</script>

<template>
  <div class="wm-qna-panel" data-testid="sale-qna-panel">
    <!-- 비회원 / 세션 만료 안내 (B01QG) -->
    <section
      v-if="isGuest"
      class="wm-qna-guest"
      aria-labelledby="qna-guest-heading"
      data-testid="qna-guest-notice"
    >
      <h2 id="qna-guest-heading" class="wm-qna-guest__title">상품 Q&amp;A</h2>
      <p class="wm-qna-guest__subtitle">내 문의를 확인하려면 로그인해 주세요</p>
      <p class="wm-qna-guest__desc">
        상품 문의는 비공개로 전달돼요. 작성자와 판매업체만 내용을 볼 수 있어요.
      </p>
      <UiButton
        variant="solid"
        tone="brand"
        size="large"
        full-width
        data-testid="qna-login-button"
        @click="emit('require-login')"
      >
        로그인하고 문의하기
      </UiButton>
    </section>

    <!-- 일반 회원 외 역할 제한 -->
    <section
      v-else-if="isNonMemberRole"
      class="wm-qna-role-notice"
      aria-labelledby="qna-role-heading"
      data-testid="qna-role-blocked"
    >
      <h2 id="qna-role-heading" class="wm-qna-header__title">비공개 상품 Q&amp;A</h2>
      <p class="wm-qna-header__desc">
        상품 문의 작성 및 내 문의 확인은 일반 회원 계정에서만 이용할 수 있어요.
      </p>
    </section>

    <!-- 로그인 일반 회원 B01Q -->
    <template v-else>
      <div v-if="noticeMessage" class="wm-qna-banner" role="status" data-testid="qna-status-banner">
        {{ noticeMessage }}
      </div>

      <section
        class="wm-qna-header"
        aria-labelledby="qna-member-heading"
        data-testid="qna-member-notice"
      >
        <h2 id="qna-member-heading" class="wm-qna-header__title">비공개로 문의할 수 있어요</h2>
        <p class="wm-qna-header__desc">
          내가 작성한 문의와 판매업체({{ sellerName }})의 답변만 보여요.
        </p>
        <UiButton
          variant="outlined"
          tone="neutral"
          size="large"
          full-width
          data-testid="qna-write-button"
          @click="emit('create-question')"
        >
          상품 문의 작성
        </UiButton>
      </section>

      <!-- 상태 필터 -->
      <div
        class="wm-qna-filters"
        role="group"
        aria-label="문의 상태 필터"
        data-testid="qna-filters"
      >
        <UiChip
          v-for="option in filterOptions"
          :key="option.value"
          :label="`${option.label} ${option.count}`"
          :selected="selectedFilter === option.value"
          :tone="selectedFilter === option.value ? 'brand' : 'neutral'"
          size="small"
          :data-testid="`qna-filter-${option.value.toLowerCase()}`"
          @click="selectFilter(option.value)"
        />
      </div>

      <!-- 로딩 상태 -->
      <UiStateView
        v-if="loading && !loadedOnce"
        state="loading"
        title="내 문의를 불러오는 중"
        description="내가 작성한 상품 문의를 확인하고 있어요."
        :skeleton-count="2"
      />

      <!-- 오류 상태 -->
      <UiStateView
        v-else-if="errorMessage && items.length === 0"
        state="error"
        title="문의 목록을 불러오지 못했어요"
        :description="errorMessage"
        action-label="다시 시도"
        @action="loadQuestions({ reset: true })"
      />

      <!-- 빈 상태 -->
      <UiStateView
        v-else-if="items.length === 0"
        state="empty"
        :title="
          selectedFilter === 'ALL' ? '아직 작성한 문의가 없어요' : '해당 상태의 문의가 없어요'
        "
        :description="
          selectedFilter === 'ALL'
            ? '상품에 궁금한 점이 있다면 비공개로 문의해 보세요.'
            : '다른 상태 필터를 선택해 내 문의를 확인해 보세요.'
        "
        data-testid="qna-empty-state"
      />

      <!-- 내 질문 목록 -->
      <div v-else class="wm-qna-list-wrap">
        <ul class="wm-qna-list" data-testid="qna-list">
          <li v-for="question in items" :key="question.id" class="wm-qna-list__item">
            <button
              type="button"
              class="wm-qna-row"
              data-testid="qna-item"
              :data-question-id="question.id"
              @click="emit('select-question', question.id)"
            >
              <span class="wm-qna-row__content">
                <span class="wm-qna-row__title">{{ question.title }}</span>
                <span class="wm-qna-row__meta">
                  <UiBadge
                    :label="getQuestionAnswerStatusBadge(question.answer_status).label"
                    :tone="getQuestionAnswerStatusBadge(question.answer_status).tone"
                    :variant="getQuestionAnswerStatusBadge(question.answer_status).variant"
                    size="small"
                  />
                  <span class="wm-qna-row__date">{{ formatDateYmd(question.created_at) }}</span>
                </span>
              </span>
              <span class="wm-qna-row__chevron" aria-hidden="true">›</span>
            </button>
          </li>
        </ul>

        <div v-if="hasNext" class="wm-qna-load-more">
          <UiButton
            variant="outlined"
            tone="neutral"
            full-width
            :loading="loadingMore"
            loading-label="불러오는 중"
            data-testid="qna-load-more"
            @click="loadQuestions({ reset: false })"
          >
            문의 더 보기
          </UiButton>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.wm-qna-panel {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-qna-guest {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding: var(--wm-space-2) 0;
}

.wm-qna-guest__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-qna-guest__subtitle {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-qna-guest__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-qna-role-notice {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-qna-banner {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-md);
  border: 1px solid var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
}

.wm-qna-header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-qna-header__title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-qna-header__desc {
  margin: 0 0 var(--wm-space-2);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-qna-filters {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
}

.wm-qna-list-wrap {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-qna-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
}

.wm-qna-list__item {
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-qna-row {
  width: 100%;
  min-height: var(--wm-touch-min);
  padding: var(--wm-space-4) 0;
  border: 0;
  background: transparent;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-3);
  text-align: left;
  cursor: pointer;
}

.wm-qna-row:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
  border-radius: var(--wm-radius-sm);
}

.wm-qna-row__content {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  min-width: 0;
  flex: 1;
}

.wm-qna-row__title {
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-qna-row__meta {
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-2);
}

.wm-qna-row__date {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-qna-row__chevron {
  font-size: 1.25rem;
  line-height: 1;
  color: var(--wm-color-muted);
  flex-shrink: 0;
}

.wm-qna-load-more {
  padding-top: var(--wm-space-2);
}
</style>
