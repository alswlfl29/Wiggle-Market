<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import type { ExploreSaleSummary } from '../types';
import {
  formatExplorePrice,
  formatSaleScheduleLabel,
  getSaleDisplayStatusLabel,
  isSafeExploreImageUrl,
} from '../utils/listQuery';

export interface SaleListCardProps {
  sale: ExploreSaleSummary;
  serverTime?: string | null;
}

const props = withDefaults(defineProps<SaleListCardProps>(), {
  serverTime: null,
});

const emit = defineEmits<{
  open: [saleId: string];
}>();

const imageFailed = ref(false);

const imageUrl = computed(() => {
  const url = props.sale.representative_image?.content_url;
  return isSafeExploreImageUrl(url) ? url! : null;
});

watch(imageUrl, () => {
  imageFailed.value = false;
});

const detailTo = computed(() => `/ticketing/${encodeURIComponent(props.sale.id)}`);
const statusLabel = computed(() => getSaleDisplayStatusLabel(props.sale.display_status));
const scheduleLabel = computed(() => formatSaleScheduleLabel(props.sale, props.serverTime));
const priceText = computed(() => formatExplorePrice(props.sale.unit_price));
const isUnavailable = computed(
  () =>
    props.sale.display_status === 'SOLD_OUT' ||
    props.sale.display_status === 'ENDED' ||
    props.sale.display_status === 'RESTRICTED',
);
</script>

<template>
  <article
    class="wm-sale-list-card"
    data-testid="sale-list-card"
    :data-sale-id="sale.id"
    :data-display-status="sale.display_status"
  >
    <RouterLink
      :to="detailTo"
      class="wm-sale-list-card__link"
      :aria-label="`${sale.title}, ${statusLabel}, ${priceText}`"
      @click="emit('open', sale.id)"
    >
      <div class="wm-sale-list-card__thumb">
        <img
          v-if="imageUrl && !imageFailed"
          :src="imageUrl"
          :alt="sale.title"
          class="wm-sale-list-card__img"
          loading="lazy"
          @error="imageFailed = true"
        />
        <div v-else class="wm-sale-list-card__placeholder" aria-hidden="true">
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

      <div class="wm-sale-list-card__body">
        <h2 class="wm-sale-list-card__title">{{ sale.title }}</h2>
        <p
          class="wm-sale-list-card__status"
          :class="{
            'wm-sale-list-card__status--muted': isUnavailable,
            'wm-sale-list-card__status--restricted': sale.display_status === 'RESTRICTED',
          }"
          data-testid="sale-status-label"
        >
          {{ statusLabel }}
        </p>
        <p v-if="scheduleLabel" class="wm-sale-list-card__schedule" data-testid="sale-schedule">
          {{ scheduleLabel }}
        </p>
        <p class="wm-sale-list-card__price" data-testid="sale-price">
          {{ priceText }}
        </p>
      </div>
    </RouterLink>
  </article>
</template>

<style scoped>
.wm-sale-list-card {
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-sale-list-card:last-child {
  border-bottom: none;
}

.wm-sale-list-card__link {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-4);
  padding: var(--wm-space-4) 0;
  color: inherit;
  text-decoration: none;
  border-radius: var(--wm-radius-sm);
}

.wm-sale-list-card__link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-sale-list-card__thumb {
  flex: 0 0 auto;
  width: 88px;
  height: 88px;
  border-radius: var(--wm-radius-card);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-sale-list-card__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-sale-list-card__placeholder {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--wm-color-muted);
}

.wm-sale-list-card__body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.wm-sale-list-card__title {
  margin: 0 0 2px;
  font-size: var(--wm-text-body-size);
  line-height: 1.35;
  font-weight: 700;
  color: var(--wm-color-ink);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: keep-all;
}

.wm-sale-list-card__status,
.wm-sale-list-card__schedule {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-sale-list-card__status--muted {
  color: var(--wm-color-muted);
}

.wm-sale-list-card__status--restricted {
  color: var(--wm-color-error);
  font-weight: 600;
}

.wm-sale-list-card__price {
  margin: var(--wm-space-2) 0 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}
</style>
