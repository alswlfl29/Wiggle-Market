import { computed, onBeforeUnmount, reactive, ref } from 'vue';
import { isApiError } from '../../../types/apiError';
import { fetchCategories, fetchCategoryRegistrationPolicy } from '../api/sellerProductMetaApi';
import {
  createEmptyProductRegistrationDraft,
  REGISTRATION_STEPS,
  type BasicSaleDraft,
  type CategoryGroup,
  type CertificationDraft,
  type FieldDefinition,
  type FieldErrorsMap,
  type PolicyReconcileSummary,
  type RegistrationPolicy,
  type RegistrationStepId,
} from '../types';
import {
  getPolicyFieldValue,
  getPolicyReadiness,
  reconcileDraftForPolicy,
  setPolicyFieldValue,
  validateBasicSale,
  validatePolicySection,
} from '../utils/fieldValidation';

function formatReconcileMessage(summary: PolicyReconcileSummary): string | null {
  const parts: string[] = [];
  if (summary.removedAttributeKeys.length > 0) {
    parts.push(`상품 속성 ${summary.removedAttributeKeys.length}건`);
  }
  if (summary.removedNoticeKeys.length > 0) {
    parts.push(`고시 항목 ${summary.removedNoticeKeys.length}건`);
  }
  if (summary.resetManufacturedOn) {
    parts.push('제조일자(단위 변경)');
  }
  if (summary.resetCertification) {
    parts.push('인증정보');
  }
  if (parts.length === 0) {
    return null;
  }
  return `품목이 변경되어 새 품목 정책과 맞지 않는 기존 입력(${parts.join(', ')})을 정리했어요.`;
}

export function useProductRegistrationForm() {
  const currentStepIndex = ref(0);
  const categories = ref<CategoryGroup[]>([]);
  const categoriesLoading = ref(false);
  const categoriesError = ref<string | null>(null);

  const policy = ref<RegistrationPolicy | null>(null);
  const policyLoading = ref(false);
  const policyError = ref<string | null>(null);
  const policyReconcileNotice = ref<string | null>(null);

  const draft = reactive(createEmptyProductRegistrationDraft());

  const basicErrors = ref<FieldErrorsMap>({});
  const productErrors = ref<FieldErrorsMap>({});
  const noticeErrors = ref<FieldErrorsMap>({});
  const stepBannerError = ref<string | null>(null);

  let categoriesAbort: AbortController | null = null;
  let policyAbort: AbortController | null = null;
  let policyRequestSeq = 0;

  const currentStep = computed(
    () => REGISTRATION_STEPS[currentStepIndex.value] ?? REGISTRATION_STEPS[0],
  );
  const totalSteps = REGISTRATION_STEPS.length;

  const policyReadiness = computed(() => getPolicyReadiness(policy.value));

  const selectedCategoryPath = computed(() => {
    if (!draft.categoryId) {
      return null;
    }
    for (const group of categories.value) {
      const child = group.children.find((item) => item.id === draft.categoryId);
      if (child) {
        return {
          parentName: group.name,
          childName: child.name,
          fullLabel: `${group.name} > ${child.name}`,
        };
      }
    }
    if (policy.value?.category) {
      return {
        parentName: '',
        childName: policy.value.category.name,
        fullLabel: policy.value.category.name,
      };
    }
    return null;
  });

  const canProceedCategoryStep = computed(
    () => !policyLoading.value && !policyError.value && policyReadiness.value.ready,
  );

  async function loadCategories(): Promise<void> {
    categoriesAbort?.abort();
    categoriesAbort = new AbortController();
    categoriesLoading.value = true;
    categoriesError.value = null;

    try {
      categories.value = await fetchCategories(categoriesAbort.signal);
    } catch (error) {
      if (isApiError(error) && error.isCanceled) {
        return;
      }
      categories.value = [];
      categoriesError.value =
        isApiError(error) && error.message
          ? error.message
          : '카테고리 목록을 불러오지 못했어요. 잠시 후 다시 시도해 주세요.';
    } finally {
      categoriesLoading.value = false;
    }
  }

  async function selectCategory(
    parentCategoryId: string,
    categoryId: string,
    options: { forceReload?: boolean } = {},
  ): Promise<void> {
    const isSameCategory =
      draft.categoryId === categoryId &&
      policy.value?.category.id === categoryId &&
      !policyError.value;
    if (isSameCategory && !options.forceReload) {
      return;
    }

    const hadPreviousCategory = draft.categoryId !== null && draft.categoryId !== categoryId;
    draft.parentCategoryId = parentCategoryId;
    draft.categoryId = categoryId;

    policyAbort?.abort();
    policyAbort = new AbortController();
    const requestSeq = ++policyRequestSeq;

    policyLoading.value = true;
    policyError.value = null;
    stepBannerError.value = null;
    policyReconcileNotice.value = null;

    try {
      const loaded = await fetchCategoryRegistrationPolicy(categoryId, policyAbort.signal);
      if (requestSeq !== policyRequestSeq) {
        return;
      }
      policy.value = loaded;

      const summary = reconcileDraftForPolicy(draft, loaded);
      if (hadPreviousCategory) {
        policyReconcileNotice.value = formatReconcileMessage(summary);
      }

      productErrors.value = {};
      noticeErrors.value = {};
    } catch (error) {
      if (isApiError(error) && error.isCanceled) {
        return;
      }
      if (requestSeq !== policyRequestSeq) {
        return;
      }
      policy.value = null;
      reconcileDraftForPolicy(draft, null);
      productErrors.value = {};
      noticeErrors.value = {};

      if (isApiError(error) && error.code === 'CATEGORY_POLICY_INVALID') {
        policyError.value =
          error.message || '선택한 품목의 등록 정책 정의가 올바르지 않아 진행할 수 없어요.';
      } else if (
        isApiError(error) &&
        (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')
      ) {
        policyError.value = '선택한 품목 정보를 찾을 수 없어요. 다른 품목을 선택해 주세요.';
      } else {
        policyError.value =
          isApiError(error) && error.message
            ? error.message
            : '품목 등록 정책을 불러오지 못했어요. 다시 시도해 주세요.';
      }
    } finally {
      if (requestSeq === policyRequestSeq) {
        policyLoading.value = false;
      }
    }
  }

  function updateBasicField<K extends keyof BasicSaleDraft>(key: K, value: string): void {
    draft.basic[key] = value;
    if (basicErrors.value[key]) {
      const next = { ...basicErrors.value };
      delete next[key];
      basicErrors.value = next;
    }
    if (key === 'startsAt' && basicErrors.value.endsAt) {
      const next = { ...basicErrors.value };
      delete next.endsAt;
      basicErrors.value = next;
    }
    if (key === 'supplyQuantity' && basicErrors.value.perMemberLimit) {
      const next = { ...basicErrors.value };
      delete next.perMemberLimit;
      basicErrors.value = next;
    }
    if (key === 'name' && noticeErrors.value.name) {
      const next = { ...noticeErrors.value };
      delete next.name;
      noticeErrors.value = next;
    }
    stepBannerError.value = null;
  }

  function getDynamicFieldValue(field: FieldDefinition, section: 'product' | 'notice'): string {
    return getPolicyFieldValue(draft, field, section);
  }

  function updateDynamicField(
    field: FieldDefinition,
    section: 'product' | 'notice',
    value: string,
  ): void {
    setPolicyFieldValue(draft, field, section, value);

    if (section === 'product' && productErrors.value[field.field_key]) {
      const next = { ...productErrors.value };
      delete next[field.field_key];
      productErrors.value = next;
    }
    if (section === 'notice' && noticeErrors.value[field.field_key]) {
      const next = { ...noticeErrors.value };
      delete next[field.field_key];
      noticeErrors.value = next;
    }

    if (field.source_field) {
      const source = field.source_field;
      if (source === 'name' && basicErrors.value.name) {
        const next = { ...basicErrors.value };
        delete next.name;
        basicErrors.value = next;
      }
      if (policy.value) {
        for (const related of policy.value.product_fields) {
          if (related.source_field === source && productErrors.value[related.field_key]) {
            const next = { ...productErrors.value };
            delete next[related.field_key];
            productErrors.value = next;
          }
        }
        for (const related of policy.value.notice_fields) {
          if (related.source_field === source && noticeErrors.value[related.field_key]) {
            const next = { ...noticeErrors.value };
            delete next[related.field_key];
            noticeErrors.value = next;
          }
        }
      }
    }

    stepBannerError.value = null;
  }

  function updateCertificationField<K extends keyof CertificationDraft>(
    key: K,
    value: string,
  ): void {
    draft.certification[key] = value;
    const sourceKey = key === 'certificationType' ? 'certification_type' : 'certification_number';
    if (policy.value) {
      for (const field of policy.value.notice_fields) {
        if (field.source_field === sourceKey && noticeErrors.value[field.field_key]) {
          const next = { ...noticeErrors.value };
          delete next[field.field_key];
          noticeErrors.value = next;
        }
      }
    }
    stepBannerError.value = null;
  }

  function validateCurrentStep(now: Date = new Date()): boolean {
    const stepId = currentStep.value.id;

    if (stepId === 'category') {
      if (policyLoading.value) {
        stepBannerError.value = '품목 등록 정책을 확인하는 중이에요. 잠시만 기다려 주세요.';
        return false;
      }
      if (policyError.value) {
        stepBannerError.value = policyError.value;
        return false;
      }
      if (!policyReadiness.value.ready) {
        stepBannerError.value = policyReadiness.value.reason;
        return false;
      }
      return true;
    }

    if (!policyReadiness.value.ready) {
      stepBannerError.value = policyReadiness.value.reason;
      return false;
    }

    if (stepId === 'basic') {
      const errors = validateBasicSale(draft.basic, now);
      basicErrors.value = errors;
      if (Object.keys(errors).length > 0) {
        stepBannerError.value = '기본 판매정보의 오류 항목을 확인해 주세요.';
        return false;
      }
      return true;
    }

    if (stepId === 'details') {
      const errors = validatePolicySection(draft, policy.value, 'product');
      productErrors.value = errors;
      if (Object.keys(errors).length > 0) {
        stepBannerError.value =
          errors._policy ?? '상품 주요정보의 필수·형식 오류 항목을 확인해 주세요.';
        return false;
      }
      return true;
    }

    if (stepId === 'notice') {
      const errors = validatePolicySection(draft, policy.value, 'notice');
      noticeErrors.value = errors;
      if (Object.keys(errors).length > 0) {
        stepBannerError.value =
          errors._policy ?? '상품정보제공고시의 필수·형식 오류 항목을 확인해 주세요.';
        return false;
      }
      return true;
    }

    return true;
  }

  function goNext(now: Date = new Date()): boolean {
    if (currentStepIndex.value >= totalSteps - 1) {
      return false;
    }
    if (!validateCurrentStep(now)) {
      return false;
    }
    stepBannerError.value = null;
    currentStepIndex.value += 1;
    return true;
  }

  function goPrevious(): boolean {
    if (currentStepIndex.value <= 0) {
      return false;
    }
    stepBannerError.value = null;
    currentStepIndex.value -= 1;
    return true;
  }

  function goToStep(stepId: RegistrationStepId): boolean {
    const targetIndex = REGISTRATION_STEPS.findIndex((step) => step.id === stepId);
    if (targetIndex < 0) {
      return false;
    }
    if (targetIndex > currentStepIndex.value && !canProceedCategoryStep.value) {
      stepBannerError.value = policyReadiness.value.reason;
      return false;
    }
    stepBannerError.value = null;
    currentStepIndex.value = targetIndex;
    return true;
  }

  onBeforeUnmount(() => {
    categoriesAbort?.abort();
    policyAbort?.abort();
  });

  return {
    currentStepIndex,
    currentStep,
    totalSteps,
    categories,
    categoriesLoading,
    categoriesError,
    policy,
    policyLoading,
    policyError,
    policyReadiness,
    policyReconcileNotice,
    selectedCategoryPath,
    canProceedCategoryStep,
    draft,
    basicErrors,
    productErrors,
    noticeErrors,
    stepBannerError,
    loadCategories,
    selectCategory,
    updateBasicField,
    getDynamicFieldValue,
    updateDynamicField,
    updateCertificationField,
    validateCurrentStep,
    goNext,
    goPrevious,
    goToStep,
  };
}
