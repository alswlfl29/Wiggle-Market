<script setup lang="ts">
import { computed, ref, useId } from 'vue';

export type UiTextFieldType = 'text' | 'email' | 'password' | 'tel' | 'number' | 'search' | 'url';
export type UiTextFieldSize = 'small' | 'medium' | 'large';
export type UiTextFieldStatus = 'default' | 'error' | 'success';

export interface UiTextFieldProps {
  modelValue?: string | number;
  id?: string;
  name?: string;
  type?: UiTextFieldType;
  size?: UiTextFieldSize;
  label?: string;
  placeholder?: string;
  hint?: string;
  error?: string;
  successMessage?: string;
  status?: UiTextFieldStatus;
  required?: boolean;
  disabled?: boolean;
  readonly?: boolean;
  clearable?: boolean;
  maxlength?: number;
  autocomplete?: string;
  inputmode?: 'none' | 'text' | 'decimal' | 'numeric' | 'tel' | 'search' | 'email' | 'url';
  ariaLabel?: string;
  ariaDescribedby?: string;
}

const props = withDefaults(defineProps<UiTextFieldProps>(), {
  modelValue: '',
  id: undefined,
  name: undefined,
  type: 'text',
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
  clearable: false,
  maxlength: undefined,
  autocomplete: undefined,
  inputmode: undefined,
  ariaLabel: undefined,
  ariaDescribedby: undefined,
});

const emit = defineEmits<{
  'update:modelValue': [value: string];
  change: [value: string];
  focus: [event: FocusEvent];
  blur: [event: FocusEvent];
  clear: [];
}>();

const generatedId = useId();
const inputRef = ref<HTMLInputElement | null>(null);

const inputId = computed(() => props.id ?? `wm-textfield-${generatedId}`);
const messageId = computed(() => `${inputId.value}-message`);

const stringValue = computed(() =>
  props.modelValue === null || props.modelValue === undefined ? '' : String(props.modelValue),
);

const resolvedStatus = computed<UiTextFieldStatus>(() => {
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

const showClearButton = computed(
  () => props.clearable && !props.disabled && !props.readonly && stringValue.value.length > 0,
);

function handleInput(event: Event) {
  if (props.disabled || props.readonly) {
    return;
  }
  const target = event.target as HTMLInputElement;
  emit('update:modelValue', target.value);
}

function handleChange(event: Event) {
  if (props.disabled || props.readonly) {
    return;
  }
  const target = event.target as HTMLInputElement;
  emit('change', target.value);
}

function handleClear() {
  if (props.disabled || props.readonly) {
    return;
  }
  emit('update:modelValue', '');
  emit('change', '');
  emit('clear');
  inputRef.value?.focus();
}
</script>

<template>
  <div class="wm-field" :data-state="dataState">
    <label v-if="label" :for="inputId" class="wm-field__label">
      <span>{{ label }}</span>
      <span v-if="required" class="wm-field__required" aria-hidden="true">*</span>
      <span v-if="required" class="wm-sr-only">(필수)</span>
    </label>

    <div
      class="wm-textfield__control"
      :class="[
        `wm-textfield__control--${size}`,
        {
          'wm-textfield__control--error': resolvedStatus === 'error',
          'wm-textfield__control--success': resolvedStatus === 'success',
          'wm-textfield__control--disabled': disabled,
          'wm-textfield__control--readonly': readonly && !disabled,
        },
      ]"
    >
      <span v-if="$slots.prefix" class="wm-textfield__affix">
        <slot name="prefix" />
      </span>

      <input
        :id="inputId"
        ref="inputRef"
        :name="name"
        :type="type"
        :value="stringValue"
        :placeholder="placeholder"
        :required="required"
        :disabled="disabled"
        :readonly="readonly"
        :maxlength="maxlength"
        :autocomplete="autocomplete"
        :inputmode="inputmode"
        :aria-label="ariaLabel"
        :aria-invalid="resolvedStatus === 'error' ? 'true' : undefined"
        :aria-required="required ? 'true' : undefined"
        :aria-readonly="readonly ? 'true' : undefined"
        :aria-describedby="describedBy"
        :data-state="dataState"
        class="wm-textfield__input"
        @input="handleInput"
        @change="handleChange"
        @focus="emit('focus', $event)"
        @blur="emit('blur', $event)"
      />

      <button
        v-if="showClearButton"
        type="button"
        class="wm-textfield__clear"
        aria-label="입력 내용 지우기"
        @click="handleClear"
      >
        <span aria-hidden="true">×</span>
      </button>

      <span
        v-if="resolvedStatus === 'error'"
        class="wm-field__status-icon wm-field__status-icon--error"
        aria-hidden="true"
      >
        !
      </span>
      <span
        v-else-if="resolvedStatus === 'success'"
        class="wm-field__status-icon wm-field__status-icon--success"
        aria-hidden="true"
      >
        ✓
      </span>

      <span v-if="$slots.suffix" class="wm-textfield__affix">
        <slot name="suffix" />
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

.wm-textfield__control {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  box-sizing: border-box;
  width: 100%;
  padding: 0 var(--wm-space-3);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-white);
  transition:
    border-color var(--wm-transition-fast),
    background-color var(--wm-transition-fast);
}

.wm-textfield__control:hover:not(.wm-textfield__control--disabled):not(
    .wm-textfield__control--error
  ):not(.wm-textfield__control--success) {
  border-color: var(--wm-color-muted);
}

.wm-textfield__control:focus-within {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-textfield__control--small {
  min-height: var(--wm-control-height-sm);
}

.wm-textfield__control--medium {
  min-height: var(--wm-control-height);
}

.wm-textfield__control--large {
  min-height: var(--wm-control-height-lg);
}

.wm-textfield__control--error {
  border-color: var(--wm-color-error);
}

.wm-textfield__control--success {
  border-color: var(--wm-color-positive);
}

.wm-textfield__control--readonly {
  background-color: var(--wm-color-soft);
}

.wm-textfield__control--disabled {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  cursor: not-allowed;
}

.wm-textfield__input {
  flex: 1;
  min-width: 0;
  width: 100%;
  min-height: var(--wm-touch-min);
  padding: 0;
  border: 0;
  background: transparent;
  font-family: var(--wm-font-sans);
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-ink);
}

.wm-textfield__input:focus {
  outline: none;
}

.wm-textfield__input::placeholder {
  color: var(--wm-color-muted);
}

.wm-textfield__input:disabled {
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-textfield__affix {
  display: inline-flex;
  align-items: center;
  color: var(--wm-color-sub);
  flex-shrink: 0;
}

.wm-textfield__clear {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: var(--wm-touch-min);
  min-height: var(--wm-touch-min);
  margin-right: calc(var(--wm-space-2) * -1);
  border: 0;
  border-radius: var(--wm-radius-full);
  background: transparent;
  color: var(--wm-color-sub);
  font-size: 1.125rem;
  line-height: 1;
  cursor: pointer;
  flex-shrink: 0;
}

.wm-textfield__clear:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: -2px;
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
  flex-shrink: 0;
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
