<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import type { SaleDetail } from '../types';
import { formatKrw, isSafeImageUrl } from '../utils/formatters';

export interface SaleQnaProductCardProps {
  sale: SaleDetail;
  subtitle?: string;
}

const props = withDefaults(defineProps<SaleQnaProductCardProps>(), {
  subtitle: '비공개 문의',
});

const imageFailed = ref(false);

const thumbnailUrl = computed(() => {
  const url =
    props.sale.representative_image?.content_url ?? props.sale.product.gallery?.[0]?.content_url;
  return isSafeImageUrl(url) ? url : null;
});

watch(thumbnailUrl, () => {
  imageFailed.value = false;
});
</script>

<template>
  <section class="wm-qna-product-card" aria-label="문의 대상 상품" data-testid="qna-product-card">
    <div class="wm-qna-product-card__thumb">
      <img
        v-if="thumbnailUrl && !imageFailed"
        :src="thumbnailUrl"
        :alt="sale.title"
        class="wm-qna-product-card__img"
        @error="imageFailed = true"
      />
      <div v-else class="wm-qna-product-card__fallback" aria-hidden="true">이미지 없음</div>
    </div>

    <div class="wm-qna-product-card__info">
      <h2 class="wm-qna-product-card__title">{{ sale.title }}</h2>
      <p class="wm-qna-product-card__meta">{{ sale.seller.display_name }}</p>
      <p class="wm-qna-product-card__meta">{{ subtitle }}</p>
      <p class="wm-qna-product-card__price">{{ formatKrw(sale.unit_price) }}</p>
    </div>
  </section>
</template>

<style scoped>
.wm-qna-product-card {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-4);
  padding-bottom: var(--wm-space-4);
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-qna-product-card__thumb {
  width: 88px;
  height: 88px;
  border-radius: var(--wm-radius-card);
  overflow: hidden;
  background-color: var(--wm-color-soft);
  border: 1px solid var(--wm-color-line);
  flex-shrink: 0;
}

.wm-qna-product-card__img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.wm-qna-product-card__fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  padding: var(--wm-space-2);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-muted);
  text-align: center;
}

.wm-qna-product-card__info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.wm-qna-product-card__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-qna-product-card__meta {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-qna-product-card__price {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}
</style>
