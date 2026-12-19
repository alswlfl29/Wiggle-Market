<script setup lang="ts">
import { computed, useId } from 'vue';

export type UiTextAreaStatus = 'default' | 'error' | 'success';
export type UiTextAreaResize = 'none' | 'vertical' | 'both';

export interface UiTextAreaProps {
  modelValue?: string;
  id?: string;
  name?: string;
  label?: string;
  placeholder?: string;
  hint?: string;
  error?: string;
  successMessage?: string;
  status?: UiTextAreaStatus;
  rows?: number;
  maxlength?: number;
  showCount?: boolean;
  resize?: UiTextAreaResize;
  required?: boolean;
  disabled?: boolean;
  readonly?: boolean;
  ariaLabel?: string;
  ariaDescribedby?: string;
}

const props = withDefaults(defineProps<UiTextAreaProps>(), {
  modelValue: '',
  id: undefined,
  name: undefined,
  label: undefined,
  placeholder: undefined,
  hint: undefined,
  error: undefined,
  successMessage: undefined,
  status: 'default',
  rows: 4,
  maxlength: undefined,
  showCount: false,
  resize: 'vertical',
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
const textareaId = computed(() => props.id ?? `wm-textarea-${generatedId}`);
const messageId = computed(() => `${textareaId.value}-message`);

const resolvedStatus = computed<UiTextAreaStatus>(() => {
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

const currentLength = computed(() => props.modelValue.length);

function handleInput(event: Event) {
  if (props.disabled || props.readonly) {
    return;
  }
  const target = event.target as HTMLTextAreaElement;
  emit('update:modelValue', target.value);
}

function handleChange(event: Event) {
  if (props.disabled || props.readonly) {
    return;
  }
  const target = event.target as HTMLTextAreaElement;
  emit('change', target.value);
}
</script>

<template>
  <div class="wm-field" :data-state="dataState">
    <label v-if="label" :for="textareaId" class="wm-field__label">
      <span>{{ label }}</span>
      <span v-if="required" class="wm-field__required" aria-hidden="true">*</span>
      <span v-if="required" class="wm-sr-only">(필수)</span>
    </label>

    <div
      class="wm-textarea__control"
      :class="{
        'wm-textarea__control--error': resolvedStatus === 'error',
        'wm-textarea__control--success': resolvedStatus === 'success',
        'wm-textarea__control--disabled': disabled,
        'wm-textarea__control--readonly': readonly && !disabled,
      }"
    >
      <textarea
        :id="textareaId"
        :name="name"
        :value="modelValue"
        :rows="rows"
        :placeholder="placeholder"
        :maxlength="maxlength"
        :required="required"
        :disabled="disabled"
        :readonly="readonly"
        :aria-label="ariaLabel"
        :aria-invalid="resolvedStatus === 'error' ? 'true' : undefined"
        :aria-required="required ? 'true' : undefined"
        :aria-readonly="readonly ? 'true' : undefined"
        :aria-describedby="describedBy"
        :data-state="dataState"
        class="wm-textarea__input"
        :style="{ resize }"
        @input="handleInput"
        @change="handleChange"
        @focus="emit('focus', $event)"
        @blur="emit('blur', $event)"
      />

      <span
        v-if="resolvedStatus === 'error'"
        class="wm-field__status-icon wm-field__status-icon--error wm-textarea__status-icon"
        aria-hidden="true"
      >
        !
      </span>
      <span
        v-else-if="resolvedStatus === 'success'"
        class="wm-field__status-icon wm-field__status-icon--success wm-textarea__status-icon"
        aria-hidden="true"
      >
        ✓
      </span>
    </div>

    <div v-if="activeMessage || showCount" class="wm-textarea__footer">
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
      <span v-if="showCount" class="wm-textarea__count">
        {{ maxlength !== undefined ? `${currentLength}/${maxlength}` : currentLength }}
      </span>
    </div>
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

.wm-textarea__control {
  position: relative;
  display: flex;
  box-sizing: border-box;
  width: 100%;
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-white);
  transition:
    border-color var(--wm-transition-fast),
    background-color var(--wm-transition-fast);
}

.wm-textarea__control:hover:not(.wm-textarea__control--disabled):not(
    .wm-textarea__control--error
  ):not(.wm-textarea__control--success) {
  border-color: var(--wm-color-muted);
}

.wm-textarea__control:focus-within {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-textarea__control--error {
  border-color: var(--wm-color-error);
}

.wm-textarea__control--success {
  border-color: var(--wm-color-positive);
}

.wm-textarea__control--readonly {
  background-color: var(--wm-color-soft);
}

.wm-textarea__control--disabled {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  cursor: not-allowed;
}

.wm-textarea__input {
  box-sizing: border-box;
  width: 100%;
  min-height: calc(var(--wm-touch-min) * 2);
  padding: var(--wm-space-3) var(--wm-space-8) var(--wm-space-3) var(--wm-space-3);
  border: 0;
  border-radius: var(--wm-radius-md);
  background: transparent;
  font-family: var(--wm-font-sans);
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-ink);
}

.wm-textarea__input:focus {
  outline: none;
}

.wm-textarea__input::placeholder {
  color: var(--wm-color-muted);
}

.wm-textarea__input:disabled {
  color: var(--wm-color-muted);
  cursor: not-allowed;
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

.wm-textarea__status-icon {
  position: absolute;
  top: var(--wm-space-3);
  right: var(--wm-space-3);
  pointer-events: none;
}

.wm-field__status-icon--error {
  background-color: var(--wm-color-error);
  color: var(--wm-color-white);
}

.wm-field__status-icon--success {
  background-color: var(--wm-color-positive);
  color: var(--wm-color-white);
}

.wm-textarea__footer {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--wm-space-2);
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

.wm-textarea__count {
  margin-left: auto;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  white-space: nowrap;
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
