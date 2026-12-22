<script setup lang="ts">
import { nextTick, ref, watch } from 'vue';
import { UiBottomSheet, UiButton } from '../../../components/ui';
import type { KakaoPostcodeData } from '../../auth/utils/addressSearch';

const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ select: [address: { road_address: string; postal_code: string }] }>();
const host = ref<HTMLElement | null>(null);
const error = ref('');
const loading = ref(false);
let generation = 0;

type PostcodeProvider = NonNullable<Window['daum']>;
function provider(): PostcodeProvider | undefined {
  const kakao = (window as Window & { kakao?: PostcodeProvider }).kakao;
  return kakao?.Postcode ? kakao : window.daum;
}
async function showSearch() {
  const current = ++generation;
  loading.value = true;
  error.value = '';
  try {
    if (!provider()?.Postcode) {
      await new Promise<void>((resolve, reject) => {
        const script = document.createElement('script');
        const timer = window.setTimeout(() => {
          script.remove();
          reject(new Error('timeout'));
        }, 15000);
        script.src = 'https://t1.kakaocdn.net/mapjsapi/bundle/postcode/prod/postcode.v2.js';
        script.onload = () => {
          clearTimeout(timer);
          resolve();
        };
        script.onerror = () => {
          clearTimeout(timer);
          script.remove();
          reject(new Error('load'));
        };
        document.head.append(script);
      });
    }
    await nextTick();
    const api = provider();
    if (current !== generation || !open.value || !host.value) return;
    if (!api?.Postcode) throw new Error('unavailable');
    host.value.replaceChildren();
    new api.Postcode({
      oncomplete(data: KakaoPostcodeData) {
        if (current !== generation || !open.value) return;
        const road = data.roadAddress?.trim();
        if (!road || !/^[0-9]{5}$/.test(data.zonecode ?? '')) {
          error.value = '도로명 주소가 있는 검색 결과를 선택해 주세요.';
          return;
        }
        emit('select', { road_address: road, postal_code: data.zonecode! });
        open.value = false;
      },
      width: '100%',
      height: '100%',
    }).embed(host.value);
  } catch {
    if (current === generation)
      error.value = '주소 검색을 불러오지 못했어요. 네트워크를 확인하고 다시 시도해 주세요.';
  } finally {
    if (current === generation) loading.value = false;
  }
}
watch(open, (value) => {
  if (value) void showSearch();
  else generation++;
});
</script>

<template>
  <UiBottomSheet
    v-model:open="open"
    title="도로명 주소 검색"
    close-label="주소 검색 닫기"
    height="full"
  >
    <p v-if="loading" role="status">주소 검색을 불러오고 있어요.</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <UiButton v-if="error" @click="showSearch">다시 불러오기</UiButton>
    <div ref="host" class="wm-shipping-search" data-testid="shipping-search-host" />
  </UiBottomSheet>
</template>

<style scoped>
.wm-shipping-search {
  width: 100%;
  height: 460px;
}
</style>
