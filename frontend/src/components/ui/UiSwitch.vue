<script setup lang="ts">
import { computed, useId } from 'vue';

export interface UiSwitchProps {
  modelValue?: boolean;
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

const props = withDefaults(defineProps<UiSwitchProps>(), {
  modelValue: false,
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
  'update:modelValue': [checked: boolean];
  change: [checked: boolean];
  focus: [event: FocusEvent];
  blur: [event: FocusEvent];
}>();

const generatedId = useId();
const switchId = computed(() => props.id ?? `wm-switch-${generatedId}`);
const labelId = computed(() => `${switchId.value}-label`);
const messageId = computed(() => `${switchId.value}-message`);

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

function toggle() {
  if (props.disabled || props.readonly) {
    return;
  }
  const next = !props.modelValue;
  emit('update:modelValue', next);
  emit('change', next);
}
</script>

<template>
  <div class="wm-switch" :data-state="dataState">
    <div class="wm-switch__row">
      <button
        :id="switchId"
        type="button"
        role="switch"
        :name="name"
        :disabled="disabled"
        :aria-checked="modelValue ? 'true' : 'false'"
        :aria-label="ariaLabel"
        :aria-labelledby="!ariaLabel && (label || $slots.default) ? labelId : undefined"
        :aria-invalid="hasError ? 'true' : undefined"
        :aria-required="required ? 'true' : undefined"
        :aria-readonly="readonly ? 'true' : undefined"
        :aria-disabled="disabled ? 'true' : undefined"
        :aria-describedby="describedBy"
        :data-state="dataState"
        class="wm-switch__button"
        :class="{
          'wm-switch__button--checked': modelValue,
          'wm-switch__button--error': hasError,
          'wm-switch__button--disabled': disabled,
          'wm-switch__button--readonly': readonly && !disabled,
        }"
        @click="toggle"
        @focus="emit('focus', $event)"
        @blur="emit('blur', $event)"
      >
        <span class="wm-switch__track" aria-hidden="true">
          <span class="wm-switch__thumb" />
        </span>
      </button>

      <label
        v-if="label || $slots.default"
        :id="labelId"
        :for="switchId"
        class="wm-switch__label"
        :class="{
          'wm-switch__label--disabled': disabled,
          'wm-switch__label--readonly': readonly && !disabled,
        }"
      >
        <slot>{{ label }}</slot>
        <span v-if="required" class="wm-switch__required" aria-hidden="true">*</span>
        <span v-if="required" class="wm-sr-only">(필수)</span>
      </label>
    </div>

    <p
      v-if="activeMessage"
      :id="messageId"
      class="wm-switch__message"
      :class="{ 'wm-switch__message--error': hasError }"
      :role="hasError ? 'alert' : undefined"
    >
      {{ activeMessage }}
    </p>
  </div>
</template>

<style scoped>
.wm-switch {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-switch__row {
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-2);
  min-height: var(--wm-touch-min);
}

.wm-switch__button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: var(--wm-touch-min);
  min-height: var(--wm-touch-min);
  padding: 0;
  border: 0;
  border-radius: var(--wm-radius-full);
  background: transparent;
  cursor: pointer;
  flex-shrink: 0;
}

.wm-switch__button:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-switch__button--disabled {
  cursor: not-allowed;
}

.wm-switch__button--readonly {
  cursor: default;
}

.wm-switch__track {
  position: relative;
  display: inline-flex;
  align-items: center;
  box-sizing: border-box;
  width: 44px;
  height: 26px;
  padding: 2px;
  border: 1.5px solid var(--wm-color-muted);
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-gray);
  transition:
    background-color var(--wm-transition-fast),
    border-color var(--wm-transition-fast);
}

.wm-switch__button--checked .wm-switch__track {
  background-color: var(--wm-color-brand-primary);
  border-color: var(--wm-color-brand-secondary);
}

.wm-switch__button--error .wm-switch__track {
  border-color: var(--wm-color-error);
}

.wm-switch__button--disabled .wm-switch__track {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
}

.wm-switch__thumb {
  width: 19px;
  height: 19px;
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-white);
  box-shadow: 0 1px 2px rgb(0 0 0 / 0.16);
  transform: translateX(0);
  transition: transform var(--wm-transition-fast);
}

.wm-switch__button--checked .wm-switch__thumb {
  transform: translateX(18px);
}

.wm-switch__button--disabled .wm-switch__thumb {
  background-color: var(--wm-color-muted);
  box-shadow: none;
}

.wm-switch__label {
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-1);
  min-height: var(--wm-touch-min);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  cursor: pointer;
  user-select: none;
}

.wm-switch__label--disabled {
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-switch__label--readonly {
  cursor: default;
}

.wm-switch__required {
  color: var(--wm-color-error);
}

.wm-switch__message {
  margin: 0;
  padding-left: calc(44px + var(--wm-space-2));
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-switch__message--error {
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
