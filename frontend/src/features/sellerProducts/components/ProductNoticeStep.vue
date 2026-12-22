<script setup lang="ts">
import { UiBadge, UiStateView } from '../../../components/ui';
import type { FieldDefinition, FieldErrorsMap, RegistrationPolicy } from '../types';
import DynamicPolicyField from './DynamicPolicyField.vue';

export interface ProductNoticeStepProps {
  policy: RegistrationPolicy | null;
  errors: FieldErrorsMap;
  getFieldValue: (field: FieldDefinition) => string;
}

defineProps<ProductNoticeStepProps>();

const emit = defineEmits<{
  updateField: [field: FieldDefinition, value: string];
  goToCategory: [];
}>();
</script>

<template>
  <section class="wm-notice-step" aria-label="상품정보제공고시 입력">
    <UiStateView
      v-if="
        !policy ||
        !policy.policy_ready ||
        !policy.notice_group_code ||
        policy.notice_fields.length === 0
      "
      state="error"
      title="상품정보제공고시 정책을 확인할 수 없어요"
      description="1단계에서 등록 가능한 품목을 먼저 선택해 주세요."
      action-label="카테고리 선택으로 이동"
      @action="emit('goToCategory')"
    />

    <template v-else>
      <div class="wm-notice-step__intro">
        <div class="wm-notice-step__head">
          <h2 class="wm-notice-step__title">{{ policy.category.name }} 상품정보제공고시</h2>
          <UiBadge tone="neutral" size="small">{{ policy.notice_group_code }}</UiBadge>
        </div>
        <p class="wm-notice-step__desc">
          앞 단계의 주요정보를 불러왔어요.<br />
          상품에 맞는 필수 정보를 확인해 주세요.
        </p>
      </div>

      <div class="wm-notice-step__fields">
        <DynamicPolicyField
          v-for="field in policy.notice_fields"
          :key="field.field_key"
          section="notice"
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
.wm-notice-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-notice-step__intro {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-notice-step__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-notice-step__title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-notice-step__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-notice-step__fields {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}
</style>
