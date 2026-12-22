<script setup lang="ts">
import { computed } from 'vue';
import { UiSelect, UiTextArea, UiTextField, type UiSelectOption } from '../../../components/ui';
import type { FieldDefinition } from '../types';
import { getSourceFieldReuseHint, resolveFieldDatePrecision } from '../utils/fieldValidation';

export interface DynamicPolicyFieldProps {
  field: FieldDefinition;
  modelValue: string;
  error?: string;
  section: 'product' | 'notice';
}

const props = withDefaults(defineProps<DynamicPolicyFieldProps>(), {
  error: undefined,
});

const emit = defineEmits<{
  'update:modelValue': [value: string];
}>();

const fieldId = computed(() => `wm-policy-${props.section}-${props.field.field_key}`);

const datePrecision = computed(() => resolveFieldDatePrecision(props.field));

const selectOptions = computed<UiSelectOption[]>(() => {
  const options = Array.isArray(props.field.validation.options)
    ? props.field.validation.options
    : [];
  return options.map((option) => ({ label: option, value: option }));
});

const isLongText = computed(
  () =>
    props.field.value_type === 'TEXT' &&
    typeof props.field.validation.max_length === 'number' &&
    props.field.validation.max_length >= 500,
);

const reuseHint = computed(() => {
  if (props.section !== 'notice') {
    return null;
  }
  return getSourceFieldReuseHint(props.field.source_field);
});

const fieldHint = computed(() => {
  const hints: string[] = [];
  if (reuseHint.value) {
    hints.push(reuseHint.value);
  }
  if (props.field.value_type === 'TEXT' && typeof props.field.validation.max_length === 'number') {
    hints.push(`최대 ${props.field.validation.max_length.toLocaleString('ko-KR')}자`);
  }
  if (props.field.value_type === 'NUMBER') {
    const { min, max } = props.field.validation;
    if (typeof min === 'number' && typeof max === 'number') {
      hints.push(`${min} ~ ${max} 범위로 입력해 주세요.`);
    } else if (typeof min === 'number') {
      hints.push(`${min} 이상으로 입력해 주세요.`);
    } else if (typeof max === 'number') {
      hints.push(`${max} 이하로 입력해 주세요.`);
    }
  }
  if (props.field.value_type === 'DATE') {
    hints.push('연-월-일(YYYY-MM-DD) 단위 입력');
  }
  if (props.field.value_type === 'MONTH') {
    hints.push('연-월(YYYY-MM) 단위 입력');
  }
  return hints.length > 0 ? hints.join(' · ') : undefined;
});

const placeholderText = computed(() => {
  switch (props.field.value_type) {
    case 'DATE':
      return 'YYYY-MM-DD (예: 2026-10-01)';
    case 'MONTH':
      return 'YYYY-MM (예: 2026-10)';
    case 'NUMBER':
      return `${props.field.label} 입력`;
    case 'SELECT':
      return `${props.field.label} 선택`;
    default:
      return `${props.field.label}을(를) 입력해 주세요`;
  }
});

function handleNativeDateInput(event: Event) {
  const target = event.target as HTMLInputElement;
  emit('update:modelValue', target.value);
}
</script>

<template>
  <div
    class="wm-dynamic-field"
    :data-field-key="field.field_key"
    :data-source-field="field.source_field ?? ''"
    :data-value-type="field.value_type"
  >
    <UiSelect
      v-if="field.value_type === 'SELECT'"
      :id="fieldId"
      :model-value="modelValue"
      :label="field.label"
      :placeholder="placeholderText"
      :options="selectOptions"
      :required="field.required"
      :hint="fieldHint"
      :error="error"
      @update:model-value="emit('update:modelValue', $event)"
    />

    <div
      v-else-if="field.value_type === 'DATE' || field.value_type === 'MONTH'"
      class="wm-date-field"
    >
      <label class="wm-date-field__label" :for="fieldId">
        <span>{{ field.label }}</span>
        <span v-if="field.required" class="wm-date-field__required" aria-hidden="true">*</span>
        <span v-if="datePrecision" class="wm-date-field__precision">
          {{ datePrecision === 'DAY' ? '일(DAY) 단위' : '월(MONTH) 단위' }}
        </span>
      </label>
      <input
        :id="fieldId"
        class="wm-date-field__input"
        :class="{ 'wm-date-field__input--error': Boolean(error) }"
        :type="field.value_type === 'DATE' ? 'date' : 'month'"
        :value="modelValue"
        :placeholder="placeholderText"
        :required="field.required"
        :aria-invalid="error ? 'true' : undefined"
        :aria-describedby="error || fieldHint ? `${fieldId}-message` : undefined"
        @input="handleNativeDateInput"
      />
      <p
        v-if="error"
        :id="`${fieldId}-message`"
        class="wm-date-field__message wm-date-field__message--error"
        role="alert"
      >
        {{ error }}
      </p>
      <p v-else-if="fieldHint" :id="`${fieldId}-message`" class="wm-date-field__message">
        {{ fieldHint }}
      </p>
    </div>

    <UiTextArea
      v-else-if="isLongText"
      :id="fieldId"
      :model-value="modelValue"
      :label="field.label"
      :placeholder="placeholderText"
      :required="field.required"
      :maxlength="field.validation.max_length"
      :show-count="typeof field.validation.max_length === 'number'"
      :rows="4"
      :hint="fieldHint"
      :error="error"
      @update:model-value="emit('update:modelValue', $event)"
    />

    <UiTextField
      v-else
      :id="fieldId"
      :model-value="modelValue"
      :type="field.value_type === 'NUMBER' ? 'number' : 'text'"
      :inputmode="field.value_type === 'NUMBER' ? 'decimal' : 'text'"
      :label="field.label"
      :placeholder="placeholderText"
      :required="field.required"
      :maxlength="field.validation.max_length"
      :hint="fieldHint"
      :error="error"
      clearable
      @update:model-value="emit('update:modelValue', $event)"
    />
  </div>
</template>

<style scoped>
.wm-dynamic-field {
  width: 100%;
}

.wm-date-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.wm-date-field__label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-date-field__required {
  color: var(--wm-color-error);
}

.wm-date-field__precision {
  margin-left: auto;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 500;
  color: var(--wm-color-sub);
  background-color: var(--wm-color-gray);
  padding: 2px 8px;
  border-radius: var(--wm-radius-full);
}

.wm-date-field__input {
  width: 100%;
  min-height: var(--wm-control-height);
  padding: 0 14px;
  border: 1px solid var(--wm-color-ink);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  color: var(--wm-color-ink);
  font-family: inherit;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  box-sizing: border-box;
}

.wm-date-field__input:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-date-field__input--error {
  border-color: var(--wm-color-error);
}

.wm-date-field__message {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-date-field__message--error {
  color: var(--wm-color-error);
  font-weight: 500;
}
</style>
