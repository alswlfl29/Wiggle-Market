<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue';

export type UiSearchFieldSize = 'small' | 'medium' | 'large';
export type UiSearchFieldVariant = 'filled' | 'outlined';

export interface UiSearchFieldProps {
  modelValue?: string;
  id?: string;
  name?: string;
  label?: string;
  placeholder?: string;
  size?: UiSearchFieldSize;
  variant?: UiSearchFieldVariant;
  hint?: string;
  error?: string;
  disabled?: boolean;
  loading?: boolean;
  clearable?: boolean;
  trim?: boolean;
  allowEmptySubmit?: boolean;
  preventDuplicateSubmit?: boolean;
  maxlength?: number;
  searchButtonLabel?: string;
  clearButtonLabel?: string;
  ariaLabel?: string;
  ariaDescribedby?: string;
}

const props = withDefaults(defineProps<UiSearchFieldProps>(), {
  modelValue: '',
  id: undefined,
  name: undefined,
  label: undefined,
  placeholder: '검색어를 입력하세요',
  size: 'medium',
  variant: 'filled',
  hint: undefined,
  error: undefined,
  disabled: false,
  loading: false,
  clearable: true,
  trim: true,
  allowEmptySubmit: false,
  preventDuplicateSubmit: true,
  maxlength: undefined,
  searchButtonLabel: '검색',
  clearButtonLabel: '검색어 지우기',
  ariaLabel: undefined,
  ariaDescribedby: undefined,
});

const emit = defineEmits<{
  'update:modelValue': [value: string];
  search: [value: string];
  clear: [];
  focus: [event: FocusEvent];
  blur: [event: FocusEvent];
}>();

const generatedId = useId();
const inputRef = ref<HTMLInputElement | null>(null);
const lastSubmittedQuery = ref<string | null>(null);

const inputId = computed(() => props.id ?? `wm-searchfield-${generatedId}`);
const messageId = computed(() => `${inputId.value}-message`);

const stringValue = computed(() => props.modelValue ?? '');
const normalizedValue = computed(() => (props.trim ? stringValue.value.trim() : stringValue.value));

const isBlocked = computed(() => props.disabled || props.loading);

const dataState = computed(() => {
  if (props.loading) {
    return 'loading';
  }
  if (props.disabled) {
    return 'disabled';
  }
  if (props.error) {
    return 'error';
  }
  return 'default';
});

const activeMessage = computed(() => props.error ?? props.hint);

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

const resolvedInputAriaLabel = computed(() => {
  if (props.ariaLabel) {
    return props.ariaLabel;
  }
  return props.label ? undefined : '검색';
});

const showClearButton = computed(
  () => props.clearable && !isBlocked.value && stringValue.value.length > 0,
);

const isDuplicateSubmit = computed(
  () =>
    props.preventDuplicateSubmit &&
    lastSubmittedQuery.value !== null &&
    normalizedValue.value === lastSubmittedQuery.value,
);

watch(stringValue, (nextValue) => {
  if (nextValue.length === 0) {
    lastSubmittedQuery.value = null;
  }
});

function handleInput(event: Event) {
  if (isBlocked.value) {
    return;
  }
  const target = event.target as HTMLInputElement;
  emit('update:modelValue', target.value);
}

function handleSubmit() {
  if (isBlocked.value) {
    return;
  }
  const query = normalizedValue.value;
  if (!props.allowEmptySubmit && query.length === 0) {
    return;
  }
  if (isDuplicateSubmit.value) {
    return;
  }
  lastSubmittedQuery.value = query;
  emit('search', query);
}

function handleClear() {
  if (isBlocked.value) {
    return;
  }
  lastSubmittedQuery.value = null;
  emit('update:modelValue', '');
  emit('clear');
  inputRef.value?.focus();
}

function handleKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter') {
    event.preventDefault();
    handleSubmit();
    return;
  }
  if (event.key === 'Escape' && showClearButton.value) {
    event.preventDefault();
    handleClear();
  }
}

function focus() {
  inputRef.value?.focus();
}

function resetLastSubmitted() {
  lastSubmittedQuery.value = null;
}

defineExpose({
  focus,
  resetLastSubmitted,
});
</script>

<template>
  <div class="wm-searchfield" :data-state="dataState">
    <label v-if="label" :for="inputId" class="wm-searchfield__label">
      {{ label }}
    </label>

    <div
      role="search"
      class="wm-searchfield__control"
      :class="[
        `wm-searchfield__control--${size}`,
        `wm-searchfield__control--${variant}`,
        {
          'wm-searchfield__control--error': Boolean(error) && !disabled && !loading,
          'wm-searchfield__control--disabled': disabled && !loading,
          'wm-searchfield__control--loading': loading,
        },
      ]"
      :aria-busy="loading ? 'true' : undefined"
    >
      <button
        type="button"
        class="wm-searchfield__action wm-searchfield__submit"
        :disabled="isBlocked"
        :aria-label="searchButtonLabel"
        :aria-busy="loading ? 'true' : undefined"
        @click="handleSubmit"
      >
        <span v-if="loading" class="wm-searchfield__spinner" aria-hidden="true" />
        <svg v-else class="wm-searchfield__icon" viewBox="0 0 24 24" fill="none" aria-hidden="true">
          <circle cx="11" cy="11" r="6.5" stroke="currentColor" stroke-width="2" />
          <path d="M16 16L20 20" stroke="currentColor" stroke-width="2" stroke-linecap="round" />
        </svg>
      </button>

      <input
        :id="inputId"
        ref="inputRef"
        type="search"
        inputmode="search"
        enterkeyhint="search"
        :name="name"
        :value="stringValue"
        :placeholder="placeholder"
        :disabled="disabled"
        :readonly="loading"
        :maxlength="maxlength"
        :aria-label="resolvedInputAriaLabel"
        :aria-invalid="error ? 'true' : undefined"
        :aria-busy="loading ? 'true' : undefined"
        :aria-describedby="describedBy"
        :data-state="dataState"
        class="wm-searchfield__input"
        @input="handleInput"
        @keydown="handleKeydown"
        @focus="emit('focus', $event)"
        @blur="emit('blur', $event)"
      />

      <button
        v-if="showClearButton"
        type="button"
        class="wm-searchfield__action wm-searchfield__clear"
        :aria-label="clearButtonLabel"
        @click="handleClear"
      >
        <span class="wm-searchfield__clear-badge" aria-hidden="true">×</span>
      </button>
    </div>

    <p
      v-if="activeMessage"
      :id="messageId"
      class="wm-searchfield__message"
      :class="{ 'wm-searchfield__message--error': Boolean(error) }"
      :role="error ? 'alert' : undefined"
    >
      {{ activeMessage }}
    </p>
  </div>
</template>

<style scoped>
.wm-searchfield {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  width: 100%;
}

.wm-searchfield__label {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-searchfield__control {
  display: flex;
  align-items: center;
  gap: var(--wm-space-1);
  box-sizing: border-box;
  width: 100%;
  padding: 0 var(--wm-space-1);
  border: 1px solid transparent;
  border-radius: var(--wm-radius-card);
  transition:
    border-color var(--wm-transition-fast),
    background-color var(--wm-transition-fast);
}

.wm-searchfield__control--filled {
  background-color: var(--wm-color-gray);
  border-color: transparent;
}

.wm-searchfield__control--outlined {
  background-color: var(--wm-color-white);
  border-color: var(--wm-color-line);
}

.wm-searchfield__control--small {
  min-height: var(--wm-control-height-sm);
}

.wm-searchfield__control--medium {
  min-height: var(--wm-control-height);
}

.wm-searchfield__control--large {
  min-height: var(--wm-control-height-lg);
}

.wm-searchfield__control:hover:not(.wm-searchfield__control--disabled):not(
    .wm-searchfield__control--loading
  ):not(.wm-searchfield__control--error) {
  border-color: var(--wm-color-muted);
}

.wm-searchfield__control:focus-within {
  background-color: var(--wm-color-white);
  border-color: var(--wm-color-brand-secondary);
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-searchfield__control--error {
  border-color: var(--wm-color-error);
}

.wm-searchfield__control--disabled {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  cursor: not-allowed;
}

.wm-searchfield__control--loading {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  cursor: progress;
}

.wm-searchfield__input {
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

.wm-searchfield__input:focus {
  outline: none;
}

.wm-searchfield__input::placeholder {
  color: var(--wm-color-muted);
}

.wm-searchfield__input:disabled {
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-searchfield__input::-webkit-search-cancel-button,
.wm-searchfield__input::-webkit-search-decoration {
  -webkit-appearance: none;
  appearance: none;
}

.wm-searchfield__action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: var(--wm-touch-min);
  min-height: var(--wm-touch-min);
  padding: 0;
  border: 0;
  border-radius: var(--wm-radius-full);
  background: transparent;
  color: var(--wm-color-sub);
  cursor: pointer;
  flex-shrink: 0;
  transition:
    background-color var(--wm-transition-fast),
    color var(--wm-transition-fast);
}

.wm-searchfield__action:hover:not(:disabled) {
  background-color: var(--wm-color-line);
  color: var(--wm-color-ink);
}

.wm-searchfield__action:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: -2px;
}

.wm-searchfield__action:disabled {
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-searchfield__clear {
  color: var(--wm-color-white);
}

.wm-searchfield__clear:hover:not(:disabled) {
  background-color: transparent;
}

.wm-searchfield__clear-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-muted);
  color: var(--wm-color-white);
  font-size: 0.875rem;
  font-weight: 700;
  line-height: 1;
  transition: background-color var(--wm-transition-fast);
}

.wm-searchfield__clear:hover:not(:disabled) .wm-searchfield__clear-badge {
  background-color: var(--wm-color-sub);
}

.wm-searchfield__submit {
  color: var(--wm-color-muted);
}

.wm-searchfield__control:focus-within .wm-searchfield__submit {
  color: var(--wm-color-sub);
}

.wm-searchfield__icon {
  width: 20px;
  height: 20px;
}

.wm-searchfield__spinner {
  width: 16px;
  height: 16px;
  border: 2px solid var(--wm-color-muted);
  border-top-color: var(--wm-color-sub);
  border-radius: var(--wm-radius-full);
  animation: wm-search-spin 0.8s linear infinite;
}

@keyframes wm-search-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (prefers-reduced-motion: reduce) {
  .wm-searchfield__spinner {
    animation: none;
  }
}

.wm-searchfield__message {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-searchfield__message--error {
  color: var(--wm-color-error);
}
</style>
