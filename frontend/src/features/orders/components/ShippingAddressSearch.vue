<script setup lang="ts">
import { nextTick, ref, watch } from 'vue';
import { UiBottomSheet, UiButton } from '../../../components/ui';
import { loadKakaoPostcodeScript, type KakaoPostcodeData } from '../../auth/utils/addressSearch';

const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ select: [address: { road_address: string; postal_code: string }] }>();
const host = ref<HTMLElement | null>(null);
const error = ref('');
const loading = ref(false);
let generation = 0;

function handleComplete(data: KakaoPostcodeData, current: number) {
  if (current !== generation || !open.value) return;
  const road = (data.roadAddress || data.autoRoadAddress || '').trim();
  const zonecode = (data.zonecode ?? '').trim();
  if (!road || !/^[0-9]{5}$/.test(zonecode)) {
    error.value = '도로명 주소가 있는 검색 결과를 선택해 주세요.';
    return;
  }
  emit('select', { road_address: road, postal_code: zonecode });
  open.value = false;
}

async function showSearch() {
  const current = ++generation;
  loading.value = true;
  error.value = '';
  try {
    const Postcode = await loadKakaoPostcodeScript();
    if (current !== generation || !open.value) return;
    loading.value = false;
    await nextTick();
    if (current !== generation || !open.value || !host.value) return;
    host.value.replaceChildren();
    new Postcode({
      oncomplete(data: KakaoPostcodeData) {
        handleComplete(data, current);
      },
      width: '100%',
      height: '100%',
    }).embed(host.value, { autoClose: false });
  } catch {
    if (current === generation)
      error.value = '주소 검색을 불러오지 못했어요. 네트워크를 확인하고 다시 시도해 주세요.';
  } finally {
    if (current === generation) loading.value = false;
  }
}

async function openPopup() {
  const current = generation;
  error.value = '';
  try {
    const Postcode = await loadKakaoPostcodeScript();
    if (current !== generation || !open.value) return;
    new Postcode({
      oncomplete(data: KakaoPostcodeData) {
        handleComplete(data, current);
      },
    }).open({ popupTitle: '도로명 주소 검색' });
  } catch {
    if (current === generation)
      error.value = '주소 검색을 불러오지 못했어요. 네트워크를 확인하고 다시 시도해 주세요.';
  }
}

watch(
  open,
  (value) => {
    if (value) void showSearch();
    else {
      generation++;
      host.value?.replaceChildren();
    }
  },
  { flush: 'post' },
);
</script>

<template>
  <UiBottomSheet
    v-model:open="open"
    title="도로명 주소 검색"
    close-label="주소 검색 닫기"
    height="full"
  >
    <div class="wm-shipping-search-wrap">
      <UiButton
        tone="neutral"
        variant="outlined"
        size="small"
        block
        data-testid="shipping-search-popup"
        @click="openPopup"
      >
        새 창으로 주소 검색
      </UiButton>
      <p v-if="loading" role="status">주소 검색을 불러오고 있어요.</p>
      <p v-if="error" role="alert">{{ error }}</p>
      <UiButton v-if="error" @click="showSearch">다시 불러오기</UiButton>
      <div ref="host" class="wm-shipping-search" data-testid="shipping-search-host" />
    </div>
  </UiBottomSheet>
</template>

<style scoped>
.wm-shipping-search-wrap {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-shipping-search {
  width: 100%;
  height: 460px;
  touch-action: auto;
}
</style>
