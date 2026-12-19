<script setup lang="ts">
import { computed, useId } from 'vue';

export type UiSelectSize = 'small' | 'medium' | 'large';
export type UiSelectStatus = 'default' | 'error' | 'success';

export interface UiSelectOption {
  label: string;
  value: string | number;
  disabled?: boolean;
}

export interface UiSelectProps {
  modelValue?: string | number | null;
  options: UiSelectOption[];
  id?: string;
  name?: string;
  size?: UiSelectSize;
  label?: string;
  placeholder?: string;
  hint?: string;
  error?: string;
  successMessage?: string;
  status?: UiSelectStatus;
  required?: boolean;
  disabled?: boolean;
  readonly?: boolean;
  ariaLabel?: string;
  ariaDescribedby?: string;
}

const props = withDefaults(defineProps<UiSelectProps>(), {
  modelValue: '',
  id: undefined,
  name: undefined,
  size: 'medium',
  label: undefined,
  placeholder: undefined,
  hint: undefined,
  error: undefined,
  successMessage: undefined,
  status: 'default',
  required: false,
  disabled: false,
  readonly: false,
  ariaLabel: undefined,
  ariaDescribedby: undefined,
});

const emit = defineEmits<{
  'update:modelValue': [value: string];
  change: [value: string];
  focus: [event: FocusEvent];
  blur: [event: FocusEvent];
}>();

const generatedId = useId();
const selectId = computed(() => props.id ?? `wm-select-${generatedId}`);
const messageId = computed(() => `${selectId.value}-message`);

const stringValue = computed(() =>
  props.modelValue === null || props.modelValue === undefined ? '' : String(props.modelValue),
);

const isPlaceholderSelected = computed(
  () => Boolean(props.placeholder) && stringValue.value === '',
);

const resolvedStatus = computed<UiSelectStatus>(() => {
  if (props.error) {
    return 'error';
  }
  if (props.status !== 'default') {
    return props.status;
  }
  if (props.successMessage) {
    return 'success';
  }
  return 'default';
});

const dataState = computed(() => {
  if (props.disabled) {
    return 'disabled';
  }
  if (props.readonly) {
    return 'readonly';
  }
  return resolvedStatus.value;
});

const activeMessage = computed(() => {
  if (props.error) {
    return props.error;
  }
  if (resolvedStatus.value === 'success' && props.successMessage) {
    return props.successMessage;
  }
  return props.hint;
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

function handleMouseDown(event: MouseEvent) {
  if (props.readonly && !props.disabled) {
    event.preventDefault();
    (event.currentTarget as HTMLSelectElement | null)?.focus();
  }
}

function handleKeyDown(event: KeyboardEvent) {
  if (!props.readonly || props.disabled) {
    return;
  }
  if (['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', ' ', 'Enter'].includes(event.key)) {
    event.preventDefault();
  }
}

function handleChange(event: Event) {
  const target = event.target as HTMLSelectElement;
  if (props.disabled || props.readonly) {
    target.value = stringValue.value;
    return;
  }
  emit('update:modelValue', target.value);
  emit('change', target.value);
}
</script>

<template>
  <div class="wm-field" :data-state="dataState">
    <label v-if="label" :for="selectId" class="wm-field__label">
      <span>{{ label }}</span>
      <span v-if="required" class="wm-field__required" aria-hidden="true">*</span>
      <span v-if="required" class="wm-sr-only">(필수)</span>
    </label>

    <div
      class="wm-select__control"
      :class="[
        `wm-select__control--${size}`,
        {
          'wm-select__control--error': resolvedStatus === 'error',
          'wm-select__control--success': resolvedStatus === 'success',
          'wm-select__control--disabled': disabled,
          'wm-select__control--readonly': readonly && !disabled,
        },
      ]"
    >
      <select
        :id="selectId"
        :name="name"
        :value="stringValue"
        :required="required"
        :disabled="disabled"
        :aria-label="ariaLabel"
        :aria-invalid="resolvedStatus === 'error' ? 'true' : undefined"
        :aria-required="required ? 'true' : undefined"
        :aria-readonly="readonly ? 'true' : undefined"
        :aria-describedby="describedBy"
        :data-state="dataState"
        class="wm-select__input"
        :class="{ 'wm-select__input--placeholder': isPlaceholderSelected }"
        @mousedown="handleMouseDown"
        @keydown="handleKeyDown"
        @change="handleChange"
        @focus="emit('focus', $event)"
        @blur="emit('blur', $event)"
      >
        <option v-if="placeholder" value="" disabled>
          {{ placeholder }}
        </option>
        <option
          v-for="option in options"
          :key="String(option.value)"
          :value="String(option.value)"
          :disabled="option.disabled"
        >
          {{ option.label }}
        </option>
      </select>

      <span class="wm-select__indicators" aria-hidden="true">
        <span
          v-if="resolvedStatus === 'error'"
          class="wm-field__status-icon wm-field__status-icon--error"
        >
          !
        </span>
        <span
          v-else-if="resolvedStatus === 'success'"
          class="wm-field__status-icon wm-field__status-icon--success"
        >
          ✓
        </span>
        <svg class="wm-select__chevron" viewBox="0 0 24 24" width="20" height="20" fill="none">
          <path
            d="M6 9L12 15L18 9"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            stroke-linejoin="round"
          />
        </svg>
      </span>
    </div>

    <p
      v-if="activeMessage"
      :id="messageId"
      class="wm-field__message"
      :class="{
        'wm-field__message--error': resolvedStatus === 'error',
        'wm-field__message--success': resolvedStatus === 'success' && !error,
      }"
      :role="resolvedStatus === 'error' ? 'alert' : undefined"
    >
      {{ activeMessage }}
    </p>
  </div>
</template>

<style scoped>
.wm-field {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  width: 100%;
}

.wm-field__label {
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-1);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-field__required {
  color: var(--wm-color-error);
}

.wm-select__control {
  position: relative;
  display: flex;
  align-items: center;
  box-sizing: border-box;
  width: 100%;
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-white);
  transition:
    border-color var(--wm-transition-fast),
    background-color var(--wm-transition-fast);
}

.wm-select__control:hover:not(.wm-select__control--disabled):not(.wm-select__control--error):not(
    .wm-select__control--success
  ) {
  border-color: var(--wm-color-muted);
}

.wm-select__control:focus-within {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-select__control--small {
  min-height: var(--wm-control-height-sm);
}

.wm-select__control--medium {
  min-height: var(--wm-control-height);
}

.wm-select__control--large {
  min-height: var(--wm-control-height-lg);
}

.wm-select__control--error {
  border-color: var(--wm-color-error);
}

.wm-select__control--success {
  border-color: var(--wm-color-positive);
}

.wm-select__control--readonly {
  background-color: var(--wm-color-soft);
}

.wm-select__control--disabled {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  cursor: not-allowed;
}

.wm-select__input {
  appearance: none;
  box-sizing: border-box;
  width: 100%;
  min-height: var(--wm-touch-min);
  padding: 0 56px 0 var(--wm-space-3);
  border: 0;
  border-radius: var(--wm-radius-md);
  background: transparent;
  font-family: var(--wm-font-sans);
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-ink);
  cursor: pointer;
}

.wm-select__input:focus {
  outline: none;
}

.wm-select__input--placeholder {
  color: var(--wm-color-muted);
}

.wm-select__input:disabled {
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-select__control--readonly .wm-select__input {
  cursor: default;
}

.wm-select__indicators {
  position: absolute;
  right: var(--wm-space-3);
  display: inline-flex;
  align-items: center;
  gap: var(--wm-space-2);
  color: var(--wm-color-sub);
  pointer-events: none;
}

.wm-select__control--disabled .wm-select__indicators {
  color: var(--wm-color-muted);
}

.wm-select__chevron {
  display: block;
}

.wm-field__status-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: var(--wm-radius-full);
  font-size: var(--wm-text-caption-size);
  font-weight: 700;
  line-height: 1;
}

.wm-field__status-icon--error {
  background-color: var(--wm-color-error);
  color: var(--wm-color-white);
}

.wm-field__status-icon--success {
  background-color: var(--wm-color-positive);
  color: var(--wm-color-white);
}

.wm-field__message {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-field__message--error {
  color: var(--wm-color-error);
}

.wm-field__message--success {
  color: var(--wm-color-positive);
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
