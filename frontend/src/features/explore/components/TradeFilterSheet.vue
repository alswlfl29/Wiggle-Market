<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { UiBottomSheet, UiButton, UiChip, UiSwitch, UiTextField } from '../../../components/ui';
import { fetchExploreRegions } from '../api/exploreApi';
import type {
  ExploreCategoryChild,
  ExploreCategoryItem,
  ExploreRegionItem,
  TradeListFilters,
} from '../types';
import { MAX_TRADE_PRICE, validatePriceRangeInputs } from '../utils/listQuery';

export interface TradeFilterApplyPayload {
  categoryId: string | null;
  regionId: string | null;
  regionLabel: string | null;
  minPrice: number | null;
  maxPrice: number | null;
  excludeCompleted: boolean;
}

export interface TradeFilterSheetProps {
  open: boolean;
  filters: TradeListFilters;
  categories: readonly ExploreCategoryItem[];
  selectedRegionLabel?: string | null;
}

const props = withDefaults(defineProps<TradeFilterSheetProps>(), {
  selectedRegionLabel: null,
});

const emit = defineEmits<{
  'update:open': [value: boolean];
  apply: [payload: TradeFilterApplyPayload];
}>();

const draftCategoryId = ref<string | null>(null);
const activeParentCategoryId = ref<string | null>(null);
const draftRegionId = ref<string | null>(null);
const draftRegionLabel = ref<string | null>(null);
const draftMinPrice = ref('');
const draftMaxPrice = ref('');
const draftExcludeCompleted = ref(false);
const priceError = ref<string | null>(null);

const rootRegions = ref<ExploreRegionItem[]>([]);
const childRegions = ref<ExploreRegionItem[]>([]);
const activeParentRegion = ref<ExploreRegionItem | null>(null);
const loadingRegions = ref(false);
const regionLoadError = ref<string | null>(null);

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

async function loadRootRegions() {
  if (rootRegions.value.length > 0) {
    return;
  }
  loadingRegions.value = true;
  regionLoadError.value = null;
  try {
    rootRegions.value = await fetchExploreRegions(null);
  } catch {
    regionLoadError.value = '지역 목록을 불러오지 못했어요.';
  } finally {
    loadingRegions.value = false;
  }
}

async function handleSelectParentRegion(region: ExploreRegionItem) {
  draftRegionId.value = region.id;
  draftRegionLabel.value = region.name;
  activeParentRegion.value = region;
  childRegions.value = [];
  loadingRegions.value = true;
  regionLoadError.value = null;
  try {
    childRegions.value = await fetchExploreRegions(region.id);
  } catch {
    regionLoadError.value = '하위 지역을 불러오지 못했어요.';
  } finally {
    loadingRegions.value = false;
  }
}

function handleSelectChildRegion(region: ExploreRegionItem) {
  draftRegionId.value = region.id;
  draftRegionLabel.value = activeParentRegion.value
    ? `${activeParentRegion.value.name} ${region.name}`
    : region.name;
}

function handleClearRegion() {
  draftRegionId.value = null;
  draftRegionLabel.value = null;
  activeParentRegion.value = null;
  childRegions.value = [];
}

watch(
  () => props.open,
  (isOpen) => {
    if (!isOpen) {
      return;
    }
    draftCategoryId.value = props.filters.categoryId;
    activeParentCategoryId.value = findParentCategoryId(props.filters.categoryId);
    draftRegionId.value = props.filters.regionId;
    draftRegionLabel.value = props.selectedRegionLabel ?? null;
    draftMinPrice.value = props.filters.minPrice !== null ? String(props.filters.minPrice) : '';
    draftMaxPrice.value = props.filters.maxPrice !== null ? String(props.filters.maxPrice) : '';
    draftExcludeCompleted.value = props.filters.excludeCompleted;
    priceError.value = null;
    activeParentRegion.value = null;
    childRegions.value = [];
    void loadRootRegions();
  },
);

function handleResetDraft() {
  handleClearCategory();
  handleClearRegion();
  draftMinPrice.value = '';
  draftMaxPrice.value = '';
  draftExcludeCompleted.value = false;
  priceError.value = null;
}

function handleApply() {
  const validation = validatePriceRangeInputs(
    draftMinPrice.value,
    draftMaxPrice.value,
    MAX_TRADE_PRICE,
  );
  if (!validation.valid) {
    priceError.value = validation.error;
    return;
  }
  priceError.value = null;
  emit('apply', {
    categoryId: draftCategoryId.value,
    regionId: draftRegionId.value,
    regionLabel: draftRegionLabel.value,
    minPrice: validation.minPrice,
    maxPrice: validation.maxPrice,
    excludeCompleted: draftExcludeCompleted.value,
  });
  emit('update:open', false);
}
</script>

<template>
  <UiBottomSheet
    :open="open"
    title="나눔·중고 상세 필터"
    height="fixed"
    data-testid="trade-filter-sheet"
    @update:open="emit('update:open', $event)"
  >
    <div class="wm-filter-sheet">
      <section class="wm-filter-sheet__section" aria-labelledby="trade-filter-category">
        <h3 id="trade-filter-category" class="wm-filter-sheet__heading">카테고리</h3>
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
          class="wm-filter-sheet__sub-regions"
          role="group"
          aria-label="하위 카테고리 선택"
          data-testid="trade-filter-sub-categories"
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

      <section class="wm-filter-sheet__section" aria-labelledby="trade-filter-region">
        <div class="wm-filter-sheet__heading-row">
          <h3 id="trade-filter-region" class="wm-filter-sheet__heading">지역 (하위 지역 포함)</h3>
          <span v-if="draftRegionLabel" class="wm-filter-sheet__selected-tag">
            {{ draftRegionLabel }}
          </span>
        </div>

        <p v-if="regionLoadError" class="wm-filter-sheet__error" role="alert">
          {{ regionLoadError }}
        </p>

        <div class="wm-filter-sheet__chips" role="group" aria-label="지역 선택">
          <UiChip
            label="전체 지역"
            size="small"
            tone="brand"
            variant="filled"
            :selected="draftRegionId === null"
            :show-checkmark="false"
            @click="handleClearRegion"
          />
          <UiChip
            v-for="region in rootRegions"
            :key="region.id"
            :label="region.name"
            :value="region.id"
            size="small"
            tone="brand"
            variant="filled"
            :selected="draftRegionId === region.id || activeParentRegion?.id === region.id"
            :show-checkmark="false"
            :data-region-id="region.id"
            @click="handleSelectParentRegion(region)"
          />
        </div>

        <div
          v-if="childRegions.length > 0"
          class="wm-filter-sheet__sub-regions"
          role="group"
          aria-label="하위 지역 선택"
        >
          <UiChip
            v-for="child in childRegions"
            :key="child.id"
            :label="child.name"
            :value="child.id"
            size="small"
            tone="brand"
            variant="outlined"
            :selected="draftRegionId === child.id"
            :show-checkmark="false"
            :data-region-id="child.id"
            @click="handleSelectChildRegion(child)"
          />
        </div>
        <p v-else-if="loadingRegions" class="wm-filter-sheet__hint">지역 정보를 불러오는 중...</p>
      </section>

      <section class="wm-filter-sheet__section" aria-labelledby="trade-filter-price">
        <h3 id="trade-filter-price" class="wm-filter-sheet__heading">가격 범위 (원)</h3>
        <div class="wm-filter-sheet__price-inputs">
          <UiTextField
            v-model="draftMinPrice"
            label="최소 가격"
            placeholder="0"
            inputmode="numeric"
            size="small"
            data-testid="trade-min-price-input"
            @update:model-value="priceError = null"
          />
          <UiTextField
            v-model="draftMaxPrice"
            label="최대 가격"
            placeholder="제한 없음"
            inputmode="numeric"
            size="small"
            data-testid="trade-max-price-input"
            @update:model-value="priceError = null"
          />
        </div>
        <p
          v-if="priceError"
          class="wm-filter-sheet__error"
          role="alert"
          data-testid="trade-price-error"
        >
          {{ priceError }}
        </p>
      </section>

      <section class="wm-filter-sheet__section">
        <UiSwitch
          v-model="draftExcludeCompleted"
          label="거래 완료된 글 제외"
          hint="거래 가능 및 예약 중 물품만 표시합니다."
          data-testid="trade-exclude-completed-switch"
        />
      </section>
    </div>

    <template #footer>
      <div class="wm-filter-sheet__footer">
        <UiButton
          variant="outlined"
          tone="neutral"
          data-testid="trade-filter-reset"
          @click="handleResetDraft"
        >
          초기화
        </UiButton>
        <UiButton
          variant="solid"
          tone="brand"
          full-width
          data-testid="trade-filter-apply"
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

.wm-filter-sheet__heading-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-filter-sheet__heading {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-filter-sheet__selected-tag {
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-sub);
  font-weight: 600;
}

.wm-filter-sheet__chips,
.wm-filter-sheet__sub-regions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
}

.wm-filter-sheet__sub-regions {
  padding-top: var(--wm-space-2);
  border-top: 1px dashed var(--wm-color-line);
}

.wm-filter-sheet__price-inputs {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--wm-space-3);
}

.wm-filter-sheet__hint {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-sub);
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
