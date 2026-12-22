import { computed, onBeforeUnmount, reactive, ref } from 'vue';
import { isApiError } from '../../../types/apiError';
import type { DescriptionDocNode } from '../../ticketing/types';
import { uploadSellerImage } from '../api/sellerFileApi';
import { runProductSafetyCheck } from '../api/sellerProductCheckApi';
import { fetchCategories, fetchCategoryRegistrationPolicy } from '../api/sellerProductMetaApi';
import {
  createEmptyProductRegistrationDraft,
  REGISTRATION_STEPS,
  type BasicSaleDraft,
  type CategoryGroup,
  type CertificationDraft,
  type CertificationStepSubView,
  type FieldDefinition,
  type FieldErrorsMap,
  type PolicyReconcileSummary,
  type ProductCheckAssessment,
  type RegistrationPolicy,
  type RegistrationStepId,
  type UploadedSellerFile,
} from '../types';
import {
  buildCheckInputFingerprint,
  buildProductCheckRequest,
  validateCertificationInputs,
} from '../utils/certificationCheck';
import {
  inspectDescriptionDoc,
  isInternalFileContentUrl,
  MAX_DESCRIPTION_BYTES,
  MAX_DESCRIPTION_IMAGE_NODES,
  MAX_GALLERY_IMAGES,
  sanitizeDescriptionDoc,
  validateDescriptionDoc,
  validateGalleryImages,
} from '../utils/descriptionDoc';
import {
  getPolicyFieldValue,
  getPolicyReadiness,
  reconcileDraftForPolicy,
  setPolicyFieldValue,
  validateBasicSale,
  validatePolicySection,
} from '../utils/fieldValidation';
import {
  formatFileUploadErrorMessage,
  validateImageFileBeforeUpload,
} from '../utils/productImageUpload';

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
  const imagesError = ref<string | null>(null);
  const imagesUploading = ref(false);
  const descriptionError = ref<string | null>(null);
  const bodyImageUploading = ref(false);
  const descriptionPreviewOpen = ref(false);
  const productErrors = ref<FieldErrorsMap>({});
  const certificationErrors = ref<FieldErrorsMap>({});
  const noticeErrors = ref<FieldErrorsMap>({});
  const stepBannerError = ref<string | null>(null);

  const certificationSubView = ref<CertificationStepSubView>('input');
  const checkAssessment = ref<ProductCheckAssessment | null>(null);
  const checkedInputFingerprint = ref<string | null>(null);
  const checkLoading = ref(false);
  const checkRequestError = ref<string | null>(null);
  const checkInvalidatedNotice = ref<string | null>(null);

  let categoriesAbort: AbortController | null = null;
  let policyAbort: AbortController | null = null;
  let policyRequestSeq = 0;
  let checkAbort: AbortController | null = null;
  let checkRequestSeq = 0;
  let fileUploadAbort: AbortController | null = null;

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

  const currentCheckFingerprint = computed(() => buildCheckInputFingerprint(draft));

  const isCheckStale = computed(
    () =>
      checkAssessment.value !== null &&
      checkedInputFingerprint.value !== currentCheckFingerprint.value,
  );

  const activeCheckAssessment = computed<ProductCheckAssessment | null>(() =>
    isCheckStale.value ? null : checkAssessment.value,
  );

  const canProceedCertificationStep = computed(
    () =>
      !checkLoading.value &&
      !checkRequestError.value &&
      activeCheckAssessment.value !== null &&
      activeCheckAssessment.value.registration_allowed === true,
  );

  function invalidateCheckResult(reason?: string): void {
    if (checkLoading.value) {
      checkAbort?.abort();
      checkRequestSeq += 1;
      checkLoading.value = false;
    }

    const hadPriorResult = checkAssessment.value !== null || checkRequestError.value !== null;
    if (!hadPriorResult) {
      return;
    }

    if (
      checkAssessment.value !== null &&
      checkedInputFingerprint.value === currentCheckFingerprint.value
    ) {
      return;
    }

    checkAssessment.value = null;
    checkedInputFingerprint.value = null;
    checkRequestError.value = null;
    checkInvalidatedNotice.value =
      reason ??
      '입력 정보가 변경되어 이전 검사 결과가 무효화되었어요. 현재 입력으로 다시 조회해 주세요.';
    if (certificationSubView.value === 'result') {
      certificationSubView.value = 'input';
    }
  }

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
        invalidateCheckResult(
          '품목이 변경되어 이전 인증·리콜 검사 결과가 무효화되었어요. 다시 조회해 주세요.',
        );
      }

      productErrors.value = {};
      certificationErrors.value = {};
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
      invalidateCheckResult();
      productErrors.value = {};
      certificationErrors.value = {};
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
    if (key === 'name') {
      if (certificationErrors.value.name) {
        const next = { ...certificationErrors.value };
        delete next.name;
        certificationErrors.value = next;
      }
      invalidateCheckResult();
    }
    stepBannerError.value = null;
  }

  async function uploadGalleryFiles(files: File[]): Promise<void> {
    if (files.length === 0 || imagesUploading.value) {
      return;
    }

    imagesError.value = null;
    stepBannerError.value = null;

    const remainingSlots = MAX_GALLERY_IMAGES - draft.galleryImages.length;
    if (remainingSlots <= 0) {
      imagesError.value = `상품 갤러리 이미지는 최대 ${MAX_GALLERY_IMAGES}장까지 등록할 수 있어요. 기존 이미지를 삭제한 뒤 추가해 주세요.`;
      return;
    }

    let overflowNotice: string | null = null;
    const filesToProcess = files.slice(0, remainingSlots);
    if (files.length > remainingSlots) {
      overflowNotice = `상품 갤러리 이미지는 최대 ${MAX_GALLERY_IMAGES}장까지 등록할 수 있어요. 초과된 ${files.length - remainingSlots}장은 제외되었어요.`;
    }

    const validFiles: File[] = [];
    let validationError: string | null = null;
    for (const file of filesToProcess) {
      const check = validateImageFileBeforeUpload(file);
      if (!check.valid) {
        validationError = check.error;
        continue;
      }
      validFiles.push(file);
    }

    if (validFiles.length === 0) {
      imagesError.value = validationError ?? overflowNotice;
      return;
    }

    fileUploadAbort?.abort();
    fileUploadAbort = new AbortController();
    imagesUploading.value = true;

    let uploadError: string | null = null;
    try {
      for (const file of validFiles) {
        if (draft.galleryImages.length >= MAX_GALLERY_IMAGES) {
          overflowNotice = `상품 갤러리 이미지는 최대 ${MAX_GALLERY_IMAGES}장까지 등록할 수 있어요.`;
          break;
        }
        try {
          const uploaded = await uploadSellerImage(file, 'PRODUCT_GALLERY', fileUploadAbort.signal);
          if (
            uploaded.purpose !== 'PRODUCT_GALLERY' ||
            !isInternalFileContentUrl(uploaded.content_url)
          ) {
            uploadError = '상품 갤러리 용도로 업로드한 본인 소유 파일만 연결할 수 있어요.';
            continue;
          }
          draft.galleryImages.push({
            id: uploaded.id,
            purpose: 'PRODUCT_GALLERY',
            mime_type: uploaded.mime_type,
            byte_size: uploaded.byte_size,
            content_url: uploaded.content_url,
            created_at: uploaded.created_at,
            file_name: file.name,
          });
        } catch (error) {
          if (isApiError(error) && error.isCanceled) {
            return;
          }
          uploadError = formatFileUploadErrorMessage(error);
        }
      }
    } finally {
      imagesUploading.value = false;
    }

    imagesError.value = uploadError ?? validationError ?? overflowNotice;
  }

  function setRepresentativeGalleryImage(index: number): void {
    if (index <= 0 || index >= draft.galleryImages.length) {
      return;
    }
    const [target] = draft.galleryImages.splice(index, 1);
    if (target) {
      draft.galleryImages.unshift(target);
    }
    imagesError.value = null;
    stepBannerError.value = null;
  }

  function moveGalleryImage(fromIndex: number, toIndex: number): void {
    if (
      fromIndex === toIndex ||
      fromIndex < 0 ||
      toIndex < 0 ||
      fromIndex >= draft.galleryImages.length ||
      toIndex >= draft.galleryImages.length
    ) {
      return;
    }
    const [target] = draft.galleryImages.splice(fromIndex, 1);
    if (target) {
      draft.galleryImages.splice(toIndex, 0, target);
    }
    imagesError.value = null;
    stepBannerError.value = null;
  }

  function removeGalleryImage(index: number): void {
    if (index < 0 || index >= draft.galleryImages.length) {
      return;
    }
    draft.galleryImages.splice(index, 1);
    imagesError.value = null;
    stepBannerError.value = null;
  }

  function updateDescriptionDoc(nextDoc: DescriptionDocNode): void {
    const report = sanitizeDescriptionDoc(nextDoc);
    draft.descriptionDoc = report.doc;
    stepBannerError.value = null;

    const stats = inspectDescriptionDoc(report.doc);
    if (report.removedExternalImages > 0) {
      descriptionError.value =
        '외부 이미지 URL은 표시·저장할 수 없어 제외했어요. 본문 이미지 첨부로 업로드한 파일만 사용해 주세요.';
      return;
    }
    if (report.removedUnsafeNodes > 0 || report.removedUnsafeMarks > 0) {
      descriptionError.value =
        '허용되지 않은 HTML·스크립트 또는 서식이 제외되었어요. 텍스트·굵게·목록·본문 이미지만 사용할 수 있어요.';
      return;
    }
    if (stats.byteSize > MAX_DESCRIPTION_BYTES) {
      descriptionError.value = '상세설명 본문 용량은 1MiB 이하로 작성해 주세요.';
      return;
    }
    if (stats.imageNodeCount > MAX_DESCRIPTION_IMAGE_NODES) {
      descriptionError.value = `본문 이미지는 최대 ${MAX_DESCRIPTION_IMAGE_NODES}개까지 첨부할 수 있어요.`;
      return;
    }
    descriptionError.value = null;
  }

  async function uploadBodyImage(file: File): Promise<UploadedSellerFile | null> {
    if (bodyImageUploading.value) {
      return null;
    }

    descriptionError.value = null;
    stepBannerError.value = null;

    const stats = inspectDescriptionDoc(draft.descriptionDoc);
    if (stats.imageNodeCount >= MAX_DESCRIPTION_IMAGE_NODES) {
      descriptionError.value = `본문 이미지는 최대 ${MAX_DESCRIPTION_IMAGE_NODES}개까지 첨부할 수 있어요. (갤러리 10장과 별도 제한)`;
      return null;
    }

    const check = validateImageFileBeforeUpload(file);
    if (!check.valid) {
      descriptionError.value = check.error;
      return null;
    }

    fileUploadAbort?.abort();
    fileUploadAbort = new AbortController();
    bodyImageUploading.value = true;

    try {
      const uploaded = await uploadSellerImage(file, 'PRODUCT_BODY', fileUploadAbort.signal);
      if (uploaded.purpose !== 'PRODUCT_BODY' || !isInternalFileContentUrl(uploaded.content_url)) {
        descriptionError.value = '본문 이미지 용도로 업로드한 본인 소유 파일만 삽입할 수 있어요.';
        return null;
      }
      if (!draft.bodyImageIds.includes(uploaded.id)) {
        draft.bodyImageIds.push(uploaded.id);
      }
      return uploaded;
    } catch (error) {
      if (isApiError(error) && error.isCanceled) {
        return null;
      }
      descriptionError.value = formatFileUploadErrorMessage(error);
      return null;
    } finally {
      bodyImageUploading.value = false;
    }
  }

  function openDescriptionPreview(): void {
    descriptionPreviewOpen.value = true;
    stepBannerError.value = null;
  }

  function closeDescriptionPreview(): void {
    descriptionPreviewOpen.value = false;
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
      if (
        source === 'name' ||
        source === 'model_name' ||
        source === 'derivative_model' ||
        source === 'manufacturer' ||
        source === 'certification_type' ||
        source === 'certification_number'
      ) {
        invalidateCheckResult();
      }
    }

    stepBannerError.value = null;
  }

  function updateCertificationField<K extends keyof CertificationDraft>(
    key: K,
    value: string,
  ): void {
    draft.certification[key] = value;
    if (certificationErrors.value[key]) {
      const next = { ...certificationErrors.value };
      delete next[key];
      certificationErrors.value = next;
    }
    if (key === 'certificationType' && certificationErrors.value.certificationNumber) {
      const next = { ...certificationErrors.value };
      delete next.certificationNumber;
      certificationErrors.value = next;
    }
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
    invalidateCheckResult();
    stepBannerError.value = null;
  }

  function updateCertificationModelField(
    key: 'model_name' | 'derivative_model',
    value: string,
  ): void {
    draft.productBase[key] = value;
    const certErrorKey = key === 'model_name' ? 'modelName' : 'derivativeModel';
    if (certificationErrors.value[certErrorKey]) {
      const next = { ...certificationErrors.value };
      delete next[certErrorKey];
      certificationErrors.value = next;
    }
    if (policy.value) {
      for (const field of policy.value.product_fields) {
        if (field.source_field === key && productErrors.value[field.field_key]) {
          const next = { ...productErrors.value };
          delete next[field.field_key];
          productErrors.value = next;
        }
      }
      for (const field of policy.value.notice_fields) {
        if (field.source_field === key && noticeErrors.value[field.field_key]) {
          const next = { ...noticeErrors.value };
          delete next[field.field_key];
          noticeErrors.value = next;
        }
      }
    }
    invalidateCheckResult();
    stepBannerError.value = null;
  }

  function openCertificationInput(): void {
    certificationSubView.value = 'input';
    stepBannerError.value = null;
  }

  function openCertificationResult(): void {
    if (activeCheckAssessment.value || checkRequestError.value) {
      certificationSubView.value = 'result';
      stepBannerError.value = null;
    }
  }

  async function runProductCheck(): Promise<boolean> {
    if (checkLoading.value) {
      return false;
    }

    const errors = validateCertificationInputs(draft, policy.value);
    certificationErrors.value = errors;
    if (Object.keys(errors).length > 0) {
      stepBannerError.value =
        errors._policy ?? errors.name ?? '인증정보의 필수·형식 오류 항목을 확인해 주세요.';
      certificationSubView.value = 'input';
      return false;
    }

    checkAbort?.abort();
    checkAbort = new AbortController();
    const requestSeq = ++checkRequestSeq;
    const requestFingerprint = buildCheckInputFingerprint(draft);

    checkLoading.value = true;
    checkRequestError.value = null;
    checkInvalidatedNotice.value = null;
    stepBannerError.value = null;

    try {
      const result = await runProductSafetyCheck(
        buildProductCheckRequest(draft),
        checkAbort.signal,
      );
      if (
        requestSeq !== checkRequestSeq ||
        requestFingerprint !== buildCheckInputFingerprint(draft)
      ) {
        return false;
      }
      checkAssessment.value = result;
      checkedInputFingerprint.value = requestFingerprint;
      certificationSubView.value = 'result';
      return true;
    } catch (error) {
      if (isApiError(error) && error.isCanceled) {
        return false;
      }
      if (requestSeq !== checkRequestSeq) {
        return false;
      }
      if (isApiError(error) && error.status === 400 && error.code === 'INVALID_INPUT') {
        const mappedErrors: FieldErrorsMap = {};
        for (const item of error.fields ?? []) {
          if (item.field === 'certification_type') {
            mappedErrors.certificationType = item.message;
          } else if (item.field === 'certification_number') {
            mappedErrors.certificationNumber = item.message;
          } else if (item.field === 'model_name') {
            mappedErrors.modelName = item.message;
          } else if (item.field === 'derivative_model') {
            mappedErrors.derivativeModel = item.message;
          } else if (item.field === 'name') {
            mappedErrors.name = item.message;
          }
        }
        if (Object.keys(mappedErrors).length > 0) {
          certificationErrors.value = mappedErrors;
          stepBannerError.value =
            error.message || '인증정보 입력값을 확인한 뒤 다시 조회해 주세요.';
          certificationSubView.value = 'input';
          return false;
        }
      }

      checkAssessment.value = null;
      checkedInputFingerprint.value = null;
      checkRequestError.value =
        isApiError(error) && error.message
          ? error.message
          : '네트워크 연결을 확인한 뒤 다시 시도해 주세요.';
      certificationSubView.value = 'result';
      return false;
    } finally {
      if (requestSeq === checkRequestSeq) {
        checkLoading.value = false;
      }
    }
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

    if (stepId === 'images') {
      if (imagesUploading.value) {
        stepBannerError.value = '상품 이미지를 업로드하는 중이에요. 잠시만 기다려 주세요.';
        return false;
      }
      const error = validateGalleryImages(draft.galleryImages);
      imagesError.value = error;
      if (error) {
        stepBannerError.value = error;
        return false;
      }
      return true;
    }

    if (stepId === 'description') {
      if (bodyImageUploading.value) {
        stepBannerError.value = '본문 이미지를 업로드하는 중이에요. 잠시만 기다려 주세요.';
        return false;
      }
      const validation = validateDescriptionDoc(draft.descriptionDoc);
      descriptionError.value = validation.error;
      if (!validation.valid) {
        stepBannerError.value = validation.error;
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

    if (stepId === 'certification') {
      if (checkLoading.value) {
        stepBannerError.value = '공식 인증·리콜 정보를 조회하고 있어요. 잠시만 기다려 주세요.';
        return false;
      }
      if (!canProceedCertificationStep.value) {
        stepBannerError.value =
          '현재 입력으로 공식 인증·리콜 사전 검사를 통과해야 다음 단계로 이동할 수 있어요.';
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
    if (currentStep.value.id === 'description' && descriptionPreviewOpen.value) {
      closeDescriptionPreview();
      return true;
    }
    if (currentStep.value.id === 'certification' && certificationSubView.value === 'result') {
      openCertificationInput();
      return true;
    }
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
    if (stepId !== 'certification') {
      certificationSubView.value = 'input';
    }
    if (stepId !== 'description') {
      descriptionPreviewOpen.value = false;
    }
    currentStepIndex.value = targetIndex;
    return true;
  }

  onBeforeUnmount(() => {
    categoriesAbort?.abort();
    policyAbort?.abort();
    checkAbort?.abort();
    fileUploadAbort?.abort();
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
    imagesError,
    imagesUploading,
    descriptionError,
    bodyImageUploading,
    descriptionPreviewOpen,
    productErrors,
    certificationErrors,
    noticeErrors,
    stepBannerError,
    certificationSubView,
    checkAssessment: activeCheckAssessment,
    checkLoading,
    checkRequestError,
    checkInvalidatedNotice,
    isCheckStale,
    canProceedCertificationStep,
    loadCategories,
    selectCategory,
    updateBasicField,
    uploadGalleryFiles,
    setRepresentativeGalleryImage,
    moveGalleryImage,
    removeGalleryImage,
    updateDescriptionDoc,
    uploadBodyImage,
    openDescriptionPreview,
    closeDescriptionPreview,
    getDynamicFieldValue,
    updateDynamicField,
    updateCertificationField,
    updateCertificationModelField,
    openCertificationInput,
    openCertificationResult,
    runProductCheck,
    validateCurrentStep,
    goNext,
    goPrevious,
    goToStep,
  };
}
