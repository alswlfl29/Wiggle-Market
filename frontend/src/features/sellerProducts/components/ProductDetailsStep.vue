<script setup lang="ts">
import { UiStateView } from '../../../components/ui';
import type { FieldDefinition, FieldErrorsMap, RegistrationPolicy } from '../types';
import DynamicPolicyField from './DynamicPolicyField.vue';

export interface ProductDetailsStepProps {
  policy: RegistrationPolicy | null;
  errors: FieldErrorsMap;
  getFieldValue: (field: FieldDefinition) => string;
}

defineProps<ProductDetailsStepProps>();

const emit = defineEmits<{
  updateField: [field: FieldDefinition, value: string];
  goToCategory: [];
}>();
</script>

<template>
  <section class="wm-details-step" aria-label="상품 주요정보 입력">
    <UiStateView
      v-if="!policy || !policy.policy_ready || policy.product_fields.length === 0"
      state="error"
      title="품목 주요정보 정책을 확인할 수 없어요"
      description="1단계에서 등록 가능한 품목을 먼저 선택해 주세요."
      action-label="카테고리 선택으로 이동"
      @action="emit('goToCategory')"
    />

    <template v-else>
      <div class="wm-details-step__intro">
        <h2 class="wm-details-step__title">{{ policy.category.name }} 주요정보</h2>
        <p class="wm-details-step__desc">
          선택한 품목 기준에 따라 필수 항목과 제조일자 입력 단위가 자동으로 구성돼요.
        </p>
      </div>

      <div class="wm-details-step__fields">
        <DynamicPolicyField
          v-for="field in policy.product_fields"
          :key="field.field_key"
          section="product"
          :field="field"
          :model-value="getFieldValue(field)"
          :error="errors[field.field_key]"
          @update:model-value="emit('updateField', field, $event)"
        />
      </div>
    </template>
  </section>
</template>

<style scoped>
.wm-details-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-details-step__intro {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-details-step__title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-details-step__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-details-step__fields {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}
</style>
