<script setup lang="ts">
import { nextTick, ref, watch } from 'vue';
import { UiBottomSheet, UiButton } from '../../../components/ui';
import type { SelectedAddress, SelectedRegion } from '../types';
import {
  loadKakaoPostcodeScript,
  mapKakaoPostcodeToAddressItem,
  type KakaoPostcodeData,
} from '../utils/addressSearch';
import { extractSelectedRegionFromAddress } from '../utils/returnTo';

export interface RegionSearchSheetProps {
  open: boolean;
  sheetTitle?: string;
  heading?: string;
  guideDescription?: string;
  requirePostalCode?: boolean;
}

const props = withDefaults(defineProps<RegionSearchSheetProps>(), {
  sheetTitle: '활동지역 검색',
  heading: '활동지역을 찾아주세요',
  guideDescription: '선택한 주소의 동 단위 지역을 활동지역으로 사용해요.',
  requirePostalCode: false,
});

const emit = defineEmits<{
  'update:open': [value: boolean];
  select: [region: SelectedRegion];
  selectAddress: [address: SelectedAddress];
}>();

const postcodeHost = ref<HTMLElement | null>(null);
const loading = ref(false);
const loadFailed = ref(false);
const searchError = ref<string | null>(null);
let generation = 0;

function handlePostcodeComplete(data: KakaoPostcodeData, current: number) {
  if (current !== generation || !props.open) {
    return;
  }
  const mapped = mapKakaoPostcodeToAddressItem(data);
  const region = extractSelectedRegionFromAddress(mapped);
  if (!region) {
    searchError.value =
      '선택한 주소에서 활동지역 정보를 확인할 수 없어요. 다른 주소를 선택해 주세요.';
    return;
  }
  if (props.requirePostalCode && (!mapped.roadAddress || !/^\d{5}$/.test(mapped.zonecode))) {
    searchError.value = '도로명 주소와 우편번호가 있는 검색 결과를 선택해 주세요.';
    return;
  }

  emit('select', region);
  emit('selectAddress', {
    ...region,
    postalCode: mapped.zonecode,
    roadAddress: mapped.roadAddress,
  });
  emit('update:open', false);
}

async function mountKakaoPostcode() {
  const current = ++generation;
  loading.value = true;
  loadFailed.value = false;
  searchError.value = null;

  try {
    const Postcode = await loadKakaoPostcodeScript();
    if (current !== generation || !props.open) {
      return;
    }
    loading.value = false;
    await nextTick();
    if (current !== generation || !props.open || !postcodeHost.value) {
      return;
    }

    postcodeHost.value.replaceChildren();
    new Postcode({
      oncomplete(data: KakaoPostcodeData) {
        handlePostcodeComplete(data, current);
      },
      width: '100%',
      height: '100%',
    }).embed(postcodeHost.value, { autoClose: false });
  } catch {
    if (current === generation) {
      loadFailed.value = true;
      searchError.value =
        '카카오 주소 검색을 불러오지 못했어요. 네트워크를 확인하고 다시 시도해 주세요.';
    }
  } finally {
    if (current === generation) {
      loading.value = false;
    }
  }
}

async function handleOpenPopup() {
  const current = generation;
  searchError.value = null;
  try {
    const Postcode = await loadKakaoPostcodeScript();
    if (current !== generation || !props.open) {
      return;
    }
    new Postcode({
      oncomplete(data: KakaoPostcodeData) {
        handlePostcodeComplete(data, current);
      },
    }).open({ popupTitle: props.sheetTitle });
  } catch {
    if (current === generation) {
      loadFailed.value = true;
      searchError.value =
        '카카오 주소 검색을 불러오지 못했어요. 네트워크를 확인하고 다시 시도해 주세요.';
    }
  }
}

watch(
  () => props.open,
  (isOpen) => {
    if (isOpen) {
      void mountKakaoPostcode();
    } else {
      generation++;
      loading.value = false;
      loadFailed.value = false;
      searchError.value = null;
      postcodeHost.value?.replaceChildren();
    }
  },
  { immediate: true, flush: 'post' },
);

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
        <p class="wm-region-search__desc">{{ guideDescription }}</p>
      </div>

      <UiButton
        tone="neutral"
        variant="outlined"
        size="small"
        block
        data-testid="region-search-popup"
        @click="handleOpenPopup"
      >
        새 창으로 주소 검색
      </UiButton>

      <p
        v-if="loading"
        class="wm-region-search__status"
        role="status"
        data-testid="region-search-loading"
      >
        카카오 주소 검색을 불러오고 있어요.
      </p>

      <div v-if="searchError" class="wm-region-search__error-box">
        <p class="wm-region-search__error" role="alert" data-testid="region-search-error">
          {{ searchError }}
        </p>
        <UiButton
          v-if="loadFailed"
          tone="brand"
          variant="outlined"
          size="small"
          block
          data-testid="region-search-retry"
          @click="mountKakaoPostcode"
        >
          다시 불러오기
        </UiButton>
      </div>

      <div ref="postcodeHost" class="wm-region-search__host" data-testid="region-search-host" />
    </div>
  </UiBottomSheet>
</template>

<style scoped>
.wm-region-search {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  height: 100%;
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

.wm-region-search__status {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-region-search__error-box {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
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

.wm-region-search__host {
  width: 100%;
  min-height: 460px;
  flex: 1;
  touch-action: auto;
}
</style>
