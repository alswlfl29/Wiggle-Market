<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { UiBottomSheet, UiButton, UiChip } from '../../../components/ui';
import RegionSearchSheet from '../../auth/components/RegionSearchSheet.vue';
import type { SelectedRegion } from '../../auth/types';
import { fetchExploreRegions } from '../../explore/api/exploreApi';
import type { ExploreRegionItem } from '../../explore/types';
import { isApiError } from '../../../types/apiError';
import { resolveTradeRegion } from '../api/tradeWriteApi';
import { formatTradeRegion } from '../utils/tradeDetailState';

export interface SelectedTradeRegion {
  id: string;
  label: string;
}

export interface TradeRegionPickerSheetProps {
  open: boolean;
  selectedRegionId?: string;
  selectedRegionLabel?: string;
}

const props = withDefaults(defineProps<TradeRegionPickerSheetProps>(), {
  selectedRegionId: '',
  selectedRegionLabel: '',
});

const emit = defineEmits<{
  'update:open': [value: boolean];
  select: [region: SelectedTradeRegion];
}>();

const kakaoSheetOpen = ref(false);
const resolving = ref(false);
const loadingRegions = ref(false);
const errorMessage = ref<string | null>(null);

const sidoList = ref<ExploreRegionItem[]>([]);
const sigunguList = ref<ExploreRegionItem[]>([]);
const dongList = ref<ExploreRegionItem[]>([]);

const selectedSido = ref<ExploreRegionItem | null>(null);
const selectedSigungu = ref<ExploreRegionItem | null>(null);
const selectedDong = ref<ExploreRegionItem | null>(null);

const canConfirmManual = computed(() => Boolean(selectedDong.value || selectedSigungu.value));

const manualPreviewLabel = computed(() => {
  const parts = [
    selectedSido.value?.name,
    selectedSigungu.value?.name,
    selectedDong.value?.name,
  ].filter(Boolean);
  return parts.join(' ');
});

async function loadSidoList() {
  if (sidoList.value.length > 0) {
    return;
  }
  loadingRegions.value = true;
  errorMessage.value = null;
  try {
    sidoList.value = await fetchExploreRegions(null);
  } catch {
    errorMessage.value =
      '지역 목록을 불러오지 못했어요. 주소 검색을 이용하거나 다시 시도해 주세요.';
  } finally {
    loadingRegions.value = false;
  }
}

async function handleSelectSido(sido: ExploreRegionItem) {
  selectedSido.value = sido;
  selectedSigungu.value = null;
  selectedDong.value = null;
  sigunguList.value = [];
  dongList.value = [];
  errorMessage.value = null;
  loadingRegions.value = true;
  try {
    sigunguList.value = await fetchExploreRegions(sido.id);
  } catch {
    errorMessage.value = '시군구 목록을 불러오지 못했어요.';
  } finally {
    loadingRegions.value = false;
  }
}

async function handleSelectSigungu(sigungu: ExploreRegionItem) {
  selectedSigungu.value = sigungu;
  selectedDong.value = null;
  dongList.value = [];
  errorMessage.value = null;
  loadingRegions.value = true;
  try {
    dongList.value = await fetchExploreRegions(sigungu.id);
  } catch {
    // 하위 동 목록이 없거나 실패해도 시군구 단위로 확정 가능
    dongList.value = [];
  } finally {
    loadingRegions.value = false;
  }
}

function handleSelectDong(dong: ExploreRegionItem) {
  selectedDong.value = dong;
  errorMessage.value = null;
}

function handleConfirmManual() {
  const target = selectedDong.value ?? selectedSigungu.value;
  if (!target) {
    errorMessage.value = '시군구 또는 동 단위의 거래 지역을 선택해 주세요.';
    return;
  }
  emit('select', {
    id: target.id,
    label: manualPreviewLabel.value || target.name,
  });
  emit('update:open', false);
}

async function handleKakaoSelect(region: SelectedRegion) {
  resolving.value = true;
  errorMessage.value = null;
  try {
    const resolved = await resolveTradeRegion(region.regionCode, region.regionLevel);
    emit('select', {
      id: resolved.id,
      label: formatTradeRegion(resolved) || region.displayName,
    });
    emit('update:open', false);
  } catch (error) {
    if (isApiError(error) && error.message) {
      errorMessage.value = error.message;
    } else {
      errorMessage.value =
        '선택한 주소의 지역 코드를 확인하지 못했어요. 아래 지역 목록에서 직접 선택해 주세요.';
    }
  } finally {
    resolving.value = false;
  }
}

watch(
  () => props.open,
  (isOpen) => {
    if (!isOpen) {
      return;
    }
    errorMessage.value = null;
    void loadSidoList();
  },
);
</script>

<template>
  <UiBottomSheet
    :open="open"
    title="거래 지역 선택"
    height="fixed"
    data-testid="trade-region-picker-sheet"
    @update:open="emit('update:open', $event)"
  >
    <div class="wm-region-picker">
      <section class="wm-region-picker__search-box">
        <p class="wm-region-picker__desc">
          주소 검색으로 시군구·동을 찾거나 아래 목록에서 거래 지역을 선택해 주세요.
        </p>
        <UiButton
          type="button"
          variant="outlined"
          tone="brand"
          size="medium"
          full-width
          :loading="resolving"
          loading-label="지역 확인 중"
          data-testid="trade-region-kakao-button"
          @click="kakaoSheetOpen = true"
        >
          주소 검색으로 찾기
        </UiButton>
      </section>

      <div
        v-if="errorMessage"
        class="wm-region-picker__error"
        role="alert"
        data-testid="trade-region-picker-error"
      >
        {{ errorMessage }}
      </div>

      <section class="wm-region-picker__section" aria-label="시도 선택">
        <h3 class="wm-region-picker__heading">시·도</h3>
        <div class="wm-region-picker__chips" data-testid="trade-region-sido-list">
          <UiChip
            v-for="sido in sidoList"
            :key="sido.id"
            :label="sido.name"
            :value="sido.id"
            size="small"
            tone="brand"
            variant="filled"
            :selected="selectedSido?.id === sido.id"
            :show-checkmark="false"
            :data-testid="`trade-region-sido-${sido.id}`"
            @click="handleSelectSido(sido)"
          />
        </div>
      </section>

      <section
        v-if="selectedSido"
        class="wm-region-picker__section"
        aria-label="시군구 선택"
        data-testid="trade-region-sigungu-section"
      >
        <h3 class="wm-region-picker__heading">시·군·구</h3>
        <div class="wm-region-picker__chips" data-testid="trade-region-sigungu-list">
          <UiChip
            v-for="sigungu in sigunguList"
            :key="sigungu.id"
            :label="sigungu.name"
            :value="sigungu.id"
            size="small"
            tone="brand"
            variant="outlined"
            :selected="selectedSigungu?.id === sigungu.id"
            :show-checkmark="false"
            :data-testid="`trade-region-sigungu-${sigungu.id}`"
            @click="handleSelectSigungu(sigungu)"
          />
        </div>
      </section>

      <section
        v-if="selectedSigungu && dongList.length > 0"
        class="wm-region-picker__section"
        aria-label="읍면동 선택"
        data-testid="trade-region-dong-section"
      >
        <h3 class="wm-region-picker__heading">읍·면·동 (선택)</h3>
        <div class="wm-region-picker__chips" data-testid="trade-region-dong-list">
          <UiChip
            :label="`${selectedSigungu.name} 전체`"
            :value="selectedSigungu.id"
            size="small"
            tone="brand"
            variant="outlined"
            :selected="selectedDong === null"
            :show-checkmark="false"
            @click="selectedDong = null"
          />
          <UiChip
            v-for="dong in dongList"
            :key="dong.id"
            :label="dong.name"
            :value="dong.id"
            size="small"
            tone="brand"
            variant="outlined"
            :selected="selectedDong?.id === dong.id"
            :show-checkmark="false"
            :data-testid="`trade-region-dong-${dong.id}`"
            @click="handleSelectDong(dong)"
          />
        </div>
      </section>

      <p v-if="loadingRegions" class="wm-region-picker__hint">지역 목록을 불러오는 중...</p>
    </div>

    <template #footer>
      <div class="wm-region-picker__footer">
        <p v-if="manualPreviewLabel" class="wm-region-picker__preview">
          선택 지역: <strong>{{ manualPreviewLabel }}</strong>
        </p>
        <UiButton
          type="button"
          variant="solid"
          tone="brand"
          size="large"
          full-width
          :disabled="!canConfirmManual || resolving"
          data-testid="trade-region-confirm-button"
          @click="handleConfirmManual"
        >
          이 지역으로 선택
        </UiButton>
      </div>
    </template>
  </UiBottomSheet>

  <RegionSearchSheet
    v-model:open="kakaoSheetOpen"
    sheet-title="거래 지역 주소 검색"
    @select="handleKakaoSelect"
  />
</template>

<style scoped>
.wm-region-picker {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-region-picker__search-box {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-region-picker__desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-region-picker__error {
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-error-surface);
  color: var(--wm-color-error);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-region-picker__section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-region-picker__heading {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-region-picker__chips {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
}

.wm-region-picker__hint {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-sub);
}

.wm-region-picker__footer {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-region-picker__preview {
  margin: 0;
  font-size: var(--wm-text-label-size);
  color: var(--wm-color-ink);
}
</style>
