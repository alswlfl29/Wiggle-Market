<script setup lang="ts">
import { computed, ref } from 'vue';
import {
  UiBadge,
  UiBottomSheet,
  UiButton,
  UiSelect,
  UiStateView,
  UiTextField,
  type UiSelectOption,
} from '../../../components/ui';
import type {
  CertificationDraft,
  FieldErrorsMap,
  ProductCheckAssessment,
  ProductRegistrationDraft,
  RegistrationPolicy,
} from '../types';
import { findCertificationPolicy, formatCertificationTypeLabel } from '../utils/certificationCheck';

export interface CertificationInputStepProps {
  policy: RegistrationPolicy | null;
  draft: ProductRegistrationDraft;
  errors: FieldErrorsMap;
  selectedCategoryLabel: string | null;
  loading: boolean;
  invalidatedNotice: string | null;
  lastAssessment: ProductCheckAssessment | null;
  lastRequestError: string | null;
}

const props = defineProps<CertificationInputStepProps>();

const emit = defineEmits<{
  updateCertification: [key: keyof CertificationDraft, value: string];
  updateModelField: [key: 'model_name' | 'derivative_model', value: string];
  goToDetails: [];
  viewLastResult: [];
}>();

const showGuideSheet = ref(false);

const certificationOptions = computed<UiSelectOption[]>(() => {
  if (!props.policy) {
    return [];
  }
  return props.policy.certification_types.map((item) => ({
    label: formatCertificationTypeLabel(item.certification_type),
    value: item.certification_type,
  }));
});

const selectedPolicy = computed(() =>
  findCertificationPolicy(props.policy, props.draft.certification.certificationType),
);

const isModelRequired = computed(() => {
  if (selectedPolicy.value?.match_required) {
    return true;
  }
  return (
    props.policy?.product_fields.some(
      (field) => field.source_field === 'model_name' && field.required,
    ) ?? false
  );
});

const hasViewableResult = computed(
  () => !props.loading && (props.lastAssessment !== null || props.lastRequestError !== null),
);
</script>

<template>
  <section class="wm-cert-step" data-testid="certification-input-step">
    <div class="wm-cert-step__category">
      <p class="wm-cert-step__category-label">선택한 품목</p>
      <p class="wm-cert-step__category-value">
        {{ selectedCategoryLabel || policy?.category.name || '미선택' }}
      </p>
    </div>

    <div
      v-if="invalidatedNotice"
      class="wm-cert-step__notice wm-cert-step__notice--warning"
      role="status"
      data-testid="check-invalidated-notice"
    >
      <UiBadge label="재조회 필요" tone="warning" size="small" />
      <p class="wm-cert-step__notice-text">{{ invalidatedNotice }}</p>
    </div>

    <div
      v-else-if="hasViewableResult"
      class="wm-cert-step__notice wm-cert-step__notice--info"
      data-testid="last-check-summary-banner"
    >
      <div class="wm-cert-step__notice-head">
        <UiBadge
          :label="lastAssessment?.registration_allowed ? '사전 검사 통과' : '확인 필요'"
          :tone="lastAssessment?.registration_allowed ? 'positive' : 'error'"
          size="small"
        />
        <span class="wm-cert-step__notice-text">
          {{
            lastAssessment?.registration_allowed
              ? '현재 입력으로 사전 검사가 완료되었어요.'
              : '현재 입력의 이전 조회 결과가 있어요.'
          }}
        </span>
      </div>
      <UiButton
        type="button"
        variant="outlined"
        tone="neutral"
        size="small"
        data-testid="view-last-check-result"
        @click="emit('viewLastResult')"
      >
        최근 조회 결과 보기
      </UiButton>
    </div>

    <UiStateView
      v-if="loading"
      state="loading"
      compact
      title="공식 인증·국내외 리콜 정보를 조회하고 있어요"
      description="입력한 내용은 유지되며 조회가 완료되면 결과를 바로 보여 드려요."
      :skeleton-count="2"
      data-testid="check-loading-state"
    />

    <div class="wm-cert-step__form">
      <UiSelect
        id="wm-cert-type"
        :model-value="draft.certification.certificationType"
        label="인증·신고 유형"
        placeholder="인증·신고 유형을 선택해 주세요"
        :options="certificationOptions"
        required
        :error="errors.certificationType"
        :hint="selectedPolicy?.guidance"
        @update:model-value="emit('updateCertification', 'certificationType', $event)"
      />

      <div
        v-if="selectedPolicy && !selectedPolicy.lookup_supported"
        class="wm-cert-step__policy-note"
        data-testid="cert-type-unsupported-hint"
      >
        <UiBadge label="공식 조회 미지원" tone="info" size="small" />
        <p class="wm-cert-step__policy-note-text">
          선택한 인증 유형은 공식 자동 조회를 지원하지 않아요.
          {{
            selectedPolicy.allow_unsupported
              ? '품목 예외 정책과 리콜 조건 충족 시 진행할 수 있으며 인증 완료로 표시하지 않아요.'
              : '현재 품목 정책에서는 공식 조회 결과 확인 전까지 등록할 수 없어요.'
          }}
        </p>
      </div>

      <UiTextField
        id="wm-cert-number"
        :model-value="draft.certification.certificationNumber"
        label="인증·신고 번호"
        placeholder="인증·신고 번호를 입력해 주세요"
        :required="selectedPolicy?.number_required ?? false"
        :error="errors.certificationNumber"
        clearable
        @update:model-value="emit('updateCertification', 'certificationNumber', $event)"
      />

      <UiTextField
        id="wm-cert-model-name"
        :model-value="draft.productBase.model_name"
        label="제품 모델명"
        placeholder="모델명을 입력해 주세요"
        :required="isModelRequired"
        :error="errors.modelName"
        hint="5단계 상품 주요정보의 모델명과 자동으로 연동돼요."
        clearable
        @update:model-value="emit('updateModelField', 'model_name', $event)"
      />

      <UiTextField
        id="wm-cert-derivative-model"
        :model-value="draft.productBase.derivative_model"
        label="파생모델 (해당 시)"
        placeholder="파생모델을 입력해 주세요"
        :error="errors.derivativeModel"
        hint="파생모델이 있는 경우 입력하면 공식 기록 대조에 함께 사용돼요."
        clearable
        @update:model-value="emit('updateModelField', 'derivative_model', $event)"
      />
    </div>

    <div class="wm-cert-step__linked-card" data-testid="check-linked-inputs">
      <div class="wm-cert-step__linked-head">
        <h3 class="wm-cert-step__linked-title">함께 대조할 입력 정보</h3>
        <UiButton
          type="button"
          variant="text"
          tone="neutral"
          size="small"
          data-testid="go-to-details-button"
          @click="emit('goToDetails')"
        >
          주요정보 수정
        </UiButton>
      </div>
      <dl class="wm-cert-step__dl">
        <div class="wm-cert-step__dl-row">
          <dt>상품명</dt>
          <dd>{{ draft.basic.name || '미입력' }}</dd>
        </div>
        <div class="wm-cert-step__dl-row">
          <dt>제조사</dt>
          <dd>{{ draft.productBase.manufacturer || '미입력' }}</dd>
        </div>
      </dl>
    </div>

    <div class="wm-cert-step__guide-trigger">
      <UiButton
        type="button"
        variant="text"
        tone="neutral"
        size="medium"
        data-testid="open-cert-guide-button"
        @click="showGuideSheet = true"
      >
        조회 예외 안내
      </UiButton>
    </div>

    <UiBottomSheet
      :open="showGuideSheet"
      title="인증·리콜 조회 예외 안내"
      @close="showGuideSheet = false"
    >
      <div class="wm-cert-guide">
        <p class="wm-cert-guide__lead">
          공식 인증(KC)과 국내·국외 리콜은 국가기술표준원 제품안전정보센터(SafetyKorea) 공개
          데이터로 조회해요.
        </p>

        <ul class="wm-cert-guide__list">
          <li>
            <strong>정상 조회 · 0건</strong>과 <strong>조회 오류</strong>는 구분해 표시해요. 조회
            결과가 없다는 이유만으로 인증 완료나 안전한 상품으로 표시하지 않아요.
          </li>
          <li>
            <strong>인증 조회 오류</strong>는 리콜 조회가 정상 0건이더라도 상쇄되지 않으며,
            국내·국외 리콜 중 한쪽이라도 오류가 발생하면 등록할 수 없어요.
          </li>
          <li>
            품목·상품명·모델명·파생모델·제조사·인증정보를 변경하면 이전 검사 결과는 무효화되며 다시
            조회해야 해요.
          </li>
          <li>사전 검사는 입력 검토용이며 최종 상품 등록 시 서버가 공식 정보를 다시 검사해요.</li>
        </ul>

        <div v-if="policy && policy.certification_types.length > 0" class="wm-cert-guide__policies">
          <h4 class="wm-cert-guide__sub">선택 품목의 인증 유형 정책</h4>
          <ul class="wm-cert-guide__policy-list">
            <li
              v-for="item in policy.certification_types"
              :key="item.certification_type"
              class="wm-cert-guide__policy-item"
            >
              <div class="wm-cert-guide__policy-head">
                <strong>{{ formatCertificationTypeLabel(item.certification_type) }}</strong>
                <UiBadge
                  :label="item.lookup_supported ? '공식 조회 지원' : '공식 조회 미지원'"
                  :tone="item.lookup_supported ? 'positive' : 'info'"
                  size="small"
                />
              </div>
              <p v-if="item.guidance" class="wm-cert-guide__policy-desc">{{ item.guidance }}</p>
            </li>
          </ul>
        </div>
      </div>
    </UiBottomSheet>
  </section>
</template>

<style scoped>
.wm-cert-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-cert-step__category {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-step__category-label {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cert-step__category-value {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-sub);
}

.wm-cert-step__notice {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-2);
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-cert-step__notice--warning {
  border-color: var(--wm-color-delay);
  background-color: var(--wm-color-brand-surface);
}

.wm-cert-step__notice--info {
  border-color: var(--wm-color-info);
  background-color: var(--wm-color-soft);
}

.wm-cert-step__notice-head {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-cert-step__notice-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-cert-step__form {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-cert-step__policy-note {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-2);
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-info);
  background-color: var(--wm-color-soft);
}

.wm-cert-step__policy-note-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cert-step__linked-card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-cert-step__linked-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-cert-step__linked-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cert-step__dl {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-step__dl-row {
  display: grid;
  grid-template-columns: 72px minmax(0, 1fr);
  gap: var(--wm-space-2);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-cert-step__dl-row dt {
  color: var(--wm-color-sub);
}

.wm-cert-step__dl-row dd {
  margin: 0;
  color: var(--wm-color-ink);
  word-break: break-word;
}

.wm-cert-step__guide-trigger {
  display: flex;
  justify-content: center;
}

.wm-cert-guide {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-cert-guide__lead {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-cert-guide__list {
  margin: 0;
  padding-left: var(--wm-space-4);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cert-guide__sub {
  margin: 0 0 var(--wm-space-2);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cert-guide__policy-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cert-guide__policy-item {
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-sm);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-guide__policy-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  font-size: var(--wm-text-label-size);
  color: var(--wm-color-ink);
}

.wm-cert-guide__policy-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}
</style>
