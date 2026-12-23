<script setup lang="ts">
import { computed } from 'vue';

export type UiButtonVariant = 'solid' | 'outlined' | 'text';
export type UiButtonTone = 'brand' | 'action' | 'neutral' | 'danger';
export type UiButtonSize = 'small' | 'medium' | 'large';

export interface UiButtonProps {
  variant?: UiButtonVariant;
  tone?: UiButtonTone;
  size?: UiButtonSize;
  type?: 'button' | 'submit' | 'reset';
  disabled?: boolean;
  loading?: boolean;
  loadingLabel?: string;
  fullWidth?: boolean;
  ariaLabel?: string;
  ariaDescribedby?: string;
}

const props = withDefaults(defineProps<UiButtonProps>(), {
  variant: 'solid',
  tone: 'brand',
  size: 'medium',
  type: 'button',
  disabled: false,
  loading: false,
  loadingLabel: '확인 중',
  fullWidth: false,
  ariaLabel: undefined,
  ariaDescribedby: undefined,
});

const emit = defineEmits<{
  click: [event: MouseEvent];
}>();

const isBlocked = computed(() => props.disabled || props.loading);

const buttonClasses = computed(() => [
  'wm-button',
  `wm-button--${props.variant}`,
  `wm-button--${props.tone}`,
  `wm-button--${props.size}`,
  {
    'wm-button--full': props.fullWidth,
    'wm-button--loading': props.loading,
    'wm-button--disabled': props.disabled && !props.loading,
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
    :aria-busy="loading ? 'true' : undefined"
    :aria-disabled="isBlocked ? 'true' : undefined"
    :aria-label="ariaLabel"
    :aria-describedby="ariaDescribedby"
    :data-state="loading ? 'loading' : disabled ? 'disabled' : 'default'"
    @click="handleClick"
  >
    <span class="wm-button__content" :class="{ 'wm-button__content--hidden': loading }">
      <slot />
    </span>
    <span v-if="loading" class="wm-button__loading" aria-live="polite">
      <span class="wm-button__spinner" aria-hidden="true" />
      <span>{{ loadingLabel }}</span>
    </span>
  </button>
</template>

<style scoped>
.wm-button {
  position: relative;
  display: inline-grid;
  grid-template-areas: 'stack';
  align-items: center;
  justify-items: center;
  box-sizing: border-box;
  min-width: var(--wm-touch-min);
  min-height: var(--wm-touch-min);
  border: 1px solid transparent;
  border-radius: var(--wm-radius-md);
  font-family: var(--wm-font-sans);
  font-weight: 600;
  line-height: 1;
  text-align: center;
  white-space: nowrap;
  user-select: none;
  cursor: pointer;
  transition:
    background-color var(--wm-transition-fast),
    border-color var(--wm-transition-fast),
    color var(--wm-transition-fast);
}

.wm-button:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-button--full {
  width: 100%;
}

/* Sizes (모두 최소 44px 터치 영역 보장) */
.wm-button--small {
  min-height: var(--wm-control-height-sm);
  padding: 0 var(--wm-space-3);
  font-size: var(--wm-text-label-size);
}

.wm-button--medium {
  min-height: var(--wm-control-height);
  padding: 0 var(--wm-space-4);
  font-size: var(--wm-text-body-size);
}

.wm-button--large {
  min-height: var(--wm-control-height-lg);
  padding: 0 var(--wm-space-5);
  font-size: var(--wm-text-body-size);
}

/* Solid */
.wm-button--solid.wm-button--brand {
  background-color: var(--wm-color-brand-primary);
  color: var(--wm-color-brand-on-primary);
}

.wm-button--solid.wm-button--brand:hover:not(:disabled),
.wm-button--solid.wm-button--brand:active:not(:disabled) {
  background-color: var(--wm-color-brand-secondary);
}

.wm-button--solid.wm-button--action {
  background-color: var(--wm-color-action);
  color: var(--wm-color-action-on);
}

.wm-button--solid.wm-button--action:hover:not(:disabled),
.wm-button--solid.wm-button--action:active:not(:disabled) {
  background-color: var(--wm-color-action-hover);
}

.wm-button--solid.wm-button--neutral {
  background-color: var(--wm-color-ink);
  color: var(--wm-color-white);
}

.wm-button--solid.wm-button--neutral:hover:not(:disabled),
.wm-button--solid.wm-button--neutral:active:not(:disabled) {
  background-color: var(--wm-color-ink-hover);
}

.wm-button--solid.wm-button--danger {
  background-color: var(--wm-color-error);
  color: var(--wm-color-white);
}

.wm-button--solid.wm-button--danger:hover:not(:disabled),
.wm-button--solid.wm-button--danger:active:not(:disabled) {
  background-color: var(--wm-color-error-hover);
}

/* Outlined */
.wm-button--outlined {
  background-color: var(--wm-color-white);
}

.wm-button--outlined.wm-button--brand {
  border-color: var(--wm-color-brand-secondary);
  color: var(--wm-color-ink);
}

.wm-button--outlined.wm-button--brand:hover:not(:disabled),
.wm-button--outlined.wm-button--brand:active:not(:disabled) {
  background-color: var(--wm-color-brand-surface);
}

.wm-button--outlined.wm-button--action {
  border-color: var(--wm-color-action);
  color: var(--wm-color-action);
}

.wm-button--outlined.wm-button--action:hover:not(:disabled),
.wm-button--outlined.wm-button--action:active:not(:disabled) {
  background-color: var(--wm-color-action-surface);
}

.wm-button--outlined.wm-button--neutral {
  border-color: var(--wm-color-line);
  color: var(--wm-color-ink);
}

.wm-button--outlined.wm-button--neutral:hover:not(:disabled),
.wm-button--outlined.wm-button--neutral:active:not(:disabled) {
  background-color: var(--wm-color-gray);
}

.wm-button--outlined.wm-button--danger {
  border-color: var(--wm-color-error);
  color: var(--wm-color-error);
}

.wm-button--outlined.wm-button--danger:hover:not(:disabled),
.wm-button--outlined.wm-button--danger:active:not(:disabled) {
  background-color: var(--wm-color-error-surface);
}

/* Text */
.wm-button--text {
  background-color: transparent;
}

.wm-button--text.wm-button--brand {
  color: var(--wm-color-ink);
}

.wm-button--text.wm-button--brand:hover:not(:disabled),
.wm-button--text.wm-button--brand:active:not(:disabled) {
  background-color: var(--wm-color-brand-surface);
}

.wm-button--text.wm-button--action {
  color: var(--wm-color-action);
}

.wm-button--text.wm-button--action:hover:not(:disabled),
.wm-button--text.wm-button--action:active:not(:disabled) {
  background-color: var(--wm-color-action-surface);
}

.wm-button--text.wm-button--neutral {
  color: var(--wm-color-sub);
}

.wm-button--text.wm-button--neutral:hover:not(:disabled),
.wm-button--text.wm-button--neutral:active:not(:disabled) {
  background-color: var(--wm-color-gray);
}

.wm-button--text.wm-button--danger {
  color: var(--wm-color-error);
}

.wm-button--text.wm-button--danger:hover:not(:disabled),
.wm-button--text.wm-button--danger:active:not(:disabled) {
  background-color: var(--wm-color-error-surface);
}

/* Disabled */
.wm-button.wm-button--disabled,
.wm-button.wm-button--disabled:disabled {
  background-color: var(--wm-color-gray);
  border-color: transparent;
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-button.wm-button--outlined.wm-button--disabled,
.wm-button.wm-button--outlined.wm-button--disabled:disabled {
  background-color: var(--wm-color-white);
  border-color: var(--wm-color-line);
  color: var(--wm-color-muted);
}

.wm-button.wm-button--text.wm-button--disabled,
.wm-button.wm-button--text.wm-button--disabled:disabled {
  background-color: transparent;
  color: var(--wm-color-muted);
}

/* Loading (기존 폭 유지 + #F5F5F5 배경 + 확인 중 라벨) */
.wm-button.wm-button--loading,
.wm-button.wm-button--loading:disabled {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  color: var(--wm-color-sub);
  cursor: progress;
}

.wm-button__content,
.wm-button__loading {
  grid-area: stack;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--wm-space-2);
}

.wm-button__content--hidden {
  opacity: 0;
  pointer-events: none;
}

.wm-button__spinner {
  width: 14px;
  height: 14px;
  border: 2px solid var(--wm-color-muted);
  border-top-color: var(--wm-color-sub);
  border-radius: var(--wm-radius-full);
  animation: wm-spin 0.8s linear infinite;
}

@keyframes wm-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (prefers-reduced-motion: reduce) {
  .wm-button__spinner {
    animation: none;
  }
}
</style>
