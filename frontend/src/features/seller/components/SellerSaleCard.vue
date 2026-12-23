<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import type { ExploreSaleSummary } from '../../explore/types';
import { getSaleDisplayStatusLabel, isSafeExploreImageUrl } from '../../explore/utils/listQuery';
import { formatKrw, formatSalePeriod } from '../../ticketing/utils/formatters';

const props = withDefaults(
  defineProps<{
    sale: ExploreSaleSummary;
    compact?: boolean;
  }>(),
  {
    compact: false,
  },
);
const failed = ref(false);
const imageUrl = computed(() => props.sale.representative_image?.content_url);
watch(imageUrl, () => {
  failed.value = false;
});
</script>
<template>
  <div class="seller-sale-card" :class="{ 'seller-sale-card--compact': compact }">
    <div class="seller-sale-card__image">
      <img
        v-if="isSafeExploreImageUrl(imageUrl) && !failed"
        :src="imageUrl!"
        alt=""
        width="92"
        height="92"
        loading="lazy"
        @error="failed = true"
      />
      <span v-else aria-hidden="true">이미지 없음</span>
    </div>
    <div class="seller-sale-card__body">
      <h2>{{ sale.title }}</h2>
      <p>{{ getSaleDisplayStatusLabel(sale.display_status) }}</p>
      <p>판매글 번호 {{ sale.id }}</p>
      <strong>{{ formatKrw(sale.unit_price) }}</strong>
      <p v-if="!compact" class="seller-sale-card__period">
        {{ formatSalePeriod(sale.starts_at, sale.ends_at) }}
      </p>
      <slot />
    </div>
  </div>
</template>
<style scoped>
.seller-sale-card {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-4);
  text-align: left;
  color: var(--wm-color-ink);
}
.seller-sale-card__image {
  width: 92px;
  height: 92px;
  flex-shrink: 0;
  border-radius: var(--wm-radius-card);
  overflow: hidden;
  background: var(--wm-color-soft);
  display: grid;
  place-items: center;
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
}
img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.seller-sale-card__body {
  min-width: 0;
  flex: 1;
}
h2 {
  margin: 0 0 var(--wm-space-2);
  font-weight: 700;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  overflow-wrap: anywhere;
}
p {
  margin: 0;
  color: var(--wm-color-sub);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  overflow-wrap: anywhere;
}
strong {
  display: block;
  margin-top: var(--wm-space-2);
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}
.seller-sale-card__period {
  margin-top: var(--wm-space-1);
  font-size: var(--wm-text-caption-size);
}
</style>
