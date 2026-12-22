<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { UiBottomSheet, UiButton, UiChip, UiTextField } from '../../../components/ui';
import type { ExploreCategoryItem, SaleListFilters } from '../types';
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
const draftMinPrice = ref('');
const draftMaxPrice = ref('');
const priceError = ref<string | null>(null);

const flatCategories = computed(() => {
  const result: { id: string; label: string }[] = [];
  for (const parent of props.categories) {
    result.push({ id: parent.id, label: parent.name });
    for (const child of parent.children ?? []) {
      result.push({ id: child.id, label: child.name });
    }
  }
  return result;
});

watch(
  () => props.open,
  (isOpen) => {
    if (!isOpen) {
      return;
    }
    draftCategoryId.value = props.filters.categoryId;
    draftMinPrice.value = props.filters.minPrice !== null ? String(props.filters.minPrice) : '';
    draftMaxPrice.value = props.filters.maxPrice !== null ? String(props.filters.maxPrice) : '';
    priceError.value = null;
  },
);

function handleResetDraft() {
  draftCategoryId.value = null;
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
        <div class="wm-filter-sheet__chips" role="group" aria-label="카테고리 선택">
          <UiChip
            label="전체"
            size="small"
            tone="brand"
            variant="filled"
            :selected="draftCategoryId === null"
            :show-checkmark="false"
            @click="draftCategoryId = null"
          />
          <UiChip
            v-for="cat in flatCategories"
            :key="cat.id"
            :label="cat.label"
            :value="cat.id"
            size="small"
            tone="brand"
            variant="filled"
            :selected="draftCategoryId === cat.id"
            :show-checkmark="false"
            :data-category-id="cat.id"
            @click="draftCategoryId = cat.id"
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
