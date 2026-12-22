<script setup lang="ts">
import { computed, ref } from 'vue';
import { UiBadge, UiButton, UiSearchField, UiStateView } from '../../../components/ui';
import type { CategoryGroup, RegistrationPolicy } from '../types';

export interface CategorySelectStepProps {
  categories: CategoryGroup[];
  categoriesLoading: boolean;
  categoriesError: string | null;
  selectedCategoryId: string | null;
  policy: RegistrationPolicy | null;
  policyLoading: boolean;
  policyError: string | null;
  policyReady: boolean;
  policyBlockReason: string | null;
  reconcileNotice: string | null;
}

const props = defineProps<CategorySelectStepProps>();

const emit = defineEmits<{
  select: [parentId: string, categoryId: string];
  retryCategories: [];
  retryPolicy: [];
}>();

const searchKeyword = ref('');

const filteredGroups = computed(() => {
  const keyword = searchKeyword.value.trim().toLowerCase();
  if (!keyword) {
    return props.categories;
  }

  return props.categories
    .map((group) => {
      const groupMatches = group.name.toLowerCase().includes(keyword);
      const matchingChildren = groupMatches
        ? group.children
        : group.children.filter((child) => child.name.toLowerCase().includes(keyword));
      return {
        ...group,
        children: matchingChildren,
      };
    })
    .filter((group) => group.children.length > 0);
});
</script>

<template>
  <section class="wm-category-step" aria-label="카테고리 선택">
    <UiSearchField
      v-model="searchKeyword"
      placeholder="품목명으로 검색"
      aria-label="품목명으로 검색"
      clearable
    />

    <div
      v-if="reconcileNotice"
      class="wm-category-step__notice wm-category-step__notice--info"
      role="status"
      data-testid="policy-reconcile-notice"
    >
      {{ reconcileNotice }}
    </div>

    <div
      v-if="selectedCategoryId && policyLoading"
      class="wm-category-step__notice wm-category-step__notice--neutral"
      role="status"
      aria-live="polite"
      data-testid="policy-loading"
    >
      선택한 품목의 등록 정책을 확인하는 중이에요...
    </div>

    <div
      v-else-if="selectedCategoryId && policyError"
      class="wm-category-step__notice wm-category-step__notice--error"
      role="alert"
      data-testid="policy-error"
    >
      <p class="wm-category-step__notice-title">등록 정책을 불러오지 못했어요</p>
      <p class="wm-category-step__notice-desc">{{ policyError }}</p>
      <UiButton size="small" variant="outlined" tone="neutral" @click="emit('retryPolicy')">
        정책 다시 조회
      </UiButton>
    </div>

    <div
      v-else-if="selectedCategoryId && policy && !policyReady"
      class="wm-category-step__notice wm-category-step__notice--error"
      role="alert"
      data-testid="policy-not-ready"
    >
      <p class="wm-category-step__notice-title">
        {{ policy.category.name }} 품목은 아직 등록할 수 없어요
      </p>
      <p class="wm-category-step__notice-desc">
        {{ policyBlockReason }}
      </p>
    </div>

    <div
      v-else-if="selectedCategoryId && policy && policyReady"
      class="wm-category-step__notice wm-category-step__notice--ready"
      role="status"
      data-testid="policy-ready"
    >
      <div class="wm-category-step__ready-head">
        <strong class="wm-category-step__notice-title">{{ policy.category.name }} 선택됨</strong>
        <UiBadge tone="positive" size="small">등록 가능</UiBadge>
      </div>
      <p class="wm-category-step__notice-desc">
        주요정보 {{ policy.product_fields.length }}개 · 고시 {{ policy.notice_fields.length }}개 ·
        인증 유형 {{ policy.certification_types.length }}개 기준이 적용돼요.
      </p>
    </div>

    <UiStateView
      v-if="categoriesLoading"
      state="loading"
      title="카테고리를 불러오는 중이에요"
      description="품목 목록을 준비하고 있어요."
    />

    <UiStateView
      v-else-if="categoriesError"
      state="error"
      title="카테고리를 불러오지 못했어요"
      :description="categoriesError"
      action-label="다시 시도"
      @action="emit('retryCategories')"
    />

    <UiStateView
      v-else-if="filteredGroups.length === 0"
      state="empty"
      title="검색 결과가 없어요"
      description="다른 품목명으로 다시 검색해 보세요."
      action-label=""
    />

    <div v-else class="wm-category-step__groups">
      <section
        v-for="group in filteredGroups"
        :key="group.id"
        class="wm-category-group"
        :aria-label="group.name"
      >
        <div class="wm-category-group__header">
          <h2 class="wm-category-group__title">{{ group.name }}</h2>
          <span class="wm-category-group__chevron" aria-hidden="true">›</span>
        </div>

        <ul class="wm-category-group__list">
          <li v-for="child in group.children" :key="child.id">
            <button
              type="button"
              class="wm-category-item"
              :class="{ 'wm-category-item--selected': selectedCategoryId === child.id }"
              :aria-pressed="selectedCategoryId === child.id"
              :data-category-id="child.id"
              @click="emit('select', group.id, child.id)"
            >
              <span class="wm-category-item__name">{{ child.name }}</span>
              <span
                v-if="selectedCategoryId === child.id"
                class="wm-category-item__check"
                aria-hidden="true"
              >
                선택됨
              </span>
            </button>
          </li>
        </ul>
      </section>
    </div>
  </section>
</template>

<style scoped>
.wm-category-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-category-step__notice {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-category-step__notice--neutral {
  background-color: var(--wm-color-gray);
  color: var(--wm-color-sub);
}

.wm-category-step__notice--info {
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
}

.wm-category-step__notice--ready {
  background-color: var(--wm-color-soft);
  border: 1px solid var(--wm-color-positive);
  color: var(--wm-color-ink);
}

.wm-category-step__notice--error {
  background-color: var(--wm-color-error-surface);
  border: 1px solid var(--wm-color-error);
  color: var(--wm-color-ink);
}

.wm-category-step__ready-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-category-step__notice-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-category-step__notice-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-category-step__groups {
  display: flex;
  flex-direction: column;
}

.wm-category-group {
  padding: var(--wm-space-4) 0;
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-category-group:last-child {
  border-bottom: none;
}

.wm-category-group__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--wm-space-2);
}

.wm-category-group__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-category-group__chevron {
  color: var(--wm-color-sub);
  font-size: 18px;
}

.wm-category-group__list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-category-item {
  width: 100%;
  min-height: var(--wm-touch-min);
  padding: var(--wm-space-2) var(--wm-space-3);
  border: 1px solid transparent;
  border-radius: var(--wm-radius-md);
  background-color: transparent;
  color: var(--wm-color-sub);
  font-family: inherit;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  text-align: left;
  display: flex;
  align-items: center;
  justify-content: space-between;
  cursor: pointer;
  transition:
    background-color var(--wm-transition-fast),
    border-color var(--wm-transition-fast);
}

.wm-category-item:hover {
  background-color: var(--wm-color-soft);
  color: var(--wm-color-ink);
}

.wm-category-item:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-category-item--selected {
  background-color: var(--wm-color-brand-surface);
  border-color: var(--wm-color-brand-primary);
  color: var(--wm-color-ink);
  font-weight: 700;
}

.wm-category-item__check {
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-nav-active-label);
  font-weight: 700;
}
</style>
