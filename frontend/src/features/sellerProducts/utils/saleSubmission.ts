import { isApiError, type ApiFieldError } from '../../../types/apiError';
import type { CachedSellerSaleMeta } from '../state/sellerSaleEditCache';
import {
  REGISTRATION_STEPS,
  type CategoryGroup,
  type DeliveryDraft,
  type FieldDefinition,
  type FieldErrorsMap,
  type ProductCheckAssessment,
  type ProductRegistrationDraft,
  type ProductSaleRegisterRequest,
  type ProductSaleReplaceRequest,
  type RegistrationFormMode,
  type RegistrationPolicy,
  type RegistrationStepId,
  type SellerSaleEditSource,
  type StepReadinessItem,
  type SubmitErrorState,
} from '../types';
import { formatCertificationTypeLabel, validateCertificationInputs } from './certificationCheck';
import {
  createEmptyDescriptionDoc,
  inspectDescriptionDoc,
  sanitizeDescriptionDoc,
  validateDescriptionDoc,
  validateGalleryImages,
} from './descriptionDoc';
import {
  getCodePointLength,
  getPolicyReadiness,
  validateBasicSale,
  validatePolicySection,
} from './fieldValidation';

export const DELIVERY_FEE_MIN = 0;
export const DELIVERY_FEE_MAX = 10_000_000;
export const DISPATCH_NOTICE_MAX_LENGTH = 1_000;

const INTEGER_PATTERN = /^\d+$/;

function parseNonNegativeInteger(raw: string): number | null {
  const trimmed = raw.trim();
  if (!trimmed || !INTEGER_PATTERN.test(trimmed)) {
    return null;
  }
  const parsed = Number(trimmed);
  return Number.isSafeInteger(parsed) ? parsed : null;
}

export function resolveEffectiveDeliveryFee(delivery: DeliveryDraft): number | null {
  if (delivery.deliveryFeeType === 'FREE') {
    return 0;
  }
  return parseNonNegativeInteger(delivery.deliveryFee);
}

export function validateDeliveryDraft(delivery: DeliveryDraft): FieldErrorsMap {
  const errors: FieldErrorsMap = {};

  if (delivery.deliveryFeeType === 'PAID') {
    const trimmedFee = delivery.deliveryFee.trim();
    if (!trimmedFee) {
      errors.deliveryFee = '배송비를 입력하거나 무료배송을 선택해 주세요.';
    } else {
      const parsed = parseNonNegativeInteger(trimmedFee);
      if (parsed === null) {
        errors.deliveryFee = '배송비는 0 이상의 정수로 입력해 주세요.';
      } else if (parsed <= 0) {
        errors.deliveryFee = '유료배송은 1원 이상 입력하거나 무료배송을 선택해 주세요.';
      } else if (parsed > DELIVERY_FEE_MAX) {
        errors.deliveryFee = `배송비는 ${DELIVERY_FEE_MAX.toLocaleString('ko-KR')}원 이하로 입력해 주세요.`;
      }
    }
  }

  const trimmedNotice = delivery.dispatchNotice.trim();
  if (!trimmedNotice) {
    errors.dispatchNotice = '출고 예정 안내를 입력해 주세요.';
  } else if (getCodePointLength(trimmedNotice) > DISPATCH_NOTICE_MAX_LENGTH) {
    errors.dispatchNotice = `출고 예정 안내는 최대 ${DISPATCH_NOTICE_MAX_LENGTH.toLocaleString('ko-KR')}자까지 입력할 수 있어요.`;
  }

  return errors;
}

export function formatIsoToDateTimeLocal(iso: string | null | undefined): string {
  if (!iso) {
    return '';
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return '';
  }
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  const hours = String(date.getHours()).padStart(2, '0');
  const minutes = String(date.getMinutes()).padStart(2, '0');
  return `${year}-${month}-${day}T${hours}:${minutes}`;
}

export function formatDateTimeLocalToIso(raw: string): string {
  const trimmed = raw.trim();
  const parsed = new Date(trimmed);
  if (Number.isNaN(parsed.getTime())) {
    return trimmed;
  }
  return parsed.toISOString();
}

export function formatSaleDateTimeDisplay(raw: string | null | undefined): string {
  if (!raw || !raw.trim()) {
    return '미입력';
  }
  const date = new Date(raw.trim());
  if (Number.isNaN(date.getTime())) {
    return raw.trim();
  }
  const month = date.getMonth() + 1;
  const day = date.getDate();
  const hours = String(date.getHours()).padStart(2, '0');
  const minutes = String(date.getMinutes()).padStart(2, '0');
  return `${month}월 ${day}일 ${hours}:${minutes}`;
}

export function formatSalePeriodShort(
  startsAt: string | null | undefined,
  endsAt: string | null | undefined,
): string {
  if (!startsAt || !endsAt) {
    return '판매기간 미입력';
  }
  const start = new Date(startsAt);
  const end = new Date(endsAt);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    return `${startsAt} ~ ${endsAt}`;
  }
  const sm = String(start.getMonth() + 1).padStart(2, '0');
  const sd = String(start.getDate()).padStart(2, '0');
  const sh = String(start.getHours()).padStart(2, '0');
  const smin = String(start.getMinutes()).padStart(2, '0');
  const em = String(end.getMonth() + 1).padStart(2, '0');
  const ed = String(end.getDate()).padStart(2, '0');
  const eh = String(end.getHours()).padStart(2, '0');
  const emin = String(end.getMinutes()).padStart(2, '0');

  if (sm === em && sd === ed && start.getFullYear() === end.getFullYear()) {
    return `${sm}.${sd} ${sh}:${smin} - ${eh}:${emin}`;
  }
  return `${sm}.${sd} ${sh}:${smin} - ${em}.${ed} ${eh}:${emin}`;
}

function serializeDynamicBucket(
  values: Record<string, string>,
  fields: FieldDefinition[],
): Record<string, string | number> {
  const fieldByKey = new Map(fields.filter((f) => !f.source_field).map((f) => [f.field_key, f]));
  const result: Record<string, string | number> = {};

  for (const [key, rawValue] of Object.entries(values)) {
    const field = fieldByKey.get(key);
    if (!field) {
      continue;
    }
    const trimmed = (rawValue ?? '').trim();
    if (!trimmed) {
      continue;
    }
    if (field.value_type === 'NUMBER') {
      const num = Number(trimmed);
      if (Number.isFinite(num)) {
        result[key] = num;
        continue;
      }
    }
    result[key] = trimmed;
  }

  return result;
}

function trimToNull(value: string | null | undefined): string | null {
  const trimmed = (value ?? '').trim();
  return trimmed.length > 0 ? trimmed : null;
}

export function buildProductSaleRegisterRequest(
  draft: ProductRegistrationDraft,
  policy: RegistrationPolicy | null,
): ProductSaleRegisterRequest {
  const manufacturedDate = trimToNull(draft.productBase.manufactured_on);
  const manufactureDatePrecision = manufacturedDate ? draft.manufactureDatePrecision : null;
  const sanitizedDescription = sanitizeDescriptionDoc(draft.descriptionDoc).doc;
  const deliveryFee = resolveEffectiveDeliveryFee(draft.delivery) ?? 0;

  return {
    product: {
      category_id: (draft.categoryId ?? '').trim(),
      name: draft.basic.name.trim(),
      model_name: trimToNull(draft.productBase.model_name),
      derivative_model: trimToNull(draft.productBase.derivative_model),
      seller_sku: trimToNull(draft.productBase.seller_sku),
      brand: trimToNull(draft.productBase.brand),
      manufacturer: trimToNull(draft.productBase.manufacturer),
      manufactured_date: manufacturedDate,
      manufacture_date_precision: manufactureDatePrecision,
      attribute_values: serializeDynamicBucket(draft.attributeValues, policy?.product_fields ?? []),
      notice_values: serializeDynamicBucket(draft.noticeValues, policy?.notice_fields ?? []),
      quality_assurance: draft.productBase.quality_assurance.trim(),
      description_doc: sanitizedDescription,
      certification_type: draft.certification.certificationType.trim(),
      certification_number: trimToNull(draft.certification.certificationNumber),
      gallery_image_ids: draft.galleryImages.map((img) => img.id),
    },
    sale: {
      unit_price: Number(draft.basic.unitPrice.trim()),
      supply_quantity: Number(draft.basic.supplyQuantity.trim()),
      per_member_limit: Number(draft.basic.perMemberLimit.trim()),
      starts_at: formatDateTimeLocalToIso(draft.basic.startsAt),
      ends_at: formatDateTimeLocalToIso(draft.basic.endsAt),
      delivery_fee: deliveryFee,
      dispatch_notice: draft.delivery.dispatchNotice.trim(),
    },
  };
}

export function buildProductSaleReplaceRequest(
  draft: ProductRegistrationDraft,
  policy: RegistrationPolicy | null,
  productVersion: number,
  saleVersion: number,
): ProductSaleReplaceRequest {
  return {
    ...buildProductSaleRegisterRequest(draft, policy),
    product_version: productVersion,
    sale_version: saleVersion,
  };
}

export function validateAllStepsReadiness(options: {
  draft: ProductRegistrationDraft;
  policy: RegistrationPolicy | null;
  selectedCategoryLabel: string | null;
  checkAssessment: ProductCheckAssessment | null;
  isEditMode: boolean;
  editCertUntouched: boolean;
  now?: Date;
}): StepReadinessItem[] {
  const {
    draft,
    policy,
    selectedCategoryLabel,
    checkAssessment,
    isEditMode,
    editCertUntouched,
    now = new Date(),
  } = options;

  const readiness = getPolicyReadiness(policy);
  const basicErrors = validateBasicSale(draft.basic, now);
  const galleryError = validateGalleryImages(draft.galleryImages);
  const descriptionValidation = validateDescriptionDoc(draft.descriptionDoc);
  const descriptionStats = inspectDescriptionDoc(draft.descriptionDoc);
  const productErrors = validatePolicySection(draft, policy, 'product');
  const certInputErrors = validateCertificationInputs(draft, policy);
  const noticeErrors = validatePolicySection(draft, policy, 'notice');
  const deliveryErrors = validateDeliveryDraft(draft.delivery);

  const hasValidCheck = checkAssessment !== null && checkAssessment.registration_allowed === true;
  const certComplete =
    Object.keys(certInputErrors).length === 0 &&
    (hasValidCheck || (isEditMode && editCertUntouched));

  let certError: string | null = null;
  if (Object.keys(certInputErrors).length > 0) {
    certError = Object.values(certInputErrors)[0] ?? '인증정보를 확인해 주세요.';
  } else if (!certComplete) {
    certError = '현재 입력으로 공식 인증·리콜 사전 검사를 통과해야 등록할 수 있어요.';
  }

  const effectiveDeliveryFee = resolveEffectiveDeliveryFee(draft.delivery);
  const deliverySummary =
    draft.delivery.deliveryFeeType === 'FREE'
      ? '무료배송 (0원 · 주문당 1회)'
      : effectiveDeliveryFee !== null
        ? `${effectiveDeliveryFee.toLocaleString('ko-KR')}원 (주문당 1회)`
        : '배송비 미입력';

  return [
    {
      stepId: 'category',
      stepNumber: 1,
      label: '카테고리 선택',
      complete: readiness.ready && Boolean(draft.categoryId),
      summary: selectedCategoryLabel || '미선택',
      errorMessage: readiness.ready ? null : readiness.reason,
    },
    {
      stepId: 'basic',
      stepNumber: 2,
      label: '기본 판매정보',
      complete: Object.keys(basicErrors).length === 0,
      summary: draft.basic.name.trim()
        ? `${draft.basic.name.trim()} · 재고 ${draft.basic.supplyQuantity || '-'}개`
        : '상품명·가격·판매기간 미입력',
      errorMessage: Object.values(basicErrors)[0] ?? null,
    },
    {
      stepId: 'images',
      stepNumber: 3,
      label: '상품 이미지',
      complete: galleryError === null,
      summary:
        draft.galleryImages.length > 0
          ? `대표·추가 이미지 ${draft.galleryImages.length}장`
          : '이미지 미등록',
      errorMessage: galleryError,
    },
    {
      stepId: 'description',
      stepNumber: 4,
      label: '상세설명 작성',
      complete: descriptionValidation.valid,
      summary: descriptionValidation.valid
        ? `상세설명 입력 완료 (본문 이미지 ${descriptionStats.imageNodeCount}개)`
        : '상세설명 확인 필요',
      errorMessage: descriptionValidation.error,
    },
    {
      stepId: 'details',
      stepNumber: 5,
      label: '상품 주요정보',
      complete: Object.keys(productErrors).length === 0,
      summary: draft.productBase.model_name.trim()
        ? `모델명 ${draft.productBase.model_name.trim()}`
        : '주요정보 확인',
      errorMessage: Object.values(productErrors)[0] ?? null,
    },
    {
      stepId: 'certification',
      stepNumber: 6,
      label: '인증·리콜 확인',
      complete: certComplete,
      summary: certComplete
        ? `${formatCertificationTypeLabel(draft.certification.certificationType)}${
            hasValidCheck ? ' · 사전 검사 통과' : ' · 기존 인증 유지(제출 시 서버 재검사)'
          }`
        : '공식 인증·리콜 조회 필요',
      errorMessage: certError,
    },
    {
      stepId: 'notice',
      stepNumber: 7,
      label: '상품정보제공고시',
      complete: Object.keys(noticeErrors).length === 0,
      summary:
        Object.keys(noticeErrors).length === 0 ? '품목별 고시 입력 완료' : '필수 고시 항목 누락',
      errorMessage: Object.values(noticeErrors)[0] ?? null,
    },
    {
      stepId: 'review',
      stepNumber: 8,
      label: '고객센터·배송비·출고안내',
      complete: Object.keys(deliveryErrors).length === 0,
      summary: deliverySummary,
      errorMessage: Object.values(deliveryErrors)[0] ?? null,
    },
  ];
}

export function applySaleDetailToDraft(options: {
  draft: ProductRegistrationDraft;
  detail: SellerSaleEditSource;
  cached: CachedSellerSaleMeta | null;
  categories: CategoryGroup[];
}): void {
  const { draft, detail, cached, categories } = options;
  const product = detail.product;

  let parentCategoryId: string | null = null;
  for (const group of categories) {
    if (group.children.some((child) => child.id === detail.category_id)) {
      parentCategoryId = group.id;
      break;
    }
  }

  draft.parentCategoryId = parentCategoryId;
  draft.categoryId = detail.category_id;

  const supplyQuantity =
    detail.supply_quantity ?? cached?.supplyQuantity ?? detail.remaining_quantity;
  draft.basic.name = product.name || detail.title || '';
  draft.basic.unitPrice = String(detail.unit_price);
  draft.basic.startsAt = formatIsoToDateTimeLocal(detail.starts_at);
  draft.basic.endsAt = formatIsoToDateTimeLocal(detail.ends_at);
  draft.basic.supplyQuantity = String(supplyQuantity);
  draft.basic.perMemberLimit = String(detail.per_member_limit);

  draft.galleryImages = (product.gallery ?? []).map((img) => ({
    id: img.id,
    purpose: 'PRODUCT_GALLERY',
    mime_type: img.mime_type,
    byte_size: img.byte_size,
    content_url: img.content_url,
    created_at: img.created_at,
  }));

  draft.descriptionDoc = product.description_doc
    ? sanitizeDescriptionDoc(product.description_doc).doc
    : createEmptyDescriptionDoc();
  draft.bodyImageIds = [];

  draft.productBase.model_name = product.model_name ?? '';
  draft.productBase.derivative_model = product.derivative_model ?? cached?.derivativeModel ?? '';
  draft.productBase.seller_sku = product.seller_sku ?? '';
  draft.productBase.brand = product.brand ?? '';
  draft.productBase.manufacturer = product.manufacturer ?? '';
  draft.productBase.manufactured_on = product.manufactured_date ?? '';
  draft.productBase.quality_assurance = product.quality_assurance ?? '';
  draft.manufactureDatePrecision = product.manufacture_date_precision ?? null;

  draft.attributeValues = {};
  if (product.attribute_values) {
    for (const [key, value] of Object.entries(product.attribute_values)) {
      if (value !== null && value !== undefined) {
        draft.attributeValues[key] = String(value);
      }
    }
  }

  draft.noticeValues = {};
  if (product.notice_values) {
    for (const [key, value] of Object.entries(product.notice_values)) {
      if (value !== null && value !== undefined) {
        draft.noticeValues[key] = String(value);
      }
    }
  }

  draft.certification.certificationType = product.certification_type ?? '';
  draft.certification.certificationNumber = product.certification_number ?? '';

  draft.delivery.deliveryFeeType = detail.delivery_fee === 0 ? 'FREE' : 'PAID';
  draft.delivery.deliveryFee = detail.delivery_fee === 0 ? '0' : String(detail.delivery_fee);
  draft.delivery.dispatchNotice = detail.dispatch_notice ?? '';
}

export interface MappedServerFieldErrors {
  basic: FieldErrorsMap;
  product: FieldErrorsMap;
  certification: FieldErrorsMap;
  notice: FieldErrorsMap;
  delivery: FieldErrorsMap;
  images: string | null;
  description: string | null;
  firstTargetStepId: RegistrationStepId | null;
}

export function mapServerFieldErrors(
  fields: readonly ApiFieldError[] | undefined,
  policy: RegistrationPolicy | null,
): MappedServerFieldErrors {
  const result: MappedServerFieldErrors = {
    basic: {},
    product: {},
    certification: {},
    notice: {},
    delivery: {},
    images: null,
    description: null,
    firstTargetStepId: null,
  };

  if (!fields || fields.length === 0) {
    return result;
  }

  const recordStep = (stepId: RegistrationStepId) => {
    if (!result.firstTargetStepId) {
      result.firstTargetStepId = stepId;
    }
  };

  for (const item of fields) {
    const field = item.field ?? '';
    const message = item.message || '입력값을 확인해 주세요.';

    if (field === 'product.category_id') {
      recordStep('category');
    } else if (field === 'product.name') {
      result.basic.name = message;
      recordStep('basic');
    } else if (field === 'sale.unit_price') {
      result.basic.unitPrice = message;
      recordStep('basic');
    } else if (field === 'sale.starts_at') {
      result.basic.startsAt = message;
      recordStep('basic');
    } else if (field === 'sale.ends_at') {
      result.basic.endsAt = message;
      recordStep('basic');
    } else if (field === 'sale.supply_quantity') {
      result.basic.supplyQuantity = message;
      recordStep('basic');
    } else if (field === 'sale.per_member_limit') {
      result.basic.perMemberLimit = message;
      recordStep('basic');
    } else if (field.startsWith('product.gallery_image_ids')) {
      result.images = message;
      recordStep('images');
    } else if (field.startsWith('product.description_doc')) {
      result.description = message;
      recordStep('description');
    } else if (field === 'product.certification_type') {
      result.certification.certificationType = message;
      recordStep('certification');
    } else if (field === 'product.certification_number') {
      result.certification.certificationNumber = message;
      recordStep('certification');
    } else if (field === 'sale.delivery_fee') {
      result.delivery.deliveryFee = message;
      recordStep('review');
    } else if (field === 'sale.dispatch_notice') {
      result.delivery.dispatchNotice = message;
      recordStep('review');
    } else if (field.startsWith('product.attribute_values.')) {
      const key = field.slice('product.attribute_values.'.length);
      if (key) {
        result.product[key] = message;
      }
      recordStep('details');
    } else if (field.startsWith('product.notice_values.')) {
      const key = field.slice('product.notice_values.'.length);
      if (key) {
        result.notice[key] = message;
      }
      recordStep('notice');
    } else if (field === 'product.quality_assurance') {
      const noticeField = policy?.notice_fields.find((f) => f.source_field === 'quality_assurance');
      if (noticeField) {
        result.notice[noticeField.field_key] = message;
        recordStep('notice');
      } else {
        result.product.quality_assurance = message;
        recordStep('details');
      }
    } else if (
      field === 'product.model_name' ||
      field === 'product.derivative_model' ||
      field === 'product.seller_sku' ||
      field === 'product.brand' ||
      field === 'product.manufacturer' ||
      field === 'product.manufactured_date' ||
      field === 'product.manufacture_date_precision'
    ) {
      const source = field.replace('product.', '').replace('manufactured_date', 'manufactured_on');
      const productField = policy?.product_fields.find((f) => f.source_field === source);
      result.product[productField?.field_key ?? source] = message;
      recordStep('details');
    }
  }

  return result;
}

function getStepTitle(stepId: RegistrationStepId | null): string | null {
  if (!stepId) {
    return null;
  }
  const found = REGISTRATION_STEPS.find((step) => step.id === stepId);
  return found ? `${found.stepNumber}단계 ${found.topTitle}` : null;
}

export function classifySubmitError(
  error: unknown,
  mode: RegistrationFormMode,
  mappedFirstStepId: RegistrationStepId | null,
): SubmitErrorState {
  const actionLabel = mode === 'edit' ? '수정' : '등록';

  if (isApiError(error)) {
    const contextBlocking = Array.isArray(error.context?.blocking_codes)
      ? error.context.blocking_codes.map(String)
      : [];

    if (
      error.isNetworkError ||
      error.status === 0 ||
      error.status === 502 ||
      error.status === 504
    ) {
      return {
        code: error.code || 'RESPONSE_UNCERTAIN',
        title: `${actionLabel} 응답을 확인하지 못했어요`,
        message:
          '네트워크 지연이나 연결 끊김으로 결과를 받지 못했어요. 서버에 이미 반영되었을 수 있으니 중복 제출 전에 내 상품 목록에서 먼저 확인해 주세요. 입력 내용은 그대로 유지돼요.',
        targetStepId: null,
        targetStepLabel: null,
        recoveryAction: 'check-my-sales',
        uncertainResponse: true,
        blockingCodes: [],
      };
    }

    if (error.status === 401 || error.code === 'UNAUTHENTICATED') {
      return {
        code: error.code,
        title: '판매업체 로그인이 필요해요',
        message: '로그인 세션이 만료되었어요. 다시 로그인한 뒤 진행해 주세요.',
        targetStepId: null,
        targetStepLabel: null,
        recoveryAction: 'go-login',
        uncertainResponse: false,
        blockingCodes: [],
      };
    }

    if (error.code === 'FILE_ACCESS_DENIED') {
      return {
        code: error.code,
        title: '업로드한 이미지 권한을 확인할 수 없어요',
        message:
          error.message ||
          '본인이 업로드한 상품 이미지와 본문 이미지만 연결할 수 있어요. 이미지를 다시 확인해 주세요.',
        targetStepId: 'images',
        targetStepLabel: getStepTitle('images'),
        recoveryAction: 'edit-step',
        uncertainResponse: false,
        blockingCodes: [],
      };
    }

    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        code: error.code,
        title: `상품 ${actionLabel} 권한이 없어요`,
        message: error.message || '판매업체 계정으로 본인 상품만 처리할 수 있어요.',
        targetStepId: null,
        targetStepLabel: null,
        recoveryAction: 'go-list',
        uncertainResponse: false,
        blockingCodes: [],
      };
    }

    if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
      return {
        code: error.code,
        title: '수정할 판매글을 찾을 수 없어요',
        message:
          error.message ||
          '존재하지 않거나 본인 소유가 아닌 판매글이에요. 내 상품 목록을 확인해 주세요.',
        targetStepId: null,
        targetStepLabel: null,
        recoveryAction: 'go-list',
        uncertainResponse: false,
        blockingCodes: [],
      };
    }

    if (error.code === 'VERSION_CONFLICT') {
      return {
        code: error.code,
        title: '다른 곳에서 먼저 수정되었어요',
        message:
          error.message ||
          '불러온 시점 이후 상품 또는 판매 정보가 변경되어 저장하지 않았어요. 최신 정보를 다시 불러온 뒤 수정해 주세요. 현재 입력은 다시 불러오기 전까지 유지돼요.',
        targetStepId: null,
        targetStepLabel: null,
        recoveryAction: 'reload-edit',
        uncertainResponse: false,
        blockingCodes: [],
      };
    }

    if (error.code === 'SALE_NOT_EDITABLE') {
      return {
        code: error.code,
        title: '이제는 수정할 수 없는 판매글이에요',
        message:
          error.message ||
          '판매가 이미 시작되었거나 주문이 발생한 상품은 수정할 수 없어요. 내 상품 목록에서 상태를 확인해 주세요.',
        targetStepId: null,
        targetStepLabel: null,
        recoveryAction: 'go-list',
        uncertainResponse: false,
        blockingCodes: [],
      };
    }

    if (error.code === 'PRODUCT_CHECK_REJECTED') {
      const startsAtElapsed =
        contextBlocking.includes('SALE_STARTS_AT_ELAPSED') ||
        (error.fields ?? []).some((f) => f.field === 'sale.starts_at');
      if (startsAtElapsed) {
        return {
          code: error.code,
          title: '판매 시작 시각이 경과했어요',
          message:
            error.message ||
            '최종 인증·리콜 검사 중 판매 시작 시각이 지나 저장하지 않았어요. 판매 시작 시각을 다시 설정해 주세요.',
          targetStepId: 'basic',
          targetStepLabel: getStepTitle('basic'),
          recoveryAction: 'edit-step',
          uncertainResponse: false,
          blockingCodes: contextBlocking,
        };
      }
      return {
        code: error.code,
        title: '최종 공식 인증·리콜 검사를 통과하지 못했어요',
        message:
          error.message ||
          '최종 저장 직전 공식 인증·리콜 재검사에서 등록 조건을 충족하지 못했어요. 인증정보와 모델명을 확인해 주세요.',
        targetStepId: 'certification',
        targetStepLabel: getStepTitle('certification'),
        recoveryAction: 'edit-step',
        uncertainResponse: false,
        blockingCodes: contextBlocking,
      };
    }

    if (error.code === 'CATEGORY_POLICY_INVALID') {
      return {
        code: error.code,
        title: '품목 등록 정책을 다시 확인해 주세요',
        message: error.message || '선택한 품목의 등록 정책이 변경되었거나 준비되지 않았어요.',
        targetStepId: 'category',
        targetStepLabel: getStepTitle('category'),
        recoveryAction: 'edit-step',
        uncertainResponse: false,
        blockingCodes: [],
      };
    }

    if (error.status === 400 || error.code === 'INVALID_INPUT') {
      return {
        code: error.code,
        title: '입력 내용을 다시 확인해 주세요',
        message: error.message || '필수 입력이나 형식 오류가 있는 단계를 수정해 주세요.',
        targetStepId: mappedFirstStepId,
        targetStepLabel: getStepTitle(mappedFirstStepId),
        recoveryAction: mappedFirstStepId ? 'edit-step' : 'retry',
        uncertainResponse: false,
        blockingCodes: [],
      };
    }

    if (error.status === 503 || error.code === 'SERVICE_UNAVAILABLE') {
      return {
        code: error.code,
        title: '외부 검사 또는 서버 연결이 일시적으로 불안정해요',
        message:
          error.message ||
          '공식 인증·리콜 조회 또는 서버 응답이 지연되고 있어요. 입력 내용은 유지되니 잠시 후 다시 시도해 주세요.',
        targetStepId: null,
        targetStepLabel: null,
        recoveryAction: 'retry',
        uncertainResponse: false,
        blockingCodes: contextBlocking,
      };
    }

    if (error.status !== null && error.status >= 500) {
      return {
        code: error.code || 'INTERNAL_ERROR',
        title: `${actionLabel} 처리 중 오류가 발생했어요`,
        message:
          error.message ||
          '서버 처리 결과를 확인하지 못했어요. 내 상품 목록에서 반영 여부를 확인하거나 다시 시도해 주세요.',
        targetStepId: null,
        targetStepLabel: null,
        recoveryAction: 'check-my-sales',
        uncertainResponse: true,
        blockingCodes: [],
      };
    }

    return {
      code: error.code,
      title: `상품 ${actionLabel}에 실패했어요`,
      message: error.message || '잠시 후 다시 시도해 주세요.',
      targetStepId: mappedFirstStepId,
      targetStepLabel: getStepTitle(mappedFirstStepId),
      recoveryAction: mappedFirstStepId ? 'edit-step' : 'retry',
      uncertainResponse: false,
      blockingCodes: contextBlocking,
    };
  }

  return {
    code: 'RESPONSE_UNCERTAIN',
    title: `${actionLabel} 응답을 확인하지 못했어요`,
    message:
      '일시적인 오류로 처리 결과를 확인하지 못했어요. 중복 제출 전에 내 상품 목록에서 먼저 확인해 주세요.',
    targetStepId: null,
    targetStepLabel: null,
    recoveryAction: 'check-my-sales',
    uncertainResponse: true,
    blockingCodes: [],
  };
}
