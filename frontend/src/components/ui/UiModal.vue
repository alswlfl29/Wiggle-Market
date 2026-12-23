<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, useId, watch } from 'vue';
import UiIconButton from './UiIconButton.vue';
import { focusInitialElement, lockBodyScroll, registerOverlay, restoreFocus } from './overlay';

export type UiModalSize = 'small' | 'medium' | 'large' | 'full';
export type UiModalCloseReason = 'backdrop' | 'escape' | 'close-button' | 'popstate';

export interface UiModalProps {
  open: boolean;
  title?: string;
  description?: string;
  size?: UiModalSize;
  closeOnBackdrop?: boolean;
  closeOnEsc?: boolean;
  showCloseButton?: boolean;
  closeLabel?: string;
  loading?: boolean;
  teleport?: boolean | string;
  ariaLabel?: string;
}

const props = withDefaults(defineProps<UiModalProps>(), {
  title: undefined,
  description: undefined,
  size: 'medium',
  closeOnBackdrop: true,
  closeOnEsc: true,
  showCloseButton: true,
  closeLabel: '닫기',
  loading: false,
  teleport: true,
  ariaLabel: undefined,
});

const emit = defineEmits<{
  'update:open': [value: boolean];
  close: [reason: UiModalCloseReason];
}>();

const panelRef = ref<HTMLElement | null>(null);
const uid = useId();
const titleId = computed(() => `wm-modal-title-${uid}`);
const descriptionId = computed(() => `wm-modal-desc-${uid}`);

const teleportTarget = computed(() =>
  typeof props.teleport === 'string' ? props.teleport : 'body',
);
const teleportDisabled = computed(() => props.teleport === false);

let releaseScrollLock: (() => void) | null = null;
let unregisterOverlay: (() => void) | null = null;
let previousFocus: HTMLElement | null = null;

function requestClose(reason: UiModalCloseReason) {
  if (props.loading) {
    return;
  }
  emit('close', reason);
  emit('update:open', false);
}

function handleBackdropClick() {
  if (!props.closeOnBackdrop) {
    return;
  }
  requestClose('backdrop');
}

function handleEscape(event: KeyboardEvent) {
  if (props.closeOnEsc && !props.loading) {
    event.preventDefault();
    event.stopPropagation();
    requestClose('escape');
  }
}

function handlePopState(): boolean {
  if (props.loading) {
    return false;
  }
  requestClose('popstate');
  return true;
}

function cleanupOverlay(shouldRestoreFocus: boolean) {
  if (unregisterOverlay) {
    unregisterOverlay();
    unregisterOverlay = null;
  }
  if (releaseScrollLock) {
    releaseScrollLock();
    releaseScrollLock = null;
  }
  if (shouldRestoreFocus) {
    const target = previousFocus;
    previousFocus = null;
    restoreFocus(target);
  } else {
    previousFocus = null;
  }
}

watch(
  () => props.open,
  async (isOpen, wasOpen) => {
    if (isOpen) {
      if (typeof document !== 'undefined') {
        previousFocus = document.activeElement as HTMLElement | null;
      }
      if (!releaseScrollLock) {
        releaseScrollLock = lockBodyScroll();
      }
      if (!unregisterOverlay) {
        unregisterOverlay = registerOverlay({
          getContainer: () => panelRef.value,
          onEscape: handleEscape,
          onPopState: handlePopState,
        });
      }
      await nextTick();
      if (!props.open) {
        return;
      }
      focusInitialElement(panelRef.value);
    } else if (wasOpen) {
      cleanupOverlay(true);
    }
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  cleanupOverlay(props.open);
});
</script>

<template>
  <Teleport :to="teleportTarget" :disabled="teleportDisabled">
    <div
      v-if="open"
      class="wm-modal__backdrop"
      :class="{ 'wm-modal__backdrop--full': size === 'full' }"
      data-testid="wm-modal-backdrop"
      @click.self="handleBackdropClick"
    >
      <div
        ref="panelRef"
        class="wm-modal__panel"
        :class="`wm-modal__panel--${size}`"
        role="dialog"
        aria-modal="true"
        :aria-labelledby="title ? titleId : undefined"
        :aria-describedby="description ? descriptionId : undefined"
        :aria-label="!title ? ariaLabel : undefined"
        :aria-busy="loading ? 'true' : undefined"
        tabindex="-1"
      >
        <header v-if="$slots.header || title || showCloseButton" class="wm-modal__header">
          <div class="wm-modal__header-main">
            <slot name="header">
              <h2 v-if="title" :id="titleId" class="wm-modal__title">{{ title }}</h2>
            </slot>
          </div>
          <UiIconButton
            v-if="showCloseButton"
            class="wm-modal__close"
            variant="ghost"
            tone="neutral"
            v-bind="{ ariaLabel: closeLabel }"
            :disabled="loading"
            @click="requestClose('close-button')"
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <path
                d="M18 6L6 18M6 6l12 12"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
              />
            </svg>
          </UiIconButton>
        </header>

        <div
          v-if="description || $slots.default"
          class="wm-modal__body"
          data-testid="wm-modal-body"
        >
          <p v-if="description" :id="descriptionId" class="wm-modal__description">
            {{ description }}
          </p>
          <slot />
        </div>

        <footer v-if="$slots.footer" class="wm-modal__footer">
          <slot name="footer" />
        </footer>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.wm-modal__backdrop {
  position: fixed;
  inset: 0;
  z-index: var(--wm-z-modal);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--wm-gutter);
  background-color: var(--wm-color-overlay);
}

.wm-modal__backdrop--full {
  padding: 0;
}

.wm-modal__panel {
  display: flex;
  flex-direction: column;
  width: 100%;
  max-height: calc(100dvh - 48px);
  overflow: hidden;
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  color: var(--wm-color-ink);
  box-shadow: var(--wm-shadow-modal);
}

.wm-modal__panel:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-modal__panel--small {
  max-width: 312px;
}

.wm-modal__panel--medium {
  max-width: 350px;
}

.wm-modal__panel--large {
  max-width: 440px;
}

.wm-modal__panel--full {
  max-width: var(--wm-viewport-mobile);
  height: 100dvh;
  max-height: 100dvh;
  border-radius: 0;
}

.wm-modal__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  padding: var(--wm-space-4) var(--wm-space-4) var(--wm-space-2) var(--wm-space-5);
  flex-shrink: 0;
}

.wm-modal__header-main {
  min-width: 0;
  flex: 1;
}

.wm-modal__title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-modal__close {
  flex-shrink: 0;
}

.wm-modal__body {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: var(--wm-space-2) var(--wm-space-5) var(--wm-space-5);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-modal__description {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  white-space: pre-line;
  word-break: keep-all;
}

.wm-modal__description + :deep(*) {
  margin-top: var(--wm-space-4);
}

.wm-modal__footer {
  flex-shrink: 0;
  padding: var(--wm-space-3) var(--wm-space-5)
    calc(var(--wm-space-5) + env(safe-area-inset-bottom, 0px));
  border-top: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}
</style>
