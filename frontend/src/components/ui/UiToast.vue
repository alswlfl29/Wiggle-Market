<script setup lang="ts">
import { computed, onBeforeUnmount, watch } from 'vue';

export type UiToastVariant = 'normal' | 'positive' | 'cautionary' | 'negative';
export type UiToastPosition = 'bottom' | 'top';
export type UiToastCloseReason = 'timeout' | 'manual';

export interface UiToastProps {
  open: boolean;
  message: string;
  variant?: UiToastVariant;
  leadingIcon?: boolean;
  duration?: number;
  position?: UiToastPosition;
  teleport?: boolean | string;
}

const props = withDefaults(defineProps<UiToastProps>(), {
  variant: 'normal',
  leadingIcon: true,
  duration: 3000,
  position: 'bottom',
  teleport: true,
});

const emit = defineEmits<{
  'update:open': [value: boolean];
  close: [reason: UiToastCloseReason];
}>();

const teleportTarget = computed(() =>
  typeof props.teleport === 'string' ? props.teleport : 'body',
);
const teleportDisabled = computed(() => props.teleport === false);

const ariaRole = computed(() => (props.variant === 'negative' ? 'alert' : 'status'));
const ariaLive = computed(() => (props.variant === 'negative' ? 'assertive' : 'polite'));

let timerId: ReturnType<typeof setTimeout> | null = null;

function clearTimer() {
  if (timerId !== null) {
    clearTimeout(timerId);
    timerId = null;
  }
}

function dismiss(reason: UiToastCloseReason) {
  clearTimer();
  emit('close', reason);
  emit('update:open', false);
}

function scheduleDismiss() {
  clearTimer();
  if (!props.open || props.duration <= 0) {
    return;
  }
  timerId = setTimeout(() => {
    dismiss('timeout');
  }, props.duration);
}

watch(
  () => [props.open, props.message, props.duration] as const,
  ([isOpen]) => {
    if (isOpen) {
      scheduleDismiss();
    } else {
      clearTimer();
    }
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  clearTimer();
});
</script>

<template>
  <Teleport :to="teleportTarget" :disabled="teleportDisabled">
    <div
      v-if="open"
      class="wm-toast__container"
      :class="`wm-toast__container--${position}`"
      data-testid="wm-toast-container"
    >
      <div
        class="wm-toast"
        :class="`wm-toast--${variant}`"
        :role="ariaRole"
        :aria-live="ariaLive"
        aria-atomic="true"
        :data-variant="variant"
      >
        <span v-if="leadingIcon" class="wm-toast__icon" aria-hidden="true">
          <slot name="icon">
            <svg
              v-if="variant === 'positive'"
              width="20"
              height="20"
              viewBox="0 0 24 24"
              fill="none"
            >
              <circle cx="12" cy="12" r="10" fill="var(--wm-color-positive)" />
              <path
                d="M8 12.5l2.5 2.5L16.5 9"
                stroke="#ffffff"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
              />
            </svg>
            <svg
              v-else-if="variant === 'cautionary'"
              width="20"
              height="20"
              viewBox="0 0 24 24"
              fill="none"
            >
              <path
                d="M10.29 3.86L1.82 18a2 2 0 001.71 3h16.94a2 2 0 001.71-3L13.71 3.86a2 2 0 00-3.42 0z"
                fill="var(--wm-color-delay)"
              />
              <path
                d="M12 9v4M12 17h.01"
                stroke="#ffffff"
                stroke-width="2"
                stroke-linecap="round"
              />
            </svg>
            <svg
              v-else-if="variant === 'negative'"
              width="20"
              height="20"
              viewBox="0 0 24 24"
              fill="none"
            >
              <circle cx="12" cy="12" r="10" fill="var(--wm-color-error)" />
              <path
                d="M12 8v5M12 16.5h.01"
                stroke="#ffffff"
                stroke-width="2"
                stroke-linecap="round"
              />
            </svg>
            <svg v-else width="20" height="20" viewBox="0 0 24 24" fill="none">
              <circle cx="12" cy="12" r="9" stroke="currentColor" stroke-width="1.8" />
              <path
                d="M12 10.5v5M12 7.5h.01"
                stroke="currentColor"
                stroke-width="1.8"
                stroke-linecap="round"
              />
            </svg>
          </slot>
        </span>

        <span class="wm-toast__message">{{ message }}</span>

        <div v-if="$slots.action" class="wm-toast__action">
          <slot name="action" :dismiss="() => dismiss('manual')" />
        </div>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.wm-toast__container {
  position: fixed;
  left: 0;
  right: 0;
  z-index: var(--wm-z-toast);
  display: flex;
  justify-content: center;
  padding: 0 var(--wm-gutter);
  pointer-events: none;
}

.wm-toast__container--bottom {
  bottom: calc(76px + env(safe-area-inset-bottom, 0px));
}

.wm-toast__container--top {
  top: calc(var(--wm-space-4) + env(safe-area-inset-top, 0px));
}

.wm-toast {
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-3);
  width: 100%;
  max-width: calc(var(--wm-viewport-mobile) - var(--wm-gutter) * 2);
  min-height: 48px;
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-toast-bg);
  color: var(--wm-color-white);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 500;
  box-shadow: var(--wm-shadow-toast);
  pointer-events: auto;
}

.wm-toast__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  color: var(--wm-color-white);
}

.wm-toast__message {
  flex: 1 1 auto;
  min-width: 0;
  word-break: keep-all;
}

.wm-toast__action {
  flex-shrink: 0;
}
</style>
