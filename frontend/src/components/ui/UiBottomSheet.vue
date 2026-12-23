<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, useId, watch } from 'vue';
import UiIconButton from './UiIconButton.vue';
import { focusInitialElement, lockBodyScroll, registerOverlay, restoreFocus } from './overlay';

export type UiBottomSheetHeight = 'hug' | 'fixed' | 'full';
export type UiBottomSheetCloseReason = 'backdrop' | 'escape' | 'close-button' | 'popstate';

export interface UiBottomSheetProps {
  open: boolean;
  title?: string;
  description?: string;
  height?: UiBottomSheetHeight;
  showHandle?: boolean;
  showCloseButton?: boolean;
  closeLabel?: string;
  closeOnBackdrop?: boolean;
  closeOnEsc?: boolean;
  loading?: boolean;
  teleport?: boolean | string;
  ariaLabel?: string;
}

const props = withDefaults(defineProps<UiBottomSheetProps>(), {
  title: undefined,
  description: undefined,
  height: 'hug',
  showHandle: true,
  showCloseButton: true,
  closeLabel: '닫기',
  closeOnBackdrop: true,
  closeOnEsc: true,
  loading: false,
  teleport: true,
  ariaLabel: undefined,
});

const emit = defineEmits<{
  'update:open': [value: boolean];
  close: [reason: UiBottomSheetCloseReason];
}>();

const panelRef = ref<HTMLElement | null>(null);
const uid = useId();
const titleId = computed(() => `wm-sheet-title-${uid}`);
const descriptionId = computed(() => `wm-sheet-desc-${uid}`);

const teleportTarget = computed(() =>
  typeof props.teleport === 'string' ? props.teleport : 'body',
);
const teleportDisabled = computed(() => props.teleport === false);

let releaseScrollLock: (() => void) | null = null;
let unregisterOverlay: (() => void) | null = null;
let previousFocus: HTMLElement | null = null;

function requestClose(reason: UiBottomSheetCloseReason) {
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
      class="wm-sheet__backdrop"
      data-testid="wm-sheet-backdrop"
      @click.self="handleBackdropClick"
    >
      <div
        ref="panelRef"
        class="wm-sheet__panel"
        :class="`wm-sheet__panel--${height}`"
        role="dialog"
        aria-modal="true"
        :aria-labelledby="title ? titleId : undefined"
        :aria-describedby="description ? descriptionId : undefined"
        :aria-label="!title ? ariaLabel : undefined"
        :aria-busy="loading ? 'true' : undefined"
        tabindex="-1"
      >
        <div v-if="showHandle" class="wm-sheet__handle-wrap" aria-hidden="true">
          <span class="wm-sheet__handle" />
        </div>

        <header v-if="$slots.header || title || showCloseButton" class="wm-sheet__header">
          <div class="wm-sheet__header-main">
            <slot name="header">
              <h2 v-if="title" :id="titleId" class="wm-sheet__title">{{ title }}</h2>
            </slot>
          </div>
          <UiIconButton
            v-if="showCloseButton"
            class="wm-sheet__close"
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
          class="wm-sheet__body"
          data-testid="wm-sheet-body"
        >
          <p v-if="description" :id="descriptionId" class="wm-sheet__description">
            {{ description }}
          </p>
          <slot />
        </div>

        <footer v-if="$slots.footer" class="wm-sheet__footer">
          <slot name="footer" />
        </footer>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.wm-sheet__backdrop {
  position: fixed;
  inset: 0;
  z-index: var(--wm-z-sheet);
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background-color: var(--wm-color-overlay);
}

.wm-sheet__panel {
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: var(--wm-viewport-mobile);
  max-height: calc(100dvh - 48px);
  overflow: hidden;
  border-radius: 16px 16px 0 0;
  background-color: var(--wm-color-white);
  color: var(--wm-color-ink);
  box-shadow: var(--wm-shadow-sheet);
}

.wm-sheet__panel:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: -2px;
}

.wm-sheet__panel--hug {
  height: auto;
}

.wm-sheet__panel--fixed {
  height: min(65dvh, 540px);
}

.wm-sheet__panel--full {
  height: calc(100dvh - 48px);
}

.wm-sheet__handle-wrap {
  display: flex;
  justify-content: center;
  padding: var(--wm-space-2) 0 var(--wm-space-1);
  flex-shrink: 0;
}

.wm-sheet__handle {
  width: 36px;
  height: 4px;
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-line);
}

.wm-sheet__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  padding: var(--wm-space-3) var(--wm-space-4) var(--wm-space-2) var(--wm-gutter);
  flex-shrink: 0;
}

.wm-sheet__header-main {
  min-width: 0;
  flex: 1;
}

.wm-sheet__title {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-sheet__close {
  flex-shrink: 0;
}

.wm-sheet__body {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: var(--wm-space-2) var(--wm-gutter) var(--wm-space-5);
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-ink);
}

.wm-sheet__description {
  margin: 0 0 var(--wm-space-4);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  white-space: pre-line;
  word-break: keep-all;
}

.wm-sheet__footer {
  flex-shrink: 0;
  padding: var(--wm-space-3) var(--wm-gutter)
    calc(var(--wm-space-5) + env(safe-area-inset-bottom, 0px));
  border-top: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}
</style>
