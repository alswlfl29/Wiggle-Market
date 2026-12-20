<script setup lang="ts">
import { computed, useId } from 'vue';

export interface UiCheckboxProps {
  modelValue?: boolean;
  id?: string;
  name?: string;
  value?: string | number;
  label?: string;
  hint?: string;
  error?: string;
  indeterminate?: boolean;
  required?: boolean;
  disabled?: boolean;
  readonly?: boolean;
  ariaLabel?: string;
  ariaDescribedby?: string;
}

const props = withDefaults(defineProps<UiCheckboxProps>(), {
  modelValue: false,
  id: undefined,
  name: undefined,
  value: undefined,
  label: undefined,
  hint: undefined,
  error: undefined,
  indeterminate: false,
  required: false,
  disabled: false,
  readonly: false,
  ariaLabel: undefined,
  ariaDescribedby: undefined,
});

const emit = defineEmits<{
  'update:modelValue': [checked: boolean];
  change: [checked: boolean];
  focus: [event: FocusEvent];
  blur: [event: FocusEvent];
}>();

const generatedId = useId();
const inputId = computed(() => props.id ?? `wm-checkbox-${generatedId}`);
const messageId = computed(() => `${inputId.value}-message`);

const hasError = computed(() => Boolean(props.error));
const activeMessage = computed(() => props.error ?? props.hint);

const dataState = computed(() => {
  if (props.disabled) {
    return 'disabled';
  }
  if (props.readonly) {
    return 'readonly';
  }
  if (hasError.value) {
    return 'error';
  }
  if (props.indeterminate) {
    return 'indeterminate';
  }
  return props.modelValue ? 'checked' : 'unchecked';
});

const describedBy = computed(() => {
  const ids: string[] = [];
  if (props.ariaDescribedby) {
    ids.push(props.ariaDescribedby);
  }
  if (activeMessage.value) {
    ids.push(messageId.value);
  }
  return ids.length > 0 ? ids.join(' ') : undefined;
});

function handleClick(event: MouseEvent) {
  if (props.disabled || props.readonly) {
    event.preventDefault();
  }
}

function handleChange(event: Event) {
  const target = event.target as HTMLInputElement;
  if (props.disabled || props.readonly) {
    target.checked = props.modelValue;
    return;
  }
  emit('update:modelValue', target.checked);
  emit('change', target.checked);
}
</script>

<template>
  <div class="wm-choice" :data-state="dataState">
    <label
      :for="inputId"
      class="wm-choice__label"
      :class="{
        'wm-choice__label--disabled': disabled,
        'wm-choice__label--readonly': readonly && !disabled,
      }"
    >
      <span class="wm-checkbox__control">
        <input
          :id="inputId"
          type="checkbox"
          :name="name"
          :value="value"
          :checked="modelValue"
          :indeterminate="indeterminate"
          :required="required"
          :disabled="disabled"
          :aria-label="ariaLabel"
          :aria-invalid="hasError ? 'true' : undefined"
          :aria-required="required ? 'true' : undefined"
          :aria-readonly="readonly ? 'true' : undefined"
          :aria-describedby="describedBy"
          :data-state="dataState"
          class="wm-choice__input"
          @click="handleClick"
          @change="handleChange"
          @focus="emit('focus', $event)"
          @blur="emit('blur', $event)"
        />
        <span
          class="wm-checkbox__box"
          :class="{
            'wm-checkbox__box--checked': modelValue || indeterminate,
            'wm-checkbox__box--error': hasError,
            'wm-checkbox__box--disabled': disabled,
          }"
          aria-hidden="true"
        >
          <span v-if="indeterminate" class="wm-checkbox__mark">−</span>
          <span v-else-if="modelValue" class="wm-checkbox__mark">✓</span>
        </span>
      </span>

      <span v-if="label || $slots.default" class="wm-choice__text">
        <slot>{{ label }}</slot>
        <span v-if="required" class="wm-choice__required" aria-hidden="true">*</span>
        <span v-if="required" class="wm-sr-only">(필수)</span>
      </span>
    </label>

    <p
      v-if="activeMessage"
      :id="messageId"
      class="wm-choice__message"
      :class="{ 'wm-choice__message--error': hasError }"
      :role="hasError ? 'alert' : undefined"
    >
      {{ activeMessage }}
    </p>
  </div>
</template>

<style scoped>
.wm-choice {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-choice__label {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-2);
  min-width: var(--wm-touch-min);
  min-height: var(--wm-touch-min);
  cursor: pointer;
  user-select: none;
}

.wm-choice__label--disabled {
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-choice__label--readonly {
  cursor: default;
}

.wm-checkbox__control {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  flex-shrink: 0;
}

.wm-choice__input {
  position: absolute;
  inset: -11px;
  margin: 0;
  opacity: 0;
  cursor: inherit;
}

.wm-checkbox__box {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: 22px;
  height: 22px;
  border: 1.5px solid var(--wm-color-muted);
  border-radius: 6px;
  background-color: var(--wm-color-white);
  color: var(--wm-color-brand-on-primary);
  transition:
    background-color var(--wm-transition-fast),
    border-color var(--wm-transition-fast);
}

.wm-choice__label:hover:not(.wm-choice__label--disabled)
  .wm-checkbox__box:not(.wm-checkbox__box--checked) {
  border-color: var(--wm-color-ink);
}

.wm-choice__input:focus-visible + .wm-checkbox__box {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-checkbox__box--checked {
  background-color: var(--wm-color-brand-primary);
  border-color: var(--wm-color-brand-primary);
}

.wm-checkbox__box--error {
  border-color: var(--wm-color-error);
}

.wm-checkbox__box--disabled {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  color: var(--wm-color-muted);
}

.wm-checkbox__mark {
  font-size: 0.875rem;
  font-weight: 700;
  line-height: 1;
}

.wm-choice__text {
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-1);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
}

.wm-choice__label--disabled .wm-choice__text {
  color: var(--wm-color-muted);
}

.wm-choice__required {
  color: var(--wm-color-error);
}

.wm-choice__message {
  margin: 0;
  padding-left: calc(22px + var(--wm-space-2));
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-choice__message--error {
  color: var(--wm-color-error);
}

.wm-sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}
</style>
