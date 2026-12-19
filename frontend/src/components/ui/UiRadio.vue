<script setup lang="ts">
import { computed, useId } from 'vue';

export type UiRadioValue = string | number | boolean;

export interface UiRadioProps {
  modelValue?: UiRadioValue | null;
  value: UiRadioValue;
  id?: string;
  name?: string;
  label?: string;
  hint?: string;
  error?: string;
  required?: boolean;
  disabled?: boolean;
  readonly?: boolean;
  ariaLabel?: string;
  ariaDescribedby?: string;
}

const props = withDefaults(defineProps<UiRadioProps>(), {
  modelValue: null,
  id: undefined,
  name: undefined,
  label: undefined,
  hint: undefined,
  error: undefined,
  required: false,
  disabled: false,
  readonly: false,
  ariaLabel: undefined,
  ariaDescribedby: undefined,
});

const emit = defineEmits<{
  'update:modelValue': [value: UiRadioValue];
  change: [value: UiRadioValue];
  focus: [event: FocusEvent];
  blur: [event: FocusEvent];
}>();

const generatedId = useId();
const inputId = computed(() => props.id ?? `wm-radio-${generatedId}`);
const messageId = computed(() => `${inputId.value}-message`);

const isChecked = computed(() => props.modelValue === props.value);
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
  return isChecked.value ? 'checked' : 'unchecked';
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
    target.checked = isChecked.value;
    return;
  }
  emit('update:modelValue', props.value);
  emit('change', props.value);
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
      <span class="wm-radio__control">
        <input
          :id="inputId"
          type="radio"
          :name="name"
          :value="String(value)"
          :checked="isChecked"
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
          class="wm-radio__circle"
          :class="{
            'wm-radio__circle--checked': isChecked,
            'wm-radio__circle--error': hasError,
            'wm-radio__circle--disabled': disabled,
          }"
          aria-hidden="true"
        >
          <span v-if="isChecked" class="wm-radio__dot" />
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

.wm-radio__control {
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

.wm-radio__circle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: 22px;
  height: 22px;
  border: 1.5px solid var(--wm-color-muted);
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-white);
  transition:
    border-color var(--wm-transition-fast),
    background-color var(--wm-transition-fast);
}

.wm-choice__label:hover:not(.wm-choice__label--disabled)
  .wm-radio__circle:not(.wm-radio__circle--checked) {
  border-color: var(--wm-color-ink);
}

.wm-choice__input:focus-visible + .wm-radio__circle {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-radio__circle--checked {
  border-color: var(--wm-color-brand-secondary);
  background-color: var(--wm-color-brand-primary);
}

.wm-radio__circle--error {
  border-color: var(--wm-color-error);
}

.wm-radio__circle--disabled {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
}

.wm-radio__dot {
  width: 8px;
  height: 8px;
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-brand-on-primary);
}

.wm-radio__circle--disabled .wm-radio__dot {
  background-color: var(--wm-color-muted);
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
