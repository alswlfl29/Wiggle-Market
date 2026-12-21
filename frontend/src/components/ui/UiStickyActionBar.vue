<script setup lang="ts">
export interface UiStickyActionBarProps {
  bordered?: boolean;
  withBottomNav?: boolean;
  ariaLabel?: string;
}

withDefaults(defineProps<UiStickyActionBarProps>(), {
  bordered: true,
  withBottomNav: false,
  ariaLabel: '하단 고정 작업',
});
</script>

<template>
  <div
    class="wm-sticky-action-bar"
    :class="{
      'wm-sticky-action-bar--bordered': bordered,
      'wm-sticky-action-bar--above-nav': withBottomNav,
    }"
    role="region"
    :aria-label="ariaLabel"
    data-testid="sticky-action-bar"
  >
    <div class="wm-sticky-action-bar__inner">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.wm-sticky-action-bar {
  position: fixed;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 100%;
  max-width: var(--wm-shell-max-width);
  box-sizing: border-box;
  background-color: var(--wm-color-white);
  padding: var(--wm-space-3) var(--wm-gutter) calc(var(--wm-space-3) + var(--wm-safe-area-bottom));
  z-index: var(--wm-z-sticky-action);
}

.wm-sticky-action-bar--bordered {
  border-top: 1px solid var(--wm-color-line);
}

.wm-sticky-action-bar--above-nav {
  bottom: calc(var(--wm-bottom-nav-height) + var(--wm-safe-area-bottom));
  padding-bottom: var(--wm-space-3);
}

.wm-sticky-action-bar__inner {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  width: 100%;
}

@media (max-width: 359px) {
  .wm-sticky-action-bar {
    padding-left: var(--wm-gutter-narrow);
    padding-right: var(--wm-gutter-narrow);
  }
}
</style>
