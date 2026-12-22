<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import type { TradeFileSummary } from '../types';
import { isSafeTradeImageUrl } from '../utils/tradeDetailState';

const MAX_GALLERY_IMAGES = 10;

const props = defineProps<{
  images?: TradeFileSummary[] | null;
  fallbackImage?: TradeFileSummary | null;
  title: string;
}>();

const normalizedImages = computed<TradeFileSummary[]>(() => {
  const list = props.images && props.images.length > 0 ? props.images : [];
  if (list.length > 0) {
    return list.slice(0, MAX_GALLERY_IMAGES);
  }
  return props.fallbackImage ? [props.fallbackImage] : [];
});

const currentIndex = ref(0);
const failedIds = reactive<Record<string, boolean>>({});
const retryTokens = reactive<Record<string, number>>({});

watch(
  () => normalizedImages.value.map((item) => item.id).join(','),
  () => {
    currentIndex.value = 0;
  },
);

const currentImage = computed<TradeFileSummary | null>(
  () => normalizedImages.value[currentIndex.value] ?? null,
);
const totalCount = computed(() => normalizedImages.value.length);
const hasMultiple = computed(() => totalCount.value > 1);

function getImageSrc(image: TradeFileSummary): string | null {
  if (!isSafeTradeImageUrl(image.content_url)) {
    return null;
  }
  const token = retryTokens[image.id];
  if (!token) {
    return image.content_url;
  }
  const separator = image.content_url.includes('?') ? '&' : '?';
  return `${image.content_url}${separator}retry=${token}`;
}

function isImageFailed(image: TradeFileSummary): boolean {
  return Boolean(failedIds[image.id]) || !isSafeTradeImageUrl(image.content_url);
}

function handleImageError(imageId: string) {
  failedIds[imageId] = true;
}

function retryImage(imageId: string) {
  failedIds[imageId] = false;
  retryTokens[imageId] = (retryTokens[imageId] ?? 0) + 1;
}

function goPrev() {
  if (!hasMultiple.value) {
    return;
  }
  currentIndex.value = (currentIndex.value - 1 + totalCount.value) % totalCount.value;
}

function goNext() {
  if (!hasMultiple.value) {
    return;
  }
  currentIndex.value = (currentIndex.value + 1) % totalCount.value;
}

function selectIndex(index: number) {
  if (index < 0 || index >= totalCount.value) {
    return;
  }
  currentIndex.value = index;
}

function handleKeydown(event: KeyboardEvent) {
  if (!hasMultiple.value) {
    return;
  }
  if (event.key === 'ArrowLeft') {
    event.preventDefault();
    goPrev();
  } else if (event.key === 'ArrowRight') {
    event.preventDefault();
    goNext();
  }
}
</script>

<template>
  <section
    class="wm-trade-gallery"
    aria-roledescription="carousel"
    :aria-label="`${title} 물품 사진 갤러리`"
    data-testid="trade-image-gallery"
    @keydown="handleKeydown"
  >
    <div class="wm-trade-gallery__stage">
      <template v-if="currentImage">
        <div
          v-if="isImageFailed(currentImage)"
          class="wm-trade-gallery__fallback"
          role="img"
          :aria-label="`${title} 사진 ${currentIndex + 1} 불러오기 실패`"
          data-testid="trade-gallery-fallback"
        >
          <span class="wm-trade-gallery__fallback-title">사진을 불러올 수 없어요</span>
          <span class="wm-trade-gallery__fallback-sub">
            네트워크 상태를 확인한 뒤 다시 시도해 주세요.
          </span>
          <button
            v-if="isSafeTradeImageUrl(currentImage.content_url)"
            type="button"
            class="wm-trade-gallery__retry"
            @click="retryImage(currentImage.id)"
          >
            다시 불러오기
          </button>
        </div>
        <img
          v-else
          :key="`${currentImage.id}-${retryTokens[currentImage.id] ?? 0}`"
          :src="getImageSrc(currentImage) ?? undefined"
          :alt="`${title} 사진 ${currentIndex + 1} / ${totalCount}`"
          class="wm-trade-gallery__image"
          data-testid="trade-gallery-main-image"
          @error="handleImageError(currentImage.id)"
        />
      </template>

      <div
        v-else
        class="wm-trade-gallery__fallback"
        role="img"
        :aria-label="`${title} 등록된 사진 없음`"
        data-testid="trade-gallery-empty"
      >
        <span class="wm-trade-gallery__fallback-title">등록된 사진이 없어요</span>
      </div>

      <template v-if="hasMultiple">
        <button
          type="button"
          class="wm-trade-gallery__nav wm-trade-gallery__nav--prev"
          aria-label="이전 사진"
          data-testid="trade-gallery-prev"
          @click="goPrev"
        >
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true">
            <path
              d="M15 6l-6 6 6 6"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </button>

        <button
          type="button"
          class="wm-trade-gallery__nav wm-trade-gallery__nav--next"
          aria-label="다음 사진"
          data-testid="trade-gallery-next"
          @click="goNext"
        >
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true">
            <path
              d="M9 6l6 6-6 6"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </button>

        <span
          class="wm-trade-gallery__counter"
          aria-live="polite"
          data-testid="trade-gallery-counter"
        >
          {{ currentIndex + 1 }} / {{ totalCount }}
        </span>
      </template>
    </div>

    <div
      v-if="hasMultiple"
      class="wm-trade-gallery__thumbs"
      role="tablist"
      aria-label="물품 사진 선택"
      data-testid="trade-gallery-thumbs"
    >
      <button
        v-for="(image, idx) in normalizedImages"
        :key="image.id"
        type="button"
        role="tab"
        class="wm-trade-gallery__thumb"
        :class="{ 'wm-trade-gallery__thumb--active': idx === currentIndex }"
        :aria-selected="idx === currentIndex ? 'true' : 'false'"
        :aria-label="`${idx + 1}번 사진 보기`"
        @click="selectIndex(idx)"
      >
        <span
          v-if="isImageFailed(image)"
          class="wm-trade-gallery__thumb-fallback"
          aria-hidden="true"
        >
          !
        </span>
        <img
          v-else
          :src="getImageSrc(image) ?? undefined"
          alt=""
          class="wm-trade-gallery__thumb-image"
          @error="handleImageError(image.id)"
        />
      </button>
    </div>
  </section>
</template>

<style scoped>
.wm-trade-gallery {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-trade-gallery__stage {
  position: relative;
  width: 100%;
  aspect-ratio: 4 / 3;
  border-radius: var(--wm-radius-card);
  overflow: hidden;
  background-color: var(--wm-color-gray);
}

.wm-trade-gallery__image {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-trade-gallery__fallback {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--wm-space-2);
  padding: var(--wm-space-4);
  box-sizing: border-box;
  text-align: center;
  background-color: var(--wm-color-gray);
  color: var(--wm-color-sub);
}

.wm-trade-gallery__fallback-title {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-trade-gallery__fallback-sub {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-gallery__retry {
  margin-top: var(--wm-space-1);
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-4);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-white);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  font-weight: 600;
  cursor: pointer;
}

.wm-trade-gallery__retry:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-trade-gallery__nav {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  width: var(--wm-touch-min);
  height: var(--wm-touch-min);
  border: 0;
  border-radius: var(--wm-radius-full);
  background-color: rgba(34, 34, 34, 0.56);
  color: var(--wm-color-white);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.wm-trade-gallery__nav:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-trade-gallery__nav--prev {
  left: var(--wm-space-2);
}

.wm-trade-gallery__nav--next {
  right: var(--wm-space-2);
}

.wm-trade-gallery__counter {
  position: absolute;
  right: var(--wm-space-3);
  bottom: var(--wm-space-3);
  padding: 2px 10px;
  border-radius: var(--wm-radius-full);
  background-color: rgba(34, 34, 34, 0.72);
  color: var(--wm-color-white);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
}

.wm-trade-gallery__thumbs {
  display: flex;
  gap: var(--wm-space-2);
  overflow-x: auto;
  padding-bottom: var(--wm-space-1);
}

.wm-trade-gallery__thumb {
  flex: 0 0 auto;
  width: 52px;
  height: 52px;
  padding: 0;
  border: 2px solid transparent;
  border-radius: var(--wm-radius-sm);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  cursor: pointer;
}

.wm-trade-gallery__thumb--active {
  border-color: var(--wm-color-brand-primary);
}

.wm-trade-gallery__thumb:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-trade-gallery__thumb-image {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-trade-gallery__thumb-fallback {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--wm-text-label-size);
  font-weight: 700;
  color: var(--wm-color-error);
}
</style>
