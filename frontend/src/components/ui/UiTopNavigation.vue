<script setup lang="ts">
import { computed, useSlots } from 'vue';
import UiIconButton from './UiIconButton.vue';

export type UiTopNavigationVariant = 'normal' | 'extended' | 'floating';
export type UiTopNavigationAlign = 'center' | 'left';

export interface UiTopNavigationProps {
  title?: string;
  variant?: UiTopNavigationVariant;
  align?: UiTopNavigationAlign;
  showBack?: boolean;
  backLabel?: string;
  sticky?: boolean;
  bordered?: boolean;
  elevated?: boolean;
  ariaLabel?: string;
}

const props = withDefaults(defineProps<UiTopNavigationProps>(), {
  title: '',
  variant: 'normal',
  align: 'center',
  showBack: false,
  backLabel: '뒤로 가기',
  sticky: true,
  bordered: false,
  elevated: false,
  ariaLabel: '상단 내비게이션',
});

const emit = defineEmits<{
  back: [];
}>();

const slots = useSlots();

const hasLeading = computed(() => Boolean(slots.leading) || props.showBack);
const hasTrailing = computed(() => Boolean(slots.trailing));
const hasTitle = computed(() => Boolean(slots.title) || props.title.trim().length > 0);
const hasToolbar = computed(() => Boolean(slots.toolbar));

const headerClasses = computed(() => [
  'wm-top-nav',
  `wm-top-nav--${props.variant}`,
  `wm-top-nav--align-${props.align}`,
  {
    'wm-top-nav--sticky': props.sticky,
    'wm-top-nav--bordered': props.bordered || props.elevated,
    'wm-top-nav--elevated': props.elevated,
  },
]);
</script>

<template>
  <header :class="headerClasses" :aria-label="ariaLabel">
    <div class="wm-top-nav__bar">
      <div class="wm-top-nav__leading">
        <slot name="leading">
          <UiIconButton
            v-if="showBack"
            variant="ghost"
            tone="neutral"
            size="medium"
            v-bind="{ ariaLabel: backLabel }"
            @click="emit('back')"
          >
            <svg viewBox="0 0 24 24" width="24" height="24" fill="none" aria-hidden="true">
              <path
                d="M15 6L9 12L15 18"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
              />
            </svg>
          </UiIconButton>
        </slot>
      </div>

      <div
        v-if="variant !== 'extended' && hasTitle"
        class="wm-top-nav__title-wrap"
        :class="{
          'wm-top-nav__title-wrap--left': align === 'left',
          'wm-top-nav__title-wrap--no-leading': !hasLeading && align === 'left',
        }"
      >
        <slot name="title">
          <span class="wm-top-nav__title">{{ title }}</span>
        </slot>
      </div>
      <div v-else class="wm-top-nav__spacer" aria-hidden="true" />

      <div class="wm-top-nav__trailing" :class="{ 'wm-top-nav__trailing--empty': !hasTrailing }">
        <slot name="trailing" />
      </div>
    </div>

    <div v-if="variant === 'extended' && hasTitle" class="wm-top-nav__extended">
      <slot name="title">
        <span class="wm-top-nav__extended-title">{{ title }}</span>
      </slot>
    </div>

    <div v-if="hasToolbar" class="wm-top-nav__toolbar">
      <slot name="toolbar" />
    </div>
  </header>
</template>

<style scoped>
.wm-top-nav {
  position: relative;
  width: 100%;
  box-sizing: border-box;
  padding-top: var(--wm-safe-area-top);
  background-color: var(--wm-color-white);
  color: var(--wm-color-ink);
  z-index: var(--wm-z-header);
  transition:
    background-color var(--wm-transition-fast),
    border-color var(--wm-transition-fast),
    box-shadow var(--wm-transition-fast);
}

.wm-top-nav--sticky {
  position: sticky;
  top: 0;
}

.wm-top-nav--floating {
  background-color: color-mix(in srgb, var(--wm-color-white) 90%, transparent);
  backdrop-filter: blur(8px);
}

.wm-top-nav--bordered {
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-top-nav--elevated {
  box-shadow: 0 2px 8px rgba(34, 34, 34, 0.06);
}

.wm-top-nav__bar {
  display: grid;
  grid-template-columns: minmax(44px, auto) minmax(0, 1fr) minmax(44px, auto);
  align-items: center;
  gap: var(--wm-space-2);
  min-height: var(--wm-header-height);
  padding: 0 var(--wm-space-3);
}

.wm-top-nav--align-left .wm-top-nav__bar {
  grid-template-columns: auto minmax(0, 1fr) auto;
  padding: 0 var(--wm-space-3) 0 var(--wm-space-4);
}

.wm-top-nav__leading,
.wm-top-nav__trailing {
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-1);
  min-height: var(--wm-touch-min);
}

.wm-top-nav__leading {
  justify-content: flex-start;
}

.wm-top-nav__trailing {
  justify-content: flex-end;
}

.wm-top-nav__trailing--empty {
  min-width: var(--wm-touch-min);
}

.wm-top-nav--align-left .wm-top-nav__trailing--empty {
  min-width: 0;
}

.wm-top-nav__title-wrap {
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 0;
}

.wm-top-nav__title-wrap--left {
  justify-content: flex-start;
}

.wm-top-nav__title-wrap--no-leading {
  padding-left: var(--wm-space-1);
}

.wm-top-nav__title {
  display: block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-top-nav__spacer {
  min-width: 0;
}

.wm-top-nav__extended {
  padding: var(--wm-space-1) var(--wm-gutter) var(--wm-space-3);
}

.wm-top-nav__extended-title {
  display: block;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-top-nav__toolbar {
  padding: 0 var(--wm-gutter) var(--wm-space-3);
}

@media (max-width: 359px) {
  .wm-top-nav__bar {
    padding: 0 var(--wm-space-2);
  }

  .wm-top-nav__extended,
  .wm-top-nav__toolbar {
    padding-left: var(--wm-gutter-narrow);
    padding-right: var(--wm-gutter-narrow);
  }
}
</style>
