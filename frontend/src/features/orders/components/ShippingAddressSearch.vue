<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { UiButton } from '../../../components/ui';
import { lockBodyScroll } from '../../../components/ui/overlay';
import { loadKakaoPostcodeScript, type KakaoPostcodeData } from '../../auth/utils/addressSearch';

const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ select: [address: { road_address: string; postal_code: string }] }>();

const postcodeHost = ref<HTMLElement | null>(null);
const loading = ref(false);
const loadFailed = ref(false);
const searchError = ref<string | null>(null);
let generation = 0;
let releaseScrollLock: (() => void) | null = null;

function handleKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape' && open.value) {
    event.preventDefault();
    open.value = false;
  }
}

function attachLayerListeners() {
  if (typeof document === 'undefined') {
    return;
  }
  if (!releaseScrollLock) {
    releaseScrollLock = lockBodyScroll();
  }
  document.addEventListener('keydown', handleKeydown);
}

function detachLayerListeners() {
  if (typeof document !== 'undefined') {
    document.removeEventListener('keydown', handleKeydown);
  }
  if (releaseScrollLock) {
    releaseScrollLock();
    releaseScrollLock = null;
  }
}

function handleComplete(data: KakaoPostcodeData, current: number) {
  if (current !== generation || !open.value) return;
  const road = (data.roadAddress || data.autoRoadAddress || '').trim();
  const zonecode = (data.zonecode ?? '').trim();
  if (!road || !/^[0-9]{5}$/.test(zonecode)) {
    searchError.value = '도로명 주소가 있는 검색 결과를 선택해 주세요.';
    return;
  }
  emit('select', { road_address: road, postal_code: zonecode });
  open.value = false;
}

async function mountKakaoPostcode() {
  const current = ++generation;
  loading.value = true;
  loadFailed.value = false;
  searchError.value = null;

  try {
    const Postcode = await loadKakaoPostcodeScript();
    if (current !== generation || !open.value) return;
    loading.value = false;
    await nextTick();
    if (current !== generation || !open.value || !postcodeHost.value) return;

    postcodeHost.value.replaceChildren();
    new Postcode({
      oncomplete(data: KakaoPostcodeData) {
        handleComplete(data, current);
      },
      width: '100%',
      height: '100%',
    }).embed(postcodeHost.value, { autoClose: false });

    const embeddedFrame = postcodeHost.value.querySelector<HTMLIFrameElement>('iframe');
    embeddedFrame?.focus();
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

watch(
  open,
  (isOpen) => {
    if (isOpen) {
      attachLayerListeners();
      void mountKakaoPostcode();
    } else {
      generation++;
      detachLayerListeners();
      loading.value = false;
      loadFailed.value = false;
      searchError.value = null;
      postcodeHost.value?.replaceChildren();
    }
  },
  { immediate: true, flush: 'post' },
);

onBeforeUnmount(() => {
  generation++;
  detachLayerListeners();
});

function handleClose() {
  open.value = false;
}
</script>

<template>
  <Teleport to="body">
    <div
      v-if="open"
      class="wm-postcode-layer"
      role="dialog"
      aria-modal="true"
      aria-label="도로명 주소 검색"
      data-testid="shipping-search-sheet"
      @click.self="handleClose"
    >
      <div class="wm-postcode-layer__panel">
        <header class="wm-postcode-layer__header">
          <h2 class="wm-postcode-layer__title">도로명 주소 검색</h2>
          <button
            type="button"
            class="wm-postcode-layer__close"
            aria-label="도로명 주소 검색 닫기"
            @click="handleClose"
          >
            ✕
          </button>
        </header>

        <p
          v-if="loading"
          class="wm-postcode-layer__status"
          role="status"
          data-testid="shipping-search-loading"
        >
          카카오 주소 검색을 불러오고 있어요.
        </p>

        <div v-if="searchError" class="wm-postcode-layer__error-box">
          <p class="wm-postcode-layer__error" role="alert" data-testid="shipping-search-error">
            {{ searchError }}
          </p>
          <UiButton
            v-if="loadFailed"
            tone="brand"
            variant="outlined"
            size="small"
            full-width
            data-testid="shipping-search-retry"
            @click="mountKakaoPostcode"
          >
            다시 불러오기
          </UiButton>
        </div>

        <div
          ref="postcodeHost"
          class="wm-postcode-layer__host"
          data-testid="shipping-search-host"
        />
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.wm-postcode-layer {
  position: fixed;
  inset: 0;
  z-index: 2000;
  isolation: isolate;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--wm-space-4);
  background-color: var(--wm-color-overlay);
}

.wm-postcode-layer__panel {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  width: min(500px, 100%);
  height: min(640px, calc(100dvh - 32px));
  border-radius: 16px;
  background-color: var(--wm-color-white);
  box-shadow: var(--wm-shadow-sheet);
  overflow: hidden;
  pointer-events: auto;
}

.wm-postcode-layer__header {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--wm-space-3) var(--wm-space-4);
  border-bottom: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
  flex-shrink: 0;
}

.wm-postcode-layer__title {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-postcode-layer__close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border: 0;
  border-radius: var(--wm-radius-md);
  background: transparent;
  color: var(--wm-color-ink);
  font-size: 18px;
  cursor: pointer;
}

.wm-postcode-layer__status {
  margin: 0;
  padding: var(--wm-space-3) var(--wm-space-4);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-postcode-layer__error-box {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-space-3) var(--wm-space-4);
}

.wm-postcode-layer__error {
  margin: 0;
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-error-surface);
  color: var(--wm-color-error);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-postcode-layer__host {
  position: relative;
  z-index: 10;
  width: 100%;
  min-width: 0;
  flex: 1 1 auto;
  min-height: 0;
  overflow-x: auto;
  overflow-y: hidden;
  -webkit-overflow-scrolling: touch;
  pointer-events: auto;
  touch-action: auto;
}

.wm-postcode-layer__host :deep(iframe) {
  z-index: 10;
  pointer-events: auto;
}

@media (max-width: 639px) {
  .wm-postcode-layer {
    align-items: stretch;
    padding: 0;
  }

  .wm-postcode-layer__panel {
    width: 100%;
    max-width: 100%;
    height: 100dvh;
    max-height: 100dvh;
    border-radius: 0;
    padding-top: env(safe-area-inset-top, 0px);
    padding-bottom: env(safe-area-inset-bottom, 0px);
  }
}
</style>
