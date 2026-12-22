import { computed, onBeforeUnmount, reactive, ref } from 'vue';
import { isApiError } from '../../../types/apiError';
import { fetchMySellerProfile } from '../../seller/api/sellerProfileApi';
import { fetchSellerSales } from '../../seller/api/sellerSaleApi';
import type { SellerSale } from '../../seller/types';
import type { DescriptionDocNode } from '../../ticketing/types';
import { uploadSellerImage } from '../api/sellerFileApi';
import { runProductSafetyCheck } from '../api/sellerProductCheckApi';
import { fetchCategories, fetchCategoryRegistrationPolicy } from '../api/sellerProductMetaApi';
import {
  fetchSaleForEdit,
  registerSellerSale,
  replaceSellerSale,
} from '../api/sellerProductSaleApi';
import { getSellerSaleEditCache, saveSellerSaleEditCache } from '../state/sellerSaleEditCache';
import {
  createEmptyProductRegistrationDraft,
  REGISTRATION_STEPS,
  type BasicSaleDraft,
  type CategoryGroup,
  type CertificationDraft,
  type CertificationStepSubView,
  type DeliveryFeeType,
  type FieldDefinition,
  type FieldErrorsMap,
  type PolicyReconcileSummary,
  type ProductCheckAssessment,
  type RegistrationFormMode,
  type RegistrationPolicy,
  type RegistrationStepId,
  type ReviewStepSubView,
  type SellerSaleRegistrationResponse,
  type SubmitErrorState,
  type UploadedSellerFile,
} from '../types';
import {
  applySaleDetailToDraft,
  buildProductSaleRegisterRequest,
  buildProductSaleReplaceRequest,
  classifySubmitError,
  mapServerFieldErrors,
  validateAllStepsReadiness,
  validateDeliveryDraft,
} from '../utils/saleSubmission';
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
  const deliveryErrors = ref<FieldErrorsMap>({});
  const stepBannerError = ref<string | null>(null);

  const mode = ref<RegistrationFormMode>('create');
  const editSaleId = ref<string | null>(null);
  const editLoading = ref(false);
  const editLoadError = ref<string | null>(null);
  const editBlockedReason = ref<string | null>(null);
  const editAuthError = ref<'unauthenticated' | 'forbidden' | null>(null);
  const editVersions = ref<{ productVersion: number; saleVersion: number } | null>(null);
  const editBaselineCertFingerprint = ref<string | null>(null);

  const sellerCustomerPhone = ref<string | null>(null);
  const sellerDisplayName = ref<string | null>(null);
  const sellerProfileLoading = ref(false);
  const sellerProfileError = ref<string | null>(null);

  const certificationSubView = ref<CertificationStepSubView>('input');
  const reviewSubView = ref<ReviewStepSubView>('delivery');
  const checkAssessment = ref<ProductCheckAssessment | null>(null);
  const checkedInputFingerprint = ref<string | null>(null);
  const checkLoading = ref(false);
  const checkRequestError = ref<string | null>(null);
  const checkInvalidatedNotice = ref<string | null>(null);

  const submitting = ref(false);
  const submitError = ref<SubmitErrorState | null>(null);
  const savedSale = ref<SellerSaleRegistrationResponse | null>(null);
  const responseCheckLoading = ref(false);
  const responseCheckMatches = ref<SellerSale[] | null>(null);
  const responseCheckError = ref<string | null>(null);

  let categoriesAbort: AbortController | null = null;
  let policyAbort: AbortController | null = null;
  let policyRequestSeq = 0;
  let checkAbort: AbortController | null = null;
  let checkRequestSeq = 0;
  let fileUploadAbort: AbortController | null = null;
  let sellerProfileAbort: AbortController | null = null;
  let submitAbort: AbortController | null = null;
  let editLoadAbort: AbortController | null = null;
  let responseCheckAbort: AbortController | null = null;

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

  const editCertUntouched = computed(
    () =>
      mode.value === 'edit' &&
      editBaselineCertFingerprint.value !== null &&
      editBaselineCertFingerprint.value === currentCheckFingerprint.value,
  );

  const canProceedCertificationStep = computed(
    () =>
      !checkLoading.value &&
      !checkRequestError.value &&
      ((activeCheckAssessment.value !== null &&
        activeCheckAssessment.value.registration_allowed === true) ||
        editCertUntouched.value),
  );

  const stepReadinessList = computed(() =>
    validateAllStepsReadiness({
      draft,
      policy: policy.value,
      selectedCategoryLabel: selectedCategoryPath.value?.fullLabel ?? null,
      checkAssessment: activeCheckAssessment.value,
      isEditMode: mode.value === 'edit',
      editCertUntouched: editCertUntouched.value,
    }),
  );

  const missingSteps = computed(() => stepReadinessList.value.filter((item) => !item.complete));

  const canSubmitRegistration = computed(
    () => !submitting.value && missingSteps.value.length === 0,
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

    if (stepId === 'review' && reviewSubView.value === 'delivery') {
      const errors = validateDeliveryDraft(draft.delivery);
      deliveryErrors.value = errors;
      if (Object.keys(errors).length > 0) {
        stepBannerError.value = '배송비와 출고 예정 안내의 오류 항목을 확인해 주세요.';
        return false;
      }
      return true;
    }

    return true;
  }

  async function loadSellerProfile(): Promise<void> {
    sellerProfileAbort?.abort();
    sellerProfileAbort = new AbortController();
    sellerProfileLoading.value = true;
    sellerProfileError.value = null;

    try {
      const profile = await fetchMySellerProfile(sellerProfileAbort.signal);
      sellerCustomerPhone.value = profile.customer_phone ?? null;
      sellerDisplayName.value = profile.display_name ?? null;
    } catch (error) {
      if (isApiError(error) && error.isCanceled) {
        return;
      }
      sellerProfileError.value =
        isApiError(error) && error.message
          ? error.message
          : '등록된 업체 연락처를 불러오지 못했어요.';
    } finally {
      sellerProfileLoading.value = false;
    }
  }

  function updateDeliveryFeeType(value: DeliveryFeeType): void {
    draft.delivery.deliveryFeeType = value;
    if (value === 'FREE') {
      draft.delivery.deliveryFee = '0';
    } else if (draft.delivery.deliveryFee === '0') {
      draft.delivery.deliveryFee = '';
    }
    if (deliveryErrors.value.deliveryFee) {
      const next = { ...deliveryErrors.value };
      delete next.deliveryFee;
      deliveryErrors.value = next;
    }
    stepBannerError.value = null;
  }

  function updateDeliveryField(key: 'deliveryFee' | 'dispatchNotice', value: string): void {
    draft.delivery[key] = value;
    if (deliveryErrors.value[key]) {
      const next = { ...deliveryErrors.value };
      delete next[key];
      deliveryErrors.value = next;
    }
    stepBannerError.value = null;
  }

  function openDeliveryStep(): void {
    const reviewIdx = REGISTRATION_STEPS.findIndex((step) => step.id === 'review');
    if (reviewIdx >= 0) {
      currentStepIndex.value = reviewIdx;
    }
    reviewSubView.value = 'delivery';
    stepBannerError.value = null;
  }

  function openReviewSummary(): boolean {
    const errors = validateDeliveryDraft(draft.delivery);
    deliveryErrors.value = errors;
    if (Object.keys(errors).length > 0) {
      stepBannerError.value = '배송비와 출고 예정 안내의 오류 항목을 확인해 주세요.';
      return false;
    }
    stepBannerError.value = null;
    reviewSubView.value = 'summary';
    return true;
  }

  function openReviewPreview(): void {
    stepBannerError.value = null;
    reviewSubView.value = 'preview';
  }

  function backToReviewSummary(): void {
    stepBannerError.value = null;
    reviewSubView.value = 'summary';
  }

  async function submitRegistration(now: Date = new Date()): Promise<boolean> {
    if (submitting.value) {
      return false;
    }

    const readinessList = validateAllStepsReadiness({
      draft,
      policy: policy.value,
      selectedCategoryLabel: selectedCategoryPath.value?.fullLabel ?? null,
      checkAssessment: activeCheckAssessment.value,
      isEditMode: mode.value === 'edit',
      editCertUntouched: editCertUntouched.value,
      now,
    });
    const incomplete = readinessList.filter((item) => !item.complete);
    if (incomplete.length > 0) {
      stepBannerError.value =
        incomplete[0]?.errorMessage ?? '누락되었거나 확인이 필요한 단계를 먼저 완료해 주세요.';
      return false;
    }

    submitAbort?.abort();
    submitAbort = new AbortController();
    submitting.value = true;
    submitError.value = null;
    stepBannerError.value = null;
    responseCheckMatches.value = null;
    responseCheckError.value = null;

    try {
      let response: SellerSaleRegistrationResponse;
      if (mode.value === 'edit' && editSaleId.value) {
        const versions = editVersions.value ?? { productVersion: 1, saleVersion: 1 };
        const payload = buildProductSaleReplaceRequest(
          draft,
          policy.value,
          versions.productVersion,
          versions.saleVersion,
        );
        response = await replaceSellerSale(editSaleId.value, payload, submitAbort.signal);
      } else {
        const payload = buildProductSaleRegisterRequest(draft, policy.value);
        response = await registerSellerSale(payload, submitAbort.signal);
      }

      saveSellerSaleEditCache(response, {
        derivativeModel: draft.productBase.derivative_model.trim() || null,
      });
      savedSale.value = response;
      editVersions.value = {
        productVersion: response.product_version,
        saleVersion: response.sale_version,
      };
      reviewSubView.value = 'complete';
      return true;
    } catch (error) {
      if (isApiError(error) && error.isCanceled) {
        return false;
      }

      let firstStepId: RegistrationStepId | null = null;
      if (isApiError(error) && error.fields && error.fields.length > 0) {
        const mapped = mapServerFieldErrors(error.fields, policy.value);
        if (Object.keys(mapped.basic).length > 0) {
          basicErrors.value = { ...basicErrors.value, ...mapped.basic };
        }
        if (Object.keys(mapped.product).length > 0) {
          productErrors.value = { ...productErrors.value, ...mapped.product };
        }
        if (Object.keys(mapped.certification).length > 0) {
          certificationErrors.value = { ...certificationErrors.value, ...mapped.certification };
        }
        if (Object.keys(mapped.notice).length > 0) {
          noticeErrors.value = { ...noticeErrors.value, ...mapped.notice };
        }
        if (Object.keys(mapped.delivery).length > 0) {
          deliveryErrors.value = { ...deliveryErrors.value, ...mapped.delivery };
        }
        if (mapped.images) {
          imagesError.value = mapped.images;
        }
        if (mapped.description) {
          descriptionError.value = mapped.description;
        }
        firstStepId = mapped.firstTargetStepId;
      }

      submitError.value = classifySubmitError(error, mode.value, firstStepId);
      return false;
    } finally {
      submitting.value = false;
    }
  }

  async function checkMySalesAfterUncertainResponse(): Promise<void> {
    if (responseCheckLoading.value) {
      return;
    }
    responseCheckAbort?.abort();
    responseCheckAbort = new AbortController();
    responseCheckLoading.value = true;
    responseCheckError.value = null;

    try {
      const targetName = draft.basic.name.trim();
      const page = await fetchSellerSales(
        {
          q: targetName,
          display_status: null,
          question_filter: 'ALL',
          from: '',
          to: '',
        },
        1,
        responseCheckAbort.signal,
      );
      responseCheckMatches.value = page.items.filter((item) => {
        if (mode.value === 'edit' && editSaleId.value && item.id === editSaleId.value) {
          return true;
        }
        return targetName ? item.title.trim() === targetName : true;
      });
    } catch (error) {
      if (isApiError(error) && error.isCanceled) {
        return;
      }
      responseCheckError.value =
        isApiError(error) && error.message
          ? error.message
          : '내 상품 목록을 확인하지 못했어요. 잠시 후 다시 시도하거나 목록 화면에서 직접 확인해 주세요.';
    } finally {
      responseCheckLoading.value = false;
    }
  }

  async function initializeEditMode(saleId: string): Promise<void> {
    mode.value = 'edit';
    editSaleId.value = saleId;
    editLoading.value = true;
    editLoadError.value = null;
    editBlockedReason.value = null;
    editAuthError.value = null;
    submitError.value = null;
    savedSale.value = null;
    stepBannerError.value = null;

    if (!/^[1-9]\d*$/.test(saleId)) {
      editLoading.value = false;
      editLoadError.value = '올바른 판매글 번호가 아니에요.';
      return;
    }

    editLoadAbort?.abort();
    editLoadAbort = new AbortController();
    const signal = editLoadAbort.signal;

    try {
      let profile: Awaited<ReturnType<typeof fetchMySellerProfile>>;
      try {
        profile = await fetchMySellerProfile(signal);
        sellerCustomerPhone.value = profile.customer_phone ?? null;
        sellerDisplayName.value = profile.display_name ?? null;
      } catch (error) {
        if (isApiError(error) && error.isCanceled) {
          return;
        }
        if (isApiError(error) && (error.status === 401 || error.code === 'UNAUTHENTICATED')) {
          editAuthError.value = 'unauthenticated';
          return;
        }
        if (isApiError(error) && (error.status === 403 || error.code === 'FORBIDDEN')) {
          editAuthError.value = 'forbidden';
          return;
        }
        editLoadError.value =
          isApiError(error) && error.message
            ? error.message
            : '판매업체 정보를 확인하지 못했어요. 다시 시도해 주세요.';
        return;
      }

      const [loadedCategories, detail] = await Promise.all([
        fetchCategories(signal),
        fetchSaleForEdit(saleId, signal),
      ]);
      categories.value = loadedCategories;

      if (profile.id && detail.seller.id && detail.seller.id !== profile.id) {
        editAuthError.value = 'forbidden';
        return;
      }

      const cached = getSellerSaleEditCache(saleId);
      const startsAtMs = new Date(detail.starts_at).getTime();
      const hasStarted = Number.isFinite(startsAtMs) && startsAtMs <= Date.now();
      const hasOrders = (detail.held_quantity ?? 0) > 0 || (detail.sold_quantity ?? 0) > 0;
      const canEditByServer = detail.can_edit !== false && cached?.canEdit !== false;

      if (detail.display_status !== 'SCHEDULED' || hasStarted || hasOrders || !canEditByServer) {
        editBlockedReason.value =
          '판매 시작 전이며 주문이 없는 본인 상품만 수정할 수 있어요. 내 상품 목록에서 주문·Q&A를 확인해 주세요.';
        return;
      }

      const loadedPolicy = await fetchCategoryRegistrationPolicy(detail.category_id, signal);
      policy.value = loadedPolicy;
      policyError.value = null;

      applySaleDetailToDraft({
        draft,
        detail,
        cached,
        categories: loadedCategories,
      });

      editVersions.value = {
        productVersion: detail.product_version ?? cached?.productVersion ?? 1,
        saleVersion: detail.sale_version ?? cached?.saleVersion ?? 1,
      };
      editBaselineCertFingerprint.value = buildCheckInputFingerprint(draft);
      checkAssessment.value = null;
      checkedInputFingerprint.value = null;
      checkRequestError.value = null;
      checkInvalidatedNotice.value = null;

      basicErrors.value = {};
      imagesError.value = null;
      descriptionError.value = null;
      productErrors.value = {};
      certificationErrors.value = {};
      noticeErrors.value = {};
      deliveryErrors.value = {};

      const reviewIdx = REGISTRATION_STEPS.findIndex((step) => step.id === 'review');
      currentStepIndex.value = reviewIdx >= 0 ? reviewIdx : REGISTRATION_STEPS.length - 1;
      reviewSubView.value = 'summary';
    } catch (error) {
      if (isApiError(error) && error.isCanceled) {
        return;
      }
      if (isApiError(error) && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
        editLoadError.value = '수정할 판매글을 찾을 수 없어요.';
      } else {
        editLoadError.value =
          isApiError(error) && error.message
            ? error.message
            : '기존 상품 정보를 불러오지 못했어요. 다시 시도해 주세요.';
      }
    } finally {
      editLoading.value = false;
    }
  }

  async function reloadEditSale(): Promise<void> {
    if (editSaleId.value) {
      await initializeEditMode(editSaleId.value);
    }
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
    if (REGISTRATION_STEPS[currentStepIndex.value]?.id === 'review') {
      reviewSubView.value = 'delivery';
    }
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
    if (currentStep.value.id === 'review') {
      if (reviewSubView.value === 'preview') {
        backToReviewSummary();
        return true;
      }
      if (reviewSubView.value === 'summary') {
        reviewSubView.value = 'delivery';
        stepBannerError.value = null;
        return true;
      }
      if (reviewSubView.value === 'complete') {
        return false;
      }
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
    if (stepId === 'review') {
      reviewSubView.value = 'summary';
    }
    currentStepIndex.value = targetIndex;
    return true;
  }

  onBeforeUnmount(() => {
    categoriesAbort?.abort();
    policyAbort?.abort();
    checkAbort?.abort();
    fileUploadAbort?.abort();
    sellerProfileAbort?.abort();
    submitAbort?.abort();
    editLoadAbort?.abort();
    responseCheckAbort?.abort();
  });

  return {
    mode,
    editSaleId,
    editLoading,
    editLoadError,
    editBlockedReason,
    editAuthError,
    editVersions,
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
    deliveryErrors,
    stepBannerError,
    sellerCustomerPhone,
    sellerDisplayName,
    sellerProfileLoading,
    sellerProfileError,
    certificationSubView,
    reviewSubView,
    checkAssessment: activeCheckAssessment,
    checkLoading,
    checkRequestError,
    checkInvalidatedNotice,
    isCheckStale,
    canProceedCertificationStep,
    stepReadinessList,
    missingSteps,
    canSubmitRegistration,
    submitting,
    submitError,
    savedSale,
    responseCheckLoading,
    responseCheckMatches,
    responseCheckError,
    loadCategories,
    loadSellerProfile,
    initializeEditMode,
    reloadEditSale,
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
    updateDeliveryFeeType,
    updateDeliveryField,
    openDeliveryStep,
    openReviewSummary,
    openReviewPreview,
    backToReviewSummary,
    submitRegistration,
    checkMySalesAfterUncertainResponse,
    validateCurrentStep,
    goNext,
    goPrevious,
    goToStep,
  };
}
