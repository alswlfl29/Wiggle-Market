<script setup lang="ts">
import { computed } from 'vue';

export type UiIconButtonVariant = 'ghost' | 'outlined' | 'solid';
export type UiIconButtonTone = 'neutral' | 'brand' | 'action' | 'danger';
export type UiIconButtonSize = 'medium' | 'large';

export interface UiIconButtonProps {
  ariaLabel: string;
  variant?: UiIconButtonVariant;
  tone?: UiIconButtonTone;
  size?: UiIconButtonSize;
  type?: 'button' | 'submit' | 'reset';
  disabled?: boolean;
  loading?: boolean;
  loadingLabel?: string;
  pressed?: boolean;
  ariaDescribedby?: string;
}

const props = withDefaults(defineProps<UiIconButtonProps>(), {
  variant: 'ghost',
  tone: 'neutral',
  size: 'medium',
  type: 'button',
  disabled: false,
  loading: false,
  loadingLabel: '확인 중',
  pressed: undefined,
  ariaDescribedby: undefined,
});

const emit = defineEmits<{
  click: [event: MouseEvent];
}>();

const isBlocked = computed(() => props.disabled || props.loading);

const computedAriaLabel = computed(() =>
  props.loading ? `${props.ariaLabel} (${props.loadingLabel})` : props.ariaLabel,
);

const buttonClasses = computed(() => [
  'wm-icon-button',
  `wm-icon-button--${props.variant}`,
  `wm-icon-button--${props.tone}`,
  `wm-icon-button--${props.size}`,
  {
    'wm-icon-button--loading': props.loading,
    'wm-icon-button--disabled': props.disabled && !props.loading,
  },
]);

function handleClick(event: MouseEvent) {
  if (isBlocked.value) {
    event.preventDefault();
    event.stopPropagation();
    return;
  }
  emit('click', event);
}
</script>

<template>
  <button
    :type="type"
    :class="buttonClasses"
    :disabled="isBlocked"
    :aria-label="computedAriaLabel"
    :aria-busy="loading ? 'true' : undefined"
    :aria-disabled="isBlocked ? 'true' : undefined"
    :aria-pressed="pressed"
    :aria-describedby="ariaDescribedby"
    :data-state="loading ? 'loading' : disabled ? 'disabled' : 'default'"
    @click="handleClick"
  >
    <span v-if="loading" class="wm-icon-button__spinner" aria-hidden="true" />
    <span v-else class="wm-icon-button__icon" aria-hidden="true">
      <slot />
    </span>
  </button>
</template>

<style scoped>
.wm-icon-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  padding: 0;
  border: 1px solid transparent;
  border-radius: var(--wm-radius-md);
  cursor: pointer;
  user-select: none;
  transition:
    background-color var(--wm-transition-fast),
    border-color var(--wm-transition-fast),
    color var(--wm-transition-fast),
    opacity var(--wm-transition-fast);
}

.wm-icon-button:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

/* Sizes (최소 44px 터치 영역 보장) */
.wm-icon-button--medium {
  width: var(--wm-touch-min);
  height: var(--wm-touch-min);
  min-width: var(--wm-touch-min);
  min-height: var(--wm-touch-min);
}

.wm-icon-button--large {
  width: var(--wm-control-height);
  height: var(--wm-control-height);
  min-width: var(--wm-control-height);
  min-height: var(--wm-control-height);
}

.wm-icon-button__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: var(--wm-icon-size);
  height: var(--wm-icon-size);
  opacity: 1;
}

/* 아이콘 눌림 50%, 비활성 40% */
.wm-icon-button:active:not(:disabled) .wm-icon-button__icon {
  opacity: 0.5;
}

.wm-icon-button--disabled .wm-icon-button__icon {
  opacity: 0.4;
}

/* Ghost */
.wm-icon-button--ghost {
  background-color: transparent;
}

.wm-icon-button--ghost.wm-icon-button--neutral {
  color: var(--wm-color-ink);
}

.wm-icon-button--ghost.wm-icon-button--neutral:hover:not(:disabled) {
  background-color: var(--wm-color-gray);
}

.wm-icon-button--ghost.wm-icon-button--brand {
  color: var(--wm-color-ink);
}

.wm-icon-button--ghost.wm-icon-button--brand:hover:not(:disabled) {
  background-color: var(--wm-color-brand-surface);
}

.wm-icon-button--ghost.wm-icon-button--action {
  color: var(--wm-color-action);
}

.wm-icon-button--ghost.wm-icon-button--action:hover:not(:disabled) {
  background-color: var(--wm-color-action-surface);
}

.wm-icon-button--ghost.wm-icon-button--danger {
  color: var(--wm-color-error);
}

.wm-icon-button--ghost.wm-icon-button--danger:hover:not(:disabled) {
  background-color: var(--wm-color-error-surface);
}

/* Outlined */
.wm-icon-button--outlined {
  background-color: var(--wm-color-white);
}

.wm-icon-button--outlined.wm-icon-button--neutral {
  border-color: var(--wm-color-line);
  color: var(--wm-color-ink);
}

.wm-icon-button--outlined.wm-icon-button--neutral:hover:not(:disabled) {
  background-color: var(--wm-color-gray);
}

.wm-icon-button--outlined.wm-icon-button--brand {
  border-color: var(--wm-color-brand-secondary);
  color: var(--wm-color-ink);
}

.wm-icon-button--outlined.wm-icon-button--brand:hover:not(:disabled) {
  background-color: var(--wm-color-brand-surface);
}

.wm-icon-button--outlined.wm-icon-button--action {
  border-color: var(--wm-color-action);
  color: var(--wm-color-action);
}

.wm-icon-button--outlined.wm-icon-button--action:hover:not(:disabled) {
  background-color: var(--wm-color-action-surface);
}

.wm-icon-button--outlined.wm-icon-button--danger {
  border-color: var(--wm-color-error);
  color: var(--wm-color-error);
}

.wm-icon-button--outlined.wm-icon-button--danger:hover:not(:disabled) {
  background-color: var(--wm-color-error-surface);
}

/* Solid */
.wm-icon-button--solid.wm-icon-button--neutral {
  background-color: var(--wm-color-ink);
  color: var(--wm-color-white);
}

.wm-icon-button--solid.wm-icon-button--neutral:hover:not(:disabled) {
  background-color: var(--wm-color-ink-hover);
}

.wm-icon-button--solid.wm-icon-button--brand {
  background-color: var(--wm-color-brand-primary);
  color: var(--wm-color-brand-on-primary);
}

.wm-icon-button--solid.wm-icon-button--brand:hover:not(:disabled) {
  background-color: var(--wm-color-brand-secondary);
}

.wm-icon-button--solid.wm-icon-button--action {
  background-color: var(--wm-color-action);
  color: var(--wm-color-action-on);
}

.wm-icon-button--solid.wm-icon-button--action:hover:not(:disabled) {
  background-color: var(--wm-color-action-hover);
}

.wm-icon-button--solid.wm-icon-button--danger {
  background-color: var(--wm-color-error);
  color: var(--wm-color-white);
}

.wm-icon-button--solid.wm-icon-button--danger:hover:not(:disabled) {
  background-color: var(--wm-color-error-hover);
}

/* Disabled */
.wm-icon-button--disabled {
  background-color: var(--wm-color-gray);
  border-color: transparent;
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-icon-button--ghost.wm-icon-button--disabled {
  background-color: transparent;
}

.wm-icon-button--outlined.wm-icon-button--disabled {
  border-color: var(--wm-color-line);
}

/* Loading */
.wm-icon-button--loading {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  color: var(--wm-color-sub);
  cursor: progress;
}

.wm-icon-button__spinner {
  width: 16px;
  height: 16px;
  border: 2px solid var(--wm-color-muted);
  border-top-color: var(--wm-color-sub);
  border-radius: var(--wm-radius-full);
  animation: wm-icon-spin 0.8s linear infinite;
}

@keyframes wm-icon-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (prefers-reduced-motion: reduce) {
  .wm-icon-button__spinner {
    animation: none;
  }
}
</style>
