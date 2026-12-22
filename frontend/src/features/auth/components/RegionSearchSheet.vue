<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { UiBottomSheet, UiButton, UiSearchField } from '../../../components/ui';
import type { AddressSearchResultItem, SelectedAddress, SelectedRegion } from '../types';
import {
  defaultAddressSearchProvider,
  isKakaoPostcodeAvailable,
  mapKakaoPostcodeToAddressItem,
  type AddressSearchProvider,
} from '../utils/addressSearch';
import { extractSelectedRegionFromAddress } from '../utils/returnTo';

export interface RegionSearchSheetProps {
  open: boolean;
  searchProvider?: AddressSearchProvider;
  sheetTitle?: string;
  heading?: string;
  guideDescription?: string;
  confirmLabel?: string;
}

const props = withDefaults(defineProps<RegionSearchSheetProps>(), {
  searchProvider: undefined,
  sheetTitle: '활동지역 검색',
  heading: '활동지역을 찾아주세요',
  guideDescription: '선택한 주소의 동 단위 지역을 활동지역으로 사용해요.',
  confirmLabel: '이 활동지역 선택',
});

const emit = defineEmits<{
  'update:open': [value: boolean];
  select: [region: SelectedRegion];
  selectAddress: [address: SelectedAddress];
}>();

const query = ref('');
const hasSearched = ref(false);
const searching = ref(false);
const searchError = ref<string | null>(null);
const results = ref<AddressSearchResultItem[]>([]);
const selectedItemId = ref<string | null>(null);

const kakaoAvailable = computed(() => isKakaoPostcodeAvailable());

const selectedItem = computed(
  () => results.value.find((item) => item.id === selectedItemId.value) ?? null,
);

const selectedRegionPreview = computed(() =>
  selectedItem.value ? extractSelectedRegionFromAddress(selectedItem.value) : null,
);

const canConfirm = computed(() => selectedRegionPreview.value !== null && !searching.value);

watch(
  () => props.open,
  (isOpen) => {
    if (!isOpen) {
      query.value = '';
      hasSearched.value = false;
      searching.value = false;
      searchError.value = null;
      results.value = [];
      selectedItemId.value = null;
    }
  },
);

async function runSearch(rawKeyword?: string) {
  const keyword = (rawKeyword ?? query.value).trim();
  query.value = keyword;

  if (!keyword) {
    searchError.value = '도로명, 건물명 또는 지번을 입력해 주세요.';
    return;
  }

  searching.value = true;
  searchError.value = null;
  hasSearched.value = true;
  selectedItemId.value = null;

  try {
    const provider = props.searchProvider ?? defaultAddressSearchProvider;
    const found = await provider(keyword);
    results.value = found;
  } catch {
    results.value = [];
    searchError.value = '주소를 검색하지 못했어요. 잠시 후 다시 시도해 주세요.';
  } finally {
    searching.value = false;
  }
}

function handleOpenKakaoPostcode() {
  if (typeof window === 'undefined' || !window.daum?.Postcode) {
    return;
  }
  const postcode = new window.daum.Postcode({
    oncomplete(data) {
      const mapped = mapKakaoPostcodeToAddressItem(data);
      const region = extractSelectedRegionFromAddress(mapped);
      if (!region) {
        searchError.value = '선택한 주소에서 활동지역 정보를 확인할 수 없어요.';
        return;
      }
      emit('select', region);
      emit('selectAddress', {
        ...region,
        postalCode: mapped.zonecode,
        roadAddress: mapped.roadAddress,
      });
      emit('update:open', false);
    },
  });
  postcode.open();
}

function handleSelectItem(item: AddressSearchResultItem) {
  selectedItemId.value = item.id;
  searchError.value = null;
}

function handleConfirmSelection() {
  if (!selectedRegionPreview.value || !selectedItem.value) {
    return;
  }
  emit('select', selectedRegionPreview.value);
  emit('selectAddress', {
    ...selectedRegionPreview.value,
    postalCode: selectedItem.value.zonecode,
    roadAddress: selectedItem.value.roadAddress,
  });
  emit('update:open', false);
}

function handleOpenChange(nextOpen: boolean) {
  emit('update:open', nextOpen);
}
</script>

<template>
  <UiBottomSheet
    :open="open"
    :title="sheetTitle"
    height="full"
    :close-label="`${sheetTitle} 닫기`"
    @update:open="handleOpenChange"
  >
    <div class="wm-region-search" data-testid="region-search-sheet">
      <div class="wm-region-search__intro">
        <h3 class="wm-region-search__heading">{{ heading }}</h3>
        <p class="wm-region-search__desc">도로명, 건물명 또는 지번을 입력해 주세요.</p>
      </div>

      <div class="wm-region-search__controls">
        <UiSearchField
          v-model="query"
          placeholder="예: 테헤란로 212"
          aria-label="활동지역 주소 검색"
          :prevent-duplicate-submit="false"
          data-testid="region-search-input"
          @search="runSearch"
        />

        <UiButton
          tone="brand"
          variant="solid"
          size="large"
          block
          :loading="searching"
          data-testid="region-search-submit"
          @click="runSearch()"
        >
          주소 검색
        </UiButton>

        <UiButton
          v-if="kakaoAvailable"
          tone="neutral"
          variant="outlined"
          size="small"
          block
          data-testid="region-search-kakao"
          @click="handleOpenKakaoPostcode"
        >
          카카오 주소 검색으로 찾기
        </UiButton>
      </div>

      <p
        v-if="searchError"
        class="wm-region-search__error"
        role="alert"
        data-testid="region-search-error"
      >
        {{ searchError }}
      </p>

      <div v-if="!hasSearched" class="wm-region-search__guide" data-testid="region-search-guide">
        <p class="wm-region-search__guide-title">주소를 검색해 주세요</p>
        <p class="wm-region-search__guide-desc">
          {{ guideDescription }}
        </p>
      </div>

      <div
        v-else-if="!searching && results.length === 0 && !searchError"
        class="wm-region-search__guide"
        data-testid="region-search-empty"
      >
        <p class="wm-region-search__guide-title">검색 결과가 없어요</p>
        <p class="wm-region-search__guide-desc">
          도로명, 건물명 또는 동 이름으로 다시 검색해 주세요.
        </p>
      </div>

      <div v-else-if="results.length > 0" class="wm-region-search__results">
        <p class="wm-region-search__count" data-testid="region-search-count">
          검색 결과 {{ results.length }}건
        </p>

        <ul class="wm-region-search__list" role="listbox" aria-label="주소 검색 결과">
          <li v-for="item in results" :key="item.id">
            <button
              type="button"
              class="wm-region-search__item"
              :class="{ 'wm-region-search__item--selected': selectedItemId === item.id }"
              role="option"
              :aria-selected="selectedItemId === item.id ? 'true' : 'false'"
              :data-testid="`region-result-${item.id}`"
              @click="handleSelectItem(item)"
            >
              <span class="wm-region-search__road">{{ item.roadAddress }}</span>
              <span class="wm-region-search__meta">{{ item.zonecode }}</span>
              <span class="wm-region-search__meta">
                지번: {{ item.bname || item.sigungu }}
                <template v-if="item.jibunAddress"> ({{ item.jibunAddress }})</template>
              </span>
            </button>
          </li>
        </ul>
      </div>
    </div>

    <template #footer>
      <UiButton
        tone="brand"
        variant="solid"
        size="large"
        block
        :disabled="!canConfirm"
        data-testid="region-search-confirm"
        @click="handleConfirmSelection"
      >
        {{ selectedRegionPreview ? confirmLabel : '주소 선택' }}
      </UiButton>
    </template>
  </UiBottomSheet>
</template>

<style scoped>
.wm-region-search {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-region-search__intro {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-region-search__heading {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-region-search__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-region-search__controls {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-region-search__error {
  margin: 0;
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-error-surface);
  color: var(--wm-color-error);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-region-search__guide {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  padding-top: var(--wm-space-2);
}

.wm-region-search__guide-title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-region-search__guide-desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-region-search__results {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-region-search__count {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-region-search__list {
  display: flex;
  flex-direction: column;
  margin: 0;
  padding: 0;
  list-style: none;
}

.wm-region-search__item {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-1);
  width: 100%;
  padding: var(--wm-space-3);
  border: 1px solid transparent;
  border-bottom-color: var(--wm-color-line);
  border-radius: var(--wm-radius-md);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition:
    background-color var(--wm-transition-fast),
    border-color var(--wm-transition-fast);
}

.wm-region-search__item:hover {
  background-color: var(--wm-color-soft);
}

.wm-region-search__item:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-region-search__item--selected {
  border-color: var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
}

.wm-region-search__road {
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-region-search__meta {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}
</style>
