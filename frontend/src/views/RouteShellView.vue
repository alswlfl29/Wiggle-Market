<script setup lang="ts">
import { computed } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import { UiButton, UiStickyActionBar } from '../components/ui';

const route = useRoute();

const title = computed(() => route.meta.title ?? '꼬물장터');
const description = computed(
  () => route.meta.description ?? '해당 화면의 기능 구현이 연결될 예정입니다.',
);
const hasStickyAction = computed(() => Boolean(route.meta.hasStickyAction));
const isTicketingList = computed(() => route.name === 'ticketing');
</script>

<template>
  <section class="wm-route-shell" aria-labelledby="route-shell-heading">
    <h1 id="route-shell-heading" class="wm-route-shell__title">{{ title }}</h1>
    <p class="wm-route-shell__description">{{ description }}</p>

    <div v-if="isTicketingList" class="wm-route-shell__links">
      <RouterLink to="/ticketing/sample-1" class="wm-route-shell__card">
        <span class="wm-route-shell__card-title">아기 블록 기본 세트</span>
        <span class="wm-route-shell__card-sub">상세 화면 및 하단 고정 액션 레이아웃 확인</span>
      </RouterLink>
    </div>

    <div v-if="hasStickyAction" class="wm-route-shell__long-content">
      <article v-for="index in 12" :key="index" class="wm-route-shell__block">
        <h2 class="wm-route-shell__block-title">상품 안내 섹션 {{ index }}</h2>
        <p class="wm-route-shell__block-body">
          긴 본문 스크롤 시 마지막 안내 영역까지 하단 고정 액션 바에 가려지지 않고 도달할 수 있어야
          합니다.
        </p>
      </article>
      <p class="wm-route-shell__end-marker" data-testid="long-content-end">
        상품 안내 마지막 항목입니다.
      </p>
    </div>

    <UiStickyActionBar v-if="hasStickyAction" aria-label="상품 구매 작업">
      <UiButton tone="action" variant="solid" size="large" block>구매하기</UiButton>
    </UiStickyActionBar>
  </section>
</template>

<style scoped>
.wm-route-shell {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-route-shell__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-route-shell__description {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-sub);
}

.wm-route-shell__links {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-route-shell__card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  color: var(--wm-color-ink);
  text-decoration: none;
}

.wm-route-shell__card:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-route-shell__card-title {
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
}

.wm-route-shell__card-sub {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-route-shell__long-content {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-route-shell__block {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
}

.wm-route-shell__block-title {
  margin: 0 0 var(--wm-space-1);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-route-shell__block-body {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-route-shell__end-marker {
  margin: 0;
  padding: var(--wm-space-3) var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
}
</style>
