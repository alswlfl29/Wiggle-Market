<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import type { HomeSaleSummary } from '../types';
import { formatUpcomingStartLabel, isSafeHomeImageUrl } from '../utils/homeFormatters';

export interface HomeUpcomingSaleCardProps {
  sale: HomeSaleSummary;
}

const props = defineProps<HomeUpcomingSaleCardProps>();

const imageFailed = ref(false);

const imageUrl = computed(() => {
  const url = props.sale.representative_image?.content_url;
  return isSafeHomeImageUrl(url) ? url! : null;
});

watch(imageUrl, () => {
  imageFailed.value = false;
});

const detailTo = computed(() => `/ticketing/${encodeURIComponent(props.sale.id)}`);
const startLabel = computed(() => formatUpcomingStartLabel(props.sale.starts_at));
</script>

<template>
  <article class="wm-home-upcoming-card" data-testid="home-upcoming-card">
    <div class="wm-home-upcoming-card__thumb">
      <img
        v-if="imageUrl && !imageFailed"
        :src="imageUrl"
        :alt="sale.title"
        class="wm-home-upcoming-card__img"
        loading="lazy"
        @error="imageFailed = true"
      />
      <div v-else class="wm-home-upcoming-card__placeholder" aria-hidden="true">
        <svg viewBox="0 0 24 24" width="22" height="22" fill="none">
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

    <div class="wm-home-upcoming-card__body">
      <h3 class="wm-home-upcoming-card__title">{{ sale.title }}</h3>
      <p class="wm-home-upcoming-card__schedule">{{ startLabel }}</p>
    </div>

    <RouterLink
      :to="detailTo"
      class="wm-home-upcoming-card__link"
      :aria-label="`${sale.title} 보기`"
    >
      보기
    </RouterLink>
  </article>
</template>

<style scoped>
.wm-home-upcoming-card {
  display: flex;
  align-items: center;
  gap: var(--wm-space-3);
  padding: var(--wm-space-3);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
}

.wm-home-upcoming-card__thumb {
  flex: 0 0 auto;
  width: 56px;
  height: 56px;
  border-radius: var(--wm-radius-sm);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
}

.wm-home-upcoming-card__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-home-upcoming-card__placeholder {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--wm-color-muted);
}

.wm-home-upcoming-card__body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.wm-home-upcoming-card__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wm-home-upcoming-card__schedule {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-home-upcoming-card__link {
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: var(--wm-touch-min);
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-2);
  border-radius: var(--wm-radius-sm);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-sub);
  text-decoration: none;
  transition: color var(--wm-transition-fast);
}

.wm-home-upcoming-card__link:hover {
  color: var(--wm-color-ink);
}

.wm-home-upcoming-card__link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}
</style>
