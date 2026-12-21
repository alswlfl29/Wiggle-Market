<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import type { HomeTradeSummary } from '../types';
import { formatTradePrice, formatTradeSubtitle, isSafeHomeImageUrl } from '../utils/homeFormatters';

export interface HomeTradeCardProps {
  trade: HomeTradeSummary;
  serverTime?: string | null;
}

const props = withDefaults(defineProps<HomeTradeCardProps>(), {
  serverTime: null,
});

const imageFailed = ref(false);

const imageUrl = computed(() => {
  const url = props.trade.representative_image?.content_url;
  return isSafeHomeImageUrl(url) ? url! : null;
});

watch(imageUrl, () => {
  imageFailed.value = false;
});

const detailTo = computed(() => `/trades/${encodeURIComponent(props.trade.id)}`);
const priceText = computed(() => formatTradePrice(props.trade.trade_type, props.trade.price));
const subtitleText = computed(() =>
  formatTradeSubtitle(props.trade.region?.name, props.trade.created_at, props.serverTime),
);
</script>

<template>
  <article class="wm-home-trade-card" data-testid="home-trade-card">
    <RouterLink :to="detailTo" class="wm-home-trade-card__thumb-link" tabindex="-1">
      <div class="wm-home-trade-card__thumb">
        <img
          v-if="imageUrl && !imageFailed"
          :src="imageUrl"
          :alt="trade.title"
          class="wm-home-trade-card__img"
          loading="lazy"
          @error="imageFailed = true"
        />
        <div v-else class="wm-home-trade-card__placeholder" aria-hidden="true">
          <svg viewBox="0 0 24 24" width="24" height="24" fill="none">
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

    <div class="wm-home-trade-card__body">
      <h3 class="wm-home-trade-card__title">{{ trade.title }}</h3>
      <p class="wm-home-trade-card__subtitle">{{ subtitleText }}</p>

      <div class="wm-home-trade-card__footer">
        <p class="wm-home-trade-card__price">{{ priceText }}</p>
        <RouterLink
          :to="detailTo"
          class="wm-home-trade-card__link"
          :aria-label="`${trade.title} 물품 보기`"
        >
          물품 보기
        </RouterLink>
      </div>
    </div>
  </article>
</template>

<style scoped>
.wm-home-trade-card {
  display: flex;
  align-items: stretch;
  gap: var(--wm-space-3);
  padding: var(--wm-space-3) 0;
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-home-trade-card:last-child {
  border-bottom: none;
}

.wm-home-trade-card__thumb-link {
  flex: 0 0 auto;
  text-decoration: none;
}

.wm-home-trade-card__thumb {
  width: 80px;
  height: 80px;
  border-radius: var(--wm-radius-md);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-home-trade-card__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-home-trade-card__placeholder {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--wm-color-muted);
}

.wm-home-trade-card__body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: var(--wm-space-1);
}

.wm-home-trade-card__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: 1.35;
  font-weight: 600;
  color: var(--wm-color-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wm-home-trade-card__subtitle {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-home-trade-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  margin-top: auto;
}

.wm-home-trade-card__price {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-home-trade-card__link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-2);
  margin: -10px -8px -10px 0;
  border-radius: var(--wm-radius-sm);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 500;
  color: var(--wm-color-sub);
  text-decoration: none;
  transition: color var(--wm-transition-fast);
}

.wm-home-trade-card__link:hover {
  color: var(--wm-color-ink);
}

.wm-home-trade-card__link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}
</style>
