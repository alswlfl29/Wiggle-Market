<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { UiBottomSheet, UiButton, UiChip, UiTextField } from '../../../components/ui';
import type { ExploreCategoryChild, ExploreCategoryItem, SaleListFilters } from '../types';
import { MAX_SALE_PRICE, validatePriceRangeInputs } from '../utils/listQuery';

export interface SaleFilterApplyPayload {
  categoryId: string | null;
  minPrice: number | null;
  maxPrice: number | null;
}

export interface SaleFilterSheetProps {
  open: boolean;
  filters: SaleListFilters;
  categories: readonly ExploreCategoryItem[];
}

const props = defineProps<SaleFilterSheetProps>();

const emit = defineEmits<{
  'update:open': [value: boolean];
  apply: [payload: SaleFilterApplyPayload];
}>();

const draftCategoryId = ref<string | null>(null);
const activeParentCategoryId = ref<string | null>(null);
const draftMinPrice = ref('');
const draftMaxPrice = ref('');
const priceError = ref<string | null>(null);

function findParentCategoryId(categoryId: string | null): string | null {
  if (!categoryId) {
    return null;
  }
  const matched = props.categories.find(
    (parent) =>
      parent.id === categoryId || (parent.children ?? []).some((child) => child.id === categoryId),
  );
  return matched ? matched.id : null;
}

const activeParentCategory = computed(
  () => props.categories.find((cat) => cat.id === activeParentCategoryId.value) ?? null,
);

const childCategories = computed(() => activeParentCategory.value?.children ?? []);

function handleClearCategory() {
  draftCategoryId.value = null;
  activeParentCategoryId.value = null;
}

function handleSelectParentCategory(parent: ExploreCategoryItem) {
  activeParentCategoryId.value = parent.id;
  draftCategoryId.value = parent.id;
}

function handleSelectChildCategory(child: ExploreCategoryChild) {
  draftCategoryId.value = child.id;
}

watch(
  () => props.open,
  (isOpen) => {
    if (!isOpen) {
      return;
    }
    draftCategoryId.value = props.filters.categoryId;
    activeParentCategoryId.value = findParentCategoryId(props.filters.categoryId);
    draftMinPrice.value = props.filters.minPrice !== null ? String(props.filters.minPrice) : '';
    draftMaxPrice.value = props.filters.maxPrice !== null ? String(props.filters.maxPrice) : '';
    priceError.value = null;
  },
);

function handleResetDraft() {
  draftCategoryId.value = null;
  activeParentCategoryId.value = null;
  draftMinPrice.value = '';
  draftMaxPrice.value = '';
  priceError.value = null;
}

function handleApply() {
  const validation = validatePriceRangeInputs(
    draftMinPrice.value,
    draftMaxPrice.value,
    MAX_SALE_PRICE,
  );
  if (!validation.valid) {
    priceError.value = validation.error;
    return;
  }
  priceError.value = null;
  emit('apply', {
    categoryId: draftCategoryId.value,
    minPrice: validation.minPrice,
    maxPrice: validation.maxPrice,
  });
  emit('update:open', false);
}
</script>

<template>
  <UiBottomSheet
    :open="open"
    title="티켓팅 상세 필터"
    height="hug"
    data-testid="sale-filter-sheet"
    @update:open="emit('update:open', $event)"
  >
    <div class="wm-filter-sheet">
      <section class="wm-filter-sheet__section" aria-labelledby="sale-filter-category">
        <h3 id="sale-filter-category" class="wm-filter-sheet__heading">카테고리</h3>
        <div class="wm-filter-sheet__chips" role="group" aria-label="카테고리 대분류 선택">
          <UiChip
            label="전체"
            size="small"
            tone="brand"
            variant="filled"
            :selected="draftCategoryId === null"
            :show-checkmark="false"
            @click="handleClearCategory"
          />
          <UiChip
            v-for="parent in categories"
            :key="parent.id"
            :label="parent.name"
            :value="parent.id"
            size="small"
            tone="brand"
            variant="filled"
            :selected="activeParentCategoryId === parent.id"
            :show-checkmark="false"
            :data-category-id="parent.id"
            @click="handleSelectParentCategory(parent)"
          />
        </div>

        <div
          v-if="activeParentCategory && childCategories.length > 0"
          class="wm-filter-sheet__sub-categories"
          role="group"
          aria-label="하위 카테고리 선택"
          data-testid="sale-filter-sub-categories"
        >
          <UiChip
            :label="`${activeParentCategory.name} 전체`"
            :value="activeParentCategory.id"
            size="small"
            tone="brand"
            variant="outlined"
            :selected="draftCategoryId === activeParentCategory.id"
            :show-checkmark="false"
            @click="draftCategoryId = activeParentCategory.id"
          />
          <UiChip
            v-for="child in childCategories"
            :key="child.id"
            :label="child.name"
            :value="child.id"
            size="small"
            tone="brand"
            variant="outlined"
            :selected="draftCategoryId === child.id"
            :show-checkmark="false"
            :data-category-id="child.id"
            @click="handleSelectChildCategory(child)"
          />
        </div>
      </section>

      <section class="wm-filter-sheet__section" aria-labelledby="sale-filter-price">
        <h3 id="sale-filter-price" class="wm-filter-sheet__heading">가격 범위 (원)</h3>
        <div class="wm-filter-sheet__price-inputs">
          <UiTextField
            v-model="draftMinPrice"
            label="최소 가격"
            placeholder="0"
            inputmode="numeric"
            size="small"
            data-testid="sale-min-price-input"
            @update:model-value="priceError = null"
          />
          <UiTextField
            v-model="draftMaxPrice"
            label="최대 가격"
            placeholder="최대 10,000,000"
            inputmode="numeric"
            size="small"
            data-testid="sale-max-price-input"
            @update:model-value="priceError = null"
          />
        </div>
        <p
          v-if="priceError"
          class="wm-filter-sheet__error"
          role="alert"
          data-testid="sale-price-error"
        >
          {{ priceError }}
        </p>
      </section>
    </div>

    <template #footer>
      <div class="wm-filter-sheet__footer">
        <UiButton
          variant="outlined"
          tone="neutral"
          data-testid="sale-filter-reset"
          @click="handleResetDraft"
        >
          초기화
        </UiButton>
        <UiButton
          variant="solid"
          tone="brand"
          full-width
          data-testid="sale-filter-apply"
          @click="handleApply"
        >
          적용하기
        </UiButton>
      </div>
    </template>
  </UiBottomSheet>
</template>

<style scoped>
.wm-filter-sheet {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-filter-sheet__section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-filter-sheet__heading {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-filter-sheet__chips {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
}

.wm-filter-sheet__sub-categories {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
  padding: var(--wm-space-2);
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-soft);
}

.wm-filter-sheet__price-inputs {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--wm-space-3);
}

.wm-filter-sheet__error {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-error);
}

.wm-filter-sheet__footer {
  display: grid;
  grid-template-columns: auto 1fr;
  gap: var(--wm-space-3);
}
</style>
