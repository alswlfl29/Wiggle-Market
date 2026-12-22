<script setup lang="ts">
import { computed } from 'vue';
import { UiTextField } from '../../../components/ui';
import type { BasicSaleDraft, FieldErrorsMap } from '../types';
import { PRODUCT_NAME_MAX_LENGTH } from '../utils/fieldValidation';

export interface BasicSaleStepProps {
  basic: BasicSaleDraft;
  errors: FieldErrorsMap;
  selectedCategoryLabel?: string | null;
}

const props = withDefaults(defineProps<BasicSaleStepProps>(), {
  selectedCategoryLabel: null,
});

const emit = defineEmits<{
  updateField: [key: keyof BasicSaleDraft, value: string];
}>();

const nameLength = computed(() => [...props.basic.name.trim()].length);

function handleDateTimeInput(key: 'startsAt' | 'endsAt', event: Event) {
  const target = event.target as HTMLInputElement;
  emit('updateField', key, target.value);
}
</script>

<template>
  <section class="wm-basic-step" aria-label="기본 판매정보 입력">
    <p v-if="selectedCategoryLabel" class="wm-basic-step__category">
      선택 품목 · <strong>{{ selectedCategoryLabel }}</strong>
    </p>

    <UiTextField
      id="wm-sale-name"
      :model-value="basic.name"
      :label="`상품명 · 최대 ${PRODUCT_NAME_MAX_LENGTH}자`"
      placeholder="예: 아기 블록 기본 세트"
      :hint="`${nameLength} / ${PRODUCT_NAME_MAX_LENGTH}자`"
      :error="errors.name"
      :maxlength="PRODUCT_NAME_MAX_LENGTH"
      required
      clearable
      @update:model-value="emit('updateField', 'name', $event)"
    />

    <UiTextField
      id="wm-sale-unit-price"
      :model-value="basic.unitPrice"
      type="number"
      inputmode="numeric"
      label="판매가 (원)"
      placeholder="0원 이상 정수로 입력 (예: 24000)"
      hint="0원 입력 시 무료 티켓팅으로 등록할 수 있어요. (최대 10,000,000원)"
      :error="errors.unitPrice"
      required
      clearable
      @update:model-value="emit('updateField', 'unitPrice', $event)"
    />

    <div class="wm-datetime-field">
      <label class="wm-datetime-field__label" for="wm-sale-starts-at">
        <span>판매 시작일시</span>
        <span class="wm-datetime-field__required" aria-hidden="true">*</span>
      </label>
      <input
        id="wm-sale-starts-at"
        class="wm-datetime-field__input"
        :class="{ 'wm-datetime-field__input--error': Boolean(errors.startsAt) }"
        type="datetime-local"
        :value="basic.startsAt"
        required
        :aria-invalid="errors.startsAt ? 'true' : undefined"
        :aria-describedby="errors.startsAt ? 'wm-sale-starts-at-error' : 'wm-sale-starts-at-hint'"
        @input="handleDateTimeInput('startsAt', $event)"
      />
      <p
        v-if="errors.startsAt"
        id="wm-sale-starts-at-error"
        class="wm-datetime-field__message wm-datetime-field__message--error"
        role="alert"
      >
        {{ errors.startsAt }}
      </p>
      <p v-else id="wm-sale-starts-at-hint" class="wm-datetime-field__message">
        현재 시각 이후의 판매 시작일시를 선택해 주세요.
      </p>
    </div>

    <div class="wm-datetime-field">
      <label class="wm-datetime-field__label" for="wm-sale-ends-at">
        <span>판매 종료일시</span>
        <span class="wm-datetime-field__required" aria-hidden="true">*</span>
      </label>
      <input
        id="wm-sale-ends-at"
        class="wm-datetime-field__input"
        :class="{ 'wm-datetime-field__input--error': Boolean(errors.endsAt) }"
        type="datetime-local"
        :value="basic.endsAt"
        required
        :aria-invalid="errors.endsAt ? 'true' : undefined"
        :aria-describedby="errors.endsAt ? 'wm-sale-ends-at-error' : 'wm-sale-ends-at-hint'"
        @input="handleDateTimeInput('endsAt', $event)"
      />
      <p
        v-if="errors.endsAt"
        id="wm-sale-ends-at-error"
        class="wm-datetime-field__message wm-datetime-field__message--error"
        role="alert"
      >
        {{ errors.endsAt }}
      </p>
      <p v-else id="wm-sale-ends-at-hint" class="wm-datetime-field__message">
        판매 시작일시보다 이후로 설정해 주세요.
      </p>
    </div>

    <UiTextField
      id="wm-sale-supply-quantity"
      :model-value="basic.supplyQuantity"
      type="number"
      inputmode="numeric"
      label="재고수량 (개)"
      placeholder="1 ~ 10,000개"
      hint="1개 이상 10,000개 이하로 입력해 주세요."
      :error="errors.supplyQuantity"
      required
      clearable
      @update:model-value="emit('updateField', 'supplyQuantity', $event)"
    />

    <UiTextField
      id="wm-sale-per-member-limit"
      :model-value="basic.perMemberLimit"
      type="number"
      inputmode="numeric"
      label="회원별 누적 구매 한도 (개)"
      placeholder="1 ~ 100개 (재고수량 이하)"
      hint="1개 이상 100개 이하이며 재고수량을 초과할 수 없어요."
      :error="errors.perMemberLimit"
      required
      clearable
      @update:model-value="emit('updateField', 'perMemberLimit', $event)"
    />
  </section>
</template>

<style scoped>
.wm-basic-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-basic-step__category {
  margin: 0;
  padding: var(--wm-space-2) var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-soft);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-basic-step__category strong {
  color: var(--wm-color-ink);
}

.wm-datetime-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.wm-datetime-field__label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-datetime-field__required {
  color: var(--wm-color-error);
}

.wm-datetime-field__input {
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

.wm-datetime-field__input:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-datetime-field__input--error {
  border-color: var(--wm-color-error);
}

.wm-datetime-field__message {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-datetime-field__message--error {
  color: var(--wm-color-error);
  font-weight: 500;
}
</style>
