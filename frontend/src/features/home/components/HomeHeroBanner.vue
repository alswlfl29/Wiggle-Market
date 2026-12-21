<script setup lang="ts">
import { UiButton } from '../../../components/ui';

const emit = defineEmits<{
  explore: [];
}>();
</script>

<template>
  <section class="wm-home-hero" aria-label="육아용품 탐색 안내">
    <div class="wm-home-hero__content">
      <h1 class="wm-home-hero__title">육아용품을<br />찾아보세요</h1>
      <UiButton
        tone="action"
        variant="solid"
        size="small"
        class="wm-home-hero__cta"
        @click="emit('explore')"
      >
        육아용품 둘러보기
      </UiButton>
    </div>

    <div class="wm-home-hero__art" aria-hidden="true">
      <svg viewBox="0 0 132 116" width="132" height="116" fill="none">
        <circle cx="68" cy="58" r="52" fill="#FFFDF0" />
        <!-- 링 스태커 -->
        <rect
          x="64"
          y="14"
          width="10"
          height="14"
          rx="5"
          fill="#9E7B56"
          stroke="#364252"
          stroke-width="2.5"
        />
        <rect
          x="52"
          y="26"
          width="34"
          height="11"
          rx="5.5"
          fill="#9FB6C8"
          stroke="#364252"
          stroke-width="2.5"
        />
        <rect
          x="46"
          y="37"
          width="46"
          height="12"
          rx="6"
          fill="#C7996B"
          stroke="#364252"
          stroke-width="2.5"
        />
        <rect
          x="40"
          y="49"
          width="58"
          height="13"
          rx="6.5"
          fill="#A49B8C"
          stroke="#364252"
          stroke-width="2.5"
        />
        <!-- 아기 옷 -->
        <path
          d="M19 64L30 57H42L53 64L48 73L42 70V88C42 93 38 97 36 97C34 97 30 93 30 88V70L24 73L19 64Z"
          fill="#F4F5F7"
          stroke="#364252"
          stroke-width="2.5"
          stroke-linejoin="round"
        />
        <circle cx="33" cy="89" r="1.5" fill="#364252" />
        <circle cx="39" cy="89" r="1.5" fill="#364252" />
        <!-- 젖병 -->
        <g transform="translate(88 50) rotate(22)">
          <rect
            x="6"
            y="0"
            width="12"
            height="10"
            rx="6"
            fill="#FFE6B3"
            stroke="#364252"
            stroke-width="2.5"
          />
          <rect
            x="2"
            y="9"
            width="20"
            height="8"
            rx="3"
            fill="#9FB6C8"
            stroke="#364252"
            stroke-width="2.5"
          />
          <rect
            x="0"
            y="17"
            width="24"
            height="36"
            rx="7"
            fill="#FFFFFF"
            stroke="#364252"
            stroke-width="2.5"
          />
          <line
            x1="15"
            y1="25"
            x2="21"
            y2="25"
            stroke="#364252"
            stroke-width="2"
            stroke-linecap="round"
          />
          <line
            x1="17"
            y1="32"
            x2="21"
            y2="32"
            stroke="#364252"
            stroke-width="2"
            stroke-linecap="round"
          />
          <line
            x1="15"
            y1="39"
            x2="21"
            y2="39"
            stroke="#364252"
            stroke-width="2"
            stroke-linecap="round"
          />
        </g>
      </svg>
    </div>
  </section>
</template>

<style scoped>
.wm-home-hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-3);
  padding: var(--wm-space-5) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-brand-surface);
}

.wm-home-hero__content {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-4);
  min-width: 0;
}

.wm-home-hero__title {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: 1.35;
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-home-hero__cta {
  padding-inline: var(--wm-space-4);
}

.wm-home-hero__art {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: center;
}

@media (max-width: 359px) {
  .wm-home-hero__art svg {
    width: 104px;
    height: 92px;
  }
}
</style>
