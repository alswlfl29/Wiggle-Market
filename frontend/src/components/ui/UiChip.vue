<script setup lang="ts">
import { computed } from 'vue';

export type UiChipVariant = 'outlined' | 'filled';
export type UiChipTone = 'brand' | 'action' | 'neutral';
export type UiChipSize = 'xsmall' | 'small' | 'medium' | 'large';

export interface UiChipProps {
  label?: string;
  value?: string | number;
  selected?: boolean;
  disabled?: boolean;
  variant?: UiChipVariant;
  tone?: UiChipTone;
  size?: UiChipSize;
  showCheckmark?: boolean;
  removable?: boolean;
  removeLabel?: string;
  ariaLabel?: string;
  ariaDescribedby?: string;
}

const props = withDefaults(defineProps<UiChipProps>(), {
  label: undefined,
  value: undefined,
  selected: false,
  disabled: false,
  variant: 'filled',
  tone: 'brand',
  size: 'medium',
  showCheckmark: true,
  removable: false,
  removeLabel: undefined,
  ariaLabel: undefined,
  ariaDescribedby: undefined,
});

const emit = defineEmits<{
  'update:selected': [selected: boolean];
  select: [payload: { selected: boolean; value?: string | number }];
  click: [event: MouseEvent];
  remove: [value?: string | number];
}>();

const dataState = computed(() => {
  if (props.disabled) {
    return 'disabled';
  }
  if (props.selected) {
    return 'selected';
  }
  return 'default';
});

const resolvedRemoveLabel = computed(() => {
  if (props.removeLabel) {
    return props.removeLabel;
  }
  return props.label ? `${props.label} 필터 제거` : '필터 제거';
});

const chipClasses = computed(() => [
  'wm-chip',
  `wm-chip--${props.variant}`,
  `wm-chip--${props.tone}`,
  `wm-chip--${props.size}`,
  {
    'wm-chip--selected': props.selected,
    'wm-chip--disabled': props.disabled,
    'wm-chip--removable': props.removable,
  },
]);

function handleClick(event: MouseEvent) {
  if (props.disabled) {
    event.preventDefault();
    event.stopPropagation();
    return;
  }
  const nextSelected = !props.selected;
  emit('update:selected', nextSelected);
  emit('select', { selected: nextSelected, value: props.value });
  emit('click', event);
}

function handleRemove(event: MouseEvent) {
  if (props.disabled) {
    event.preventDefault();
    event.stopPropagation();
    return;
  }
  emit('remove', props.value);
}

function handleKeydown(event: KeyboardEvent) {
  if (props.disabled) {
    return;
  }
  if (props.removable && (event.key === 'Backspace' || event.key === 'Delete')) {
    event.preventDefault();
    emit('remove', props.value);
  }
}
</script>

<template>
  <span
    v-if="removable"
    :class="chipClasses"
    :data-state="dataState"
    :data-selected="selected ? 'true' : 'false'"
  >
    <button
      type="button"
      class="wm-chip__trigger"
      :disabled="disabled"
      :aria-pressed="selected ? 'true' : 'false'"
      :aria-disabled="disabled ? 'true' : undefined"
      :aria-label="ariaLabel"
      :aria-describedby="ariaDescribedby"
      @click="handleClick"
      @keydown="handleKeydown"
    >
      <span v-if="selected && showCheckmark" class="wm-chip__check" aria-hidden="true">✓</span>
      <span v-if="$slots.icon" class="wm-chip__icon" aria-hidden="true">
        <slot name="icon" />
      </span>
      <span class="wm-chip__label">
        <slot>{{ label }}</slot>
      </span>
    </button>
    <button
      type="button"
      class="wm-chip__remove"
      :disabled="disabled"
      :aria-label="resolvedRemoveLabel"
      @click="handleRemove"
    >
      <span aria-hidden="true">×</span>
    </button>
  </span>

  <button
    v-else
    type="button"
    :class="chipClasses"
    :disabled="disabled"
    :aria-pressed="selected ? 'true' : 'false'"
    :aria-disabled="disabled ? 'true' : undefined"
    :aria-label="ariaLabel"
    :aria-describedby="ariaDescribedby"
    :data-state="dataState"
    :data-selected="selected ? 'true' : 'false'"
    @click="handleClick"
  >
    <span v-if="selected && showCheckmark" class="wm-chip__check" aria-hidden="true">✓</span>
    <span v-if="$slots.icon" class="wm-chip__icon" aria-hidden="true">
      <slot name="icon" />
    </span>
    <span class="wm-chip__label">
      <slot>{{ label }}</slot>
    </span>
  </button>
</template>

<style scoped>
.wm-chip {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: max-content;
  gap: var(--wm-space-1);
  box-sizing: border-box;
  border: 1px solid transparent;
  border-radius: var(--wm-radius-sm);
  font-family: var(--wm-font-sans);
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
  user-select: none;
  transition:
    background-color var(--wm-transition-fast),
    border-color var(--wm-transition-fast),
    color var(--wm-transition-fast);
}

.wm-chip__label {
  white-space: nowrap;
  flex-shrink: 0;
}

button.wm-chip {
  cursor: pointer;
}

.wm-chip--xsmall {
  height: 24px;
  min-height: 24px;
  padding: 0 8px;
  border-radius: 6px;
  font-size: var(--wm-text-caption-size);
  line-height: 1.334;
}

.wm-chip--small {
  height: 32px;
  min-height: 32px;
  padding: 0 10px;
  border-radius: var(--wm-radius-sm);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-chip--medium {
  height: 36px;
  min-height: 36px;
  padding: 0 12px;
  border-radius: var(--wm-radius-sm);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-chip--large {
  height: 40px;
  min-height: 40px;
  padding: 0 14px;
  border-radius: var(--wm-radius-md);
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
}

.wm-chip--removable {
  padding: 0;
  gap: 0;
}

.wm-chip__trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--wm-space-1);
  height: 100%;
  padding: 0 var(--wm-space-1) 0 12px;
  border: 0;
  border-radius: inherit;
  background: transparent;
  color: inherit;
  font: inherit;
  cursor: pointer;
}

.wm-chip--xsmall .wm-chip__trigger {
  padding-left: 8px;
}

.wm-chip--small .wm-chip__trigger {
  padding-left: 10px;
}

.wm-chip--large .wm-chip__trigger {
  padding-left: 14px;
}

.wm-chip__remove {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  min-width: 24px;
  padding: 0 6px;
  border: 0;
  border-radius: 0 var(--wm-radius-sm) var(--wm-radius-sm) 0;
  background: transparent;
  color: inherit;
  font-size: 0.875rem;
  line-height: 1;
  cursor: pointer;
}

/* Default unselected variants */
.wm-chip--outlined {
  background-color: var(--wm-color-white);
  border-color: var(--wm-color-line);
  color: var(--wm-color-ink);
}

.wm-chip--filled {
  background-color: var(--wm-color-soft);
  border-color: transparent;
  color: var(--wm-color-ink);
}

/* Hover / active (unselected) */
button.wm-chip--outlined:hover:not(:disabled):not(.wm-chip--selected),
button.wm-chip--outlined:active:not(:disabled):not(.wm-chip--selected),
.wm-chip--removable.wm-chip--outlined:not(.wm-chip--disabled):not(.wm-chip--selected):hover {
  background-color: var(--wm-color-soft);
  border-color: var(--wm-color-muted);
}

button.wm-chip--filled:hover:not(:disabled):not(.wm-chip--selected),
button.wm-chip--filled:active:not(:disabled):not(.wm-chip--selected),
.wm-chip--removable.wm-chip--filled:not(.wm-chip--disabled):not(.wm-chip--selected):hover {
  background-color: var(--wm-color-line);
}

/* Selected states by tone (Figma 실트스톤 Filter/Action Chip 기준) */
.wm-chip--selected {
  font-weight: 700;
}

.wm-chip--selected.wm-chip--filled.wm-chip--brand {
  background-color: var(--wm-color-brand-primary);
  border-color: var(--wm-color-brand-primary);
  color: var(--wm-color-brand-on-primary);
}

.wm-chip--selected.wm-chip--filled.wm-chip--brand:hover:not(.wm-chip--disabled) {
  background-color: var(--wm-color-brand-secondary);
  border-color: var(--wm-color-brand-secondary);
}

.wm-chip--selected.wm-chip--outlined.wm-chip--brand {
  background-color: var(--wm-color-brand-surface);
  border-color: var(--wm-color-brand-primary);
  color: var(--wm-color-ink);
}

.wm-chip--selected.wm-chip--outlined.wm-chip--brand:hover:not(.wm-chip--disabled) {
  background-color: var(--wm-color-brand-primary);
}

.wm-chip--selected.wm-chip--filled.wm-chip--action {
  background-color: var(--wm-color-action);
  border-color: var(--wm-color-action);
  color: var(--wm-color-action-on);
}

.wm-chip--selected.wm-chip--filled.wm-chip--action:hover:not(.wm-chip--disabled) {
  background-color: var(--wm-color-action-hover);
  border-color: var(--wm-color-action-hover);
}

.wm-chip--selected.wm-chip--outlined.wm-chip--action {
  background-color: var(--wm-color-action-surface);
  border-color: var(--wm-color-info);
  color: var(--wm-color-info);
}

.wm-chip--selected.wm-chip--outlined.wm-chip--action:hover:not(.wm-chip--disabled) {
  background-color: #dce7ff;
}

.wm-chip--selected.wm-chip--neutral {
  background-color: var(--wm-color-ink);
  border-color: var(--wm-color-ink);
  color: var(--wm-color-white);
}

.wm-chip--selected.wm-chip--neutral:hover:not(.wm-chip--disabled) {
  background-color: var(--wm-color-ink-hover);
}

/* Focus-visible */
button.wm-chip:focus-visible,
.wm-chip__trigger:focus-visible,
.wm-chip__remove:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

/* Disabled */
.wm-chip--disabled,
.wm-chip--disabled .wm-chip__trigger,
.wm-chip--disabled .wm-chip__remove {
  cursor: not-allowed;
}

.wm-chip--disabled {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  color: var(--wm-color-muted);
}

.wm-chip__check {
  font-size: 0.875em;
  line-height: 1;
}

.wm-chip__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
</style>
