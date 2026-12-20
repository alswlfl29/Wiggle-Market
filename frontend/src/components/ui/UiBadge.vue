<script setup lang="ts">
import { computed } from 'vue';

export type UiBadgeTone =
  'neutral' | 'brand' | 'action' | 'positive' | 'info' | 'warning' | 'error';
export type UiBadgeVariant = 'soft' | 'solid' | 'outlined';
export type UiBadgeSize = 'small' | 'medium';

export interface UiBadgeProps {
  label?: string;
  tone?: UiBadgeTone;
  variant?: UiBadgeVariant;
  size?: UiBadgeSize;
  dot?: boolean;
  role?: 'status';
  ariaLabel?: string;
}

const props = withDefaults(defineProps<UiBadgeProps>(), {
  label: undefined,
  tone: 'neutral',
  variant: 'soft',
  size: 'medium',
  dot: false,
  role: undefined,
  ariaLabel: undefined,
});

const badgeClasses = computed(() => [
  'wm-badge',
  `wm-badge--${props.variant}`,
  `wm-badge--${props.tone}`,
  `wm-badge--${props.size}`,
]);
</script>

<template>
  <span
    :class="badgeClasses"
    :role="role"
    :aria-label="ariaLabel"
    :data-tone="tone"
    :data-variant="variant"
    :data-size="size"
  >
    <span v-if="dot" class="wm-badge__dot" aria-hidden="true" />
    <span v-if="$slots.icon" class="wm-badge__icon" aria-hidden="true">
      <slot name="icon" />
    </span>
    <span class="wm-badge__label">
      <slot>{{ label }}</slot>
    </span>
  </span>
</template>

<style scoped>
.wm-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--wm-space-1);
  box-sizing: border-box;
  border: 1px solid transparent;
  border-radius: var(--wm-radius-full);
  font-family: var(--wm-font-sans);
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
}

.wm-badge--small {
  min-height: 22px;
  padding: 0 var(--wm-space-2);
  font-size: var(--wm-text-caption-size);
}

.wm-badge--medium {
  min-height: 26px;
  padding: 0 10px;
  font-size: var(--wm-text-label-size);
}

.wm-badge__dot {
  width: 6px;
  height: 6px;
  border-radius: var(--wm-radius-full);
  background-color: currentColor;
  flex-shrink: 0;
}

.wm-badge__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

/* Soft */
.wm-badge--soft.wm-badge--neutral {
  background-color: var(--wm-color-gray);
  color: var(--wm-color-sub);
}

.wm-badge--soft.wm-badge--brand {
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
}

.wm-badge--soft.wm-badge--action {
  background-color: var(--wm-color-action-surface);
  color: var(--wm-color-action);
}

.wm-badge--soft.wm-badge--positive {
  background-color: #ebf9eb;
  color: #006b00;
}

.wm-badge--soft.wm-badge--info {
  background-color: #ebf4ff;
  color: #0052b4;
}

.wm-badge--soft.wm-badge--warning {
  background-color: #fff3eb;
  color: var(--wm-color-nav-active-label);
}

.wm-badge--soft.wm-badge--error {
  background-color: var(--wm-color-error-surface);
  color: var(--wm-color-error-hover);
}

/* Solid */
.wm-badge--solid.wm-badge--neutral {
  background-color: var(--wm-color-ink);
  color: var(--wm-color-white);
}

.wm-badge--solid.wm-badge--brand {
  background-color: var(--wm-color-brand-primary);
  color: var(--wm-color-brand-on-primary);
}

.wm-badge--solid.wm-badge--action {
  background-color: var(--wm-color-action);
  color: var(--wm-color-action-on);
}

.wm-badge--solid.wm-badge--positive {
  background-color: #008000;
  color: var(--wm-color-white);
}

.wm-badge--solid.wm-badge--info {
  background-color: var(--wm-color-info);
  color: var(--wm-color-white);
}

.wm-badge--solid.wm-badge--warning {
  background-color: var(--wm-color-delay);
  color: var(--wm-color-white);
}

.wm-badge--solid.wm-badge--error {
  background-color: var(--wm-color-error);
  color: var(--wm-color-white);
}

/* Outlined */
.wm-badge--outlined {
  background-color: var(--wm-color-white);
}

.wm-badge--outlined.wm-badge--neutral {
  border-color: var(--wm-color-line);
  color: var(--wm-color-sub);
}

.wm-badge--outlined.wm-badge--brand {
  border-color: var(--wm-color-brand-secondary);
  color: var(--wm-color-ink);
}

.wm-badge--outlined.wm-badge--action {
  border-color: var(--wm-color-action);
  color: var(--wm-color-action);
}

.wm-badge--outlined.wm-badge--positive {
  border-color: var(--wm-color-positive);
  color: #006b00;
}

.wm-badge--outlined.wm-badge--info {
  border-color: var(--wm-color-info);
  color: #0052b4;
}

.wm-badge--outlined.wm-badge--warning {
  border-color: var(--wm-color-delay);
  color: var(--wm-color-nav-active-label);
}

.wm-badge--outlined.wm-badge--error {
  border-color: var(--wm-color-error);
  color: var(--wm-color-error-hover);
}
</style>
