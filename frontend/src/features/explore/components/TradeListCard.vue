<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import { UiBadge } from '../../../components/ui';
import type { ExploreTradeSummary } from '../types';
import {
  formatExploreTradePrice,
  getTradeStatusLabel,
  getTradeTypeLabel,
  isSafeExploreImageUrl,
} from '../utils/listQuery';

export interface TradeListCardProps {
  trade: ExploreTradeSummary;
}

const props = defineProps<TradeListCardProps>();

const emit = defineEmits<{
  open: [tradeId: string];
}>();

const imageFailed = ref(false);

const imageUrl = computed(() => {
  const url = props.trade.representative_image?.content_url;
  return isSafeExploreImageUrl(url) ? url! : null;
});

watch(imageUrl, () => {
  imageFailed.value = false;
});

const detailTo = computed(() => `/trades/${encodeURIComponent(props.trade.id)}`);
const priceText = computed(() =>
  formatExploreTradePrice(props.trade.trade_type, props.trade.price),
);
const tradeTypeLabel = computed(() => getTradeTypeLabel(props.trade.trade_type));
const statusLabel = computed(() => getTradeStatusLabel(props.trade.status));
const regionName = computed(() => props.trade.region?.name?.trim() || '지역 정보 없음');
const typeBadgeTone = computed(() => (props.trade.trade_type === 'GIVEAWAY' ? 'brand' : 'neutral'));
</script>

<template>
  <article
    class="wm-trade-list-card"
    data-testid="trade-list-card"
    :data-trade-id="trade.id"
    :data-trade-type="trade.trade_type"
    :data-trade-status="trade.status"
  >
    <RouterLink
      :to="detailTo"
      class="wm-trade-list-card__link"
      :aria-label="`${trade.title}, ${tradeTypeLabel}, ${priceText}, ${statusLabel}`"
      @click="emit('open', trade.id)"
    >
      <div class="wm-trade-list-card__thumb">
        <img
          v-if="imageUrl && !imageFailed"
          :src="imageUrl"
          :alt="trade.title"
          class="wm-trade-list-card__img"
          loading="lazy"
          @error="imageFailed = true"
        />
        <div v-else class="wm-trade-list-card__placeholder" aria-hidden="true">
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

      <div class="wm-trade-list-card__body">
        <h2 class="wm-trade-list-card__title">{{ trade.title }}</h2>
        <p class="wm-trade-list-card__meta">{{ regionName }}</p>
        <p
          class="wm-trade-list-card__status"
          :class="{
            'wm-trade-list-card__status--completed': trade.status === 'COMPLETED',
            'wm-trade-list-card__status--reserved': trade.status === 'RESERVED',
          }"
        >
          {{ statusLabel }}
        </p>
        <div class="wm-trade-list-card__price-row">
          <UiBadge
            :label="tradeTypeLabel"
            :tone="typeBadgeTone"
            variant="soft"
            size="small"
            data-testid="trade-type-badge"
          />
          <p class="wm-trade-list-card__price" data-testid="trade-price">
            {{ priceText }}
          </p>
        </div>
      </div>
    </RouterLink>
  </article>
</template>

<style scoped>
.wm-trade-list-card {
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-trade-list-card:last-child {
  border-bottom: none;
}

.wm-trade-list-card__link {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-4);
  padding: var(--wm-space-4) 0;
  color: inherit;
  text-decoration: none;
  border-radius: var(--wm-radius-sm);
}

.wm-trade-list-card__link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-trade-list-card__thumb {
  flex: 0 0 auto;
  width: 88px;
  height: 88px;
  border-radius: var(--wm-radius-card);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-trade-list-card__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-trade-list-card__placeholder {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--wm-color-muted);
}

.wm-trade-list-card__body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.wm-trade-list-card__title {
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

.wm-trade-list-card__meta,
.wm-trade-list-card__status {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-list-card__status--reserved {
  color: var(--wm-color-delay);
  font-weight: 600;
}

.wm-trade-list-card__status--completed {
  color: var(--wm-color-muted);
}

.wm-trade-list-card__price-row {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  margin-top: var(--wm-space-2);
}

.wm-trade-list-card__price {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}
</style>
