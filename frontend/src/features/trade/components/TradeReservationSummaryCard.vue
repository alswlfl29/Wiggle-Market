<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { UiBadge } from '../../../components/ui';
import type { ConversationPostSummary, TradeDetail } from '../types';
import {
  formatTradePrice,
  formatTradeRegion,
  getTradeStatusBadge,
  isSafeTradeImageUrl,
} from '../utils/tradeDetailState';

const props = defineProps<{
  post: ConversationPostSummary;
  trade?: TradeDetail | null;
  compact?: boolean;
}>();

const thumbFailed = ref(false);

const thumbUrl = computed(() => {
  const url =
    props.post.representative_image?.content_url ??
    props.trade?.representative_image?.content_url ??
    props.trade?.images?.[0]?.content_url;
  return isSafeTradeImageUrl(url) ? url! : null;
});

watch(thumbUrl, () => {
  thumbFailed.value = false;
});

const statusBadge = computed(() => getTradeStatusBadge(props.post.status));
const priceText = computed(() => formatTradePrice(props.post.trade_type, props.post.price));
const authorNickname = computed(() => props.trade?.author.nickname ?? '');
const regionText = computed(() =>
  props.trade?.region ? formatTradeRegion(props.trade.region) : '',
);
</script>

<template>
  <section
    class="wm-trade-summary-card"
    :class="{ 'wm-trade-summary-card--compact': compact }"
    aria-label="물품 요약"
    data-testid="trade-reservation-summary-card"
  >
    <div class="wm-trade-summary-card__thumb">
      <img
        v-if="thumbUrl && !thumbFailed"
        :src="thumbUrl"
        :alt="post.title"
        class="wm-trade-summary-card__thumb-img"
        @error="thumbFailed = true"
      />
      <div v-else class="wm-trade-summary-card__thumb-placeholder" aria-hidden="true">
        사진 없음
      </div>
    </div>

    <div class="wm-trade-summary-card__body">
      <div class="wm-trade-summary-card__top">
        <UiBadge
          :label="statusBadge.label"
          :tone="statusBadge.tone"
          :variant="statusBadge.variant"
          size="small"
          data-testid="trade-summary-status-badge"
        />
      </div>
      <h2 class="wm-trade-summary-card__title" data-testid="trade-summary-title">
        {{ post.title }}
      </h2>
      <p v-if="authorNickname || regionText" class="wm-trade-summary-card__meta">
        <span v-if="authorNickname">{{ authorNickname }}</span>
        <span v-if="authorNickname && regionText" aria-hidden="true"> · </span>
        <span v-if="regionText">{{ regionText }}</span>
      </p>
      <p class="wm-trade-summary-card__price" data-testid="trade-summary-price">
        {{ priceText }}
      </p>
    </div>
  </section>
</template>

<style scoped>
.wm-trade-summary-card {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-4);
}

.wm-trade-summary-card--compact {
  gap: var(--wm-space-3);
  align-items: center;
}

.wm-trade-summary-card__thumb {
  flex: 0 0 auto;
  width: 80px;
  height: 80px;
  border-radius: var(--wm-radius-card);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-trade-summary-card--compact .wm-trade-summary-card__thumb {
  width: 60px;
  height: 60px;
}

.wm-trade-summary-card__thumb-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-trade-summary-card__thumb-placeholder {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-muted);
}

.wm-trade-summary-card__body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-trade-summary-card__top {
  display: flex;
  align-items: center;
  gap: var(--wm-space-1);
}

.wm-trade-summary-card__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: 1.35;
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-trade-summary-card__meta {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-summary-card__price {
  margin: 2px 0 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}
</style>
