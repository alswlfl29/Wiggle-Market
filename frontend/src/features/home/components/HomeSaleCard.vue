<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import type { HomeSaleSummary } from '../types';
import { formatHomePrice, formatSaleStatusMeta, isSafeHomeImageUrl } from '../utils/homeFormatters';

export interface HomeSaleCardProps {
  sale: HomeSaleSummary;
  serverTime?: string | null;
}

const props = withDefaults(defineProps<HomeSaleCardProps>(), {
  serverTime: null,
});

const imageFailed = ref(false);

const imageUrl = computed(() => {
  const url = props.sale.representative_image?.content_url;
  return isSafeHomeImageUrl(url) ? url! : null;
});

watch(imageUrl, () => {
  imageFailed.value = false;
});

const detailTo = computed(() => `/ticketing/${encodeURIComponent(props.sale.id)}`);
const priceText = computed(() => formatHomePrice(props.sale.unit_price));
const statusMetaText = computed(() => formatSaleStatusMeta(props.sale, props.serverTime));
const isUnavailable = computed(
  () =>
    props.sale.display_status === 'SOLD_OUT' ||
    props.sale.display_status === 'ENDED' ||
    props.sale.display_status === 'RESTRICTED',
);
</script>

<template>
  <article class="wm-home-sale-card" data-testid="home-sale-card">
    <RouterLink :to="detailTo" class="wm-home-sale-card__thumb-link" tabindex="-1">
      <div class="wm-home-sale-card__thumb">
        <img
          v-if="imageUrl && !imageFailed"
          :src="imageUrl"
          :alt="sale.title"
          class="wm-home-sale-card__img"
          loading="lazy"
          @error="imageFailed = true"
        />
        <div v-else class="wm-home-sale-card__placeholder" aria-hidden="true">
          <svg viewBox="0 0 24 24" width="28" height="28" fill="none">
            <rect
              x="3"
              y="5"
              width="18"
              height="14"
              rx="2.5"
              stroke="currentColor"
              stroke-width="1.6"
            />
            <circle cx="9" cy="10" r="1.5" fill="currentColor" />
            <path
              d="M5 17L10 12L13.5 15.5L16 13L19 17"
              stroke="currentColor"
              stroke-width="1.6"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </div>
      </div>
    </RouterLink>

    <div class="wm-home-sale-card__body">
      <h3 class="wm-home-sale-card__title">{{ sale.title }}</h3>
      <p class="wm-home-sale-card__price">{{ priceText }}</p>
      <p
        class="wm-home-sale-card__meta"
        :class="{ 'wm-home-sale-card__meta--muted': isUnavailable }"
      >
        {{ statusMetaText }}
      </p>
    </div>

    <RouterLink
      :to="detailTo"
      class="wm-home-sale-card__cta"
      :aria-label="`${sale.title} 상품 보기`"
    >
      상품 보기
    </RouterLink>
  </article>
</template>

<style scoped>
.wm-home-sale-card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  min-width: 0;
}

.wm-home-sale-card__thumb-link {
  display: block;
  text-decoration: none;
}

.wm-home-sale-card__thumb {
  position: relative;
  width: 100%;
  aspect-ratio: 1 / 1;
  border-radius: var(--wm-radius-card);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-home-sale-card__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-home-sale-card__placeholder {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--wm-color-muted);
}

.wm-home-sale-card__body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1 1 auto;
}

.wm-home-sale-card__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 500;
  color: var(--wm-color-ink);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: keep-all;
}

.wm-home-sale-card__price {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-title-size);
  line-height: 1.3;
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-home-sale-card__meta {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-home-sale-card__meta--muted {
  color: var(--wm-color-muted);
}

.wm-home-sale-card__cta {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-3);
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  text-decoration: none;
  transition: background-color var(--wm-transition-fast);
}

.wm-home-sale-card__cta:hover {
  background-color: var(--wm-color-brand-primary);
}

.wm-home-sale-card__cta:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}
</style>
