import type {
  BasicSaleDraft,
  DatePrecision,
  FieldDefinition,
  FieldErrorsMap,
  PolicyReconcileSummary,
  ProductBaseSourceField,
  ProductRegistrationDraft,
  RegistrationPolicy,
} from '../types';

export const PRODUCT_NAME_MAX_LENGTH = 100;
export const UNIT_PRICE_MIN = 0;
export const UNIT_PRICE_MAX = 10_000_000;
export const SUPPLY_QUANTITY_MIN = 1;
export const SUPPLY_QUANTITY_MAX = 10_000;
export const PER_MEMBER_LIMIT_MIN = 1;
export const PER_MEMBER_LIMIT_MAX = 100;

const INTEGER_PATTERN = /^-?\d+$/;
const NUMBER_PATTERN = /^-?\d+(?:\.\d+)?$/;
const ISO_DAY_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/;
const ISO_MONTH_PATTERN = /^(\d{4})-(\d{2})$/;

const PRODUCT_BASE_SOURCE_FIELDS: ReadonlySet<string> = new Set<ProductBaseSourceField>([
  'model_name',
  'derivative_model',
  'seller_sku',
  'brand',
  'manufacturer',
  'manufactured_on',
  'quality_assurance',
]);

export function getCodePointLength(value: string): number {
  return [...value].length;
}

export function isProductBaseSourceField(field: string): field is ProductBaseSourceField {
  return PRODUCT_BASE_SOURCE_FIELDS.has(field);
}

export function isValidIsoDay(rawValue: string): boolean {
  const trimmed = rawValue.trim();
  const match = ISO_DAY_PATTERN.exec(trimmed);
  if (!match) {
    return false;
  }
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  if (month < 1 || month > 12 || day < 1 || day > 31) {
    return false;
  }
  const date = new Date(Date.UTC(year, month - 1, day));
  return (
    date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day
  );
}

export function isValidIsoMonth(rawValue: string): boolean {
  const trimmed = rawValue.trim();
  const match = ISO_MONTH_PATTERN.exec(trimmed);
  if (!match) {
    return false;
  }
  const year = Number(match[1]);
  const month = Number(match[2]);
  return year >= 1900 && year <= 9999 && month >= 1 && month <= 12;
}

export function resolveFieldDatePrecision(field: FieldDefinition): DatePrecision | null {
  if (field.validation.date_precision === 'DAY' || field.validation.date_precision === 'MONTH') {
    return field.validation.date_precision;
  }
  if (field.value_type === 'DATE') {
    return 'DAY';
  }
  if (field.value_type === 'MONTH') {
    return 'MONTH';
  }
  return null;
}

export function getPolicyReadiness(policy: RegistrationPolicy | null): {
  ready: boolean;
  reason: string | null;
} {
  if (!policy) {
    return {
      ready: false,
      reason: '품목을 선택해 등록 정책을 먼저 확인해 주세요.',
    };
  }
  if (!policy.policy_ready) {
    return {
      ready: false,
      reason: '등록 정책이 아직 준비되지 않은 품목이에요. 정책이 검증된 품목을 선택해 주세요.',
    };
  }
  if (policy.product_fields.length === 0) {
    return {
      ready: false,
      reason: '품목 주요정보 정의가 누락되어 등록을 진행할 수 없어요.',
    };
  }
  if (!policy.notice_group_code || policy.notice_fields.length === 0) {
    return {
      ready: false,
      reason: '품목 상품정보제공고시 정의가 누락되어 등록을 진행할 수 없어요.',
    };
  }
  if (policy.certification_types.length === 0) {
    return {
      ready: false,
      reason: '품목 인증 정책 정의가 누락되어 등록을 진행할 수 없어요.',
    };
  }
  return { ready: true, reason: null };
}

function parseStrictInteger(raw: string): number | null {
  const trimmed = raw.trim();
  if (!trimmed || !INTEGER_PATTERN.test(trimmed)) {
    return null;
  }
  const parsed = Number(trimmed);
  return Number.isSafeInteger(parsed) ? parsed : null;
}

function parseDateTimeLocal(raw: string): Date | null {
  const trimmed = raw.trim();
  if (!trimmed) {
    return null;
  }
  const parsed = new Date(trimmed);
  return Number.isNaN(parsed.getTime()) ? null : parsed;
}

export function validateBasicSale(basic: BasicSaleDraft, now: Date = new Date()): FieldErrorsMap {
  const errors: FieldErrorsMap = {};

  const trimmedName = basic.name.trim();
  if (!trimmedName) {
    errors.name = '상품명을 입력해 주세요.';
  } else if (getCodePointLength(trimmedName) > PRODUCT_NAME_MAX_LENGTH) {
    errors.name = `상품명은 최대 ${PRODUCT_NAME_MAX_LENGTH}자까지 입력할 수 있어요.`;
  }

  const trimmedPrice = basic.unitPrice.trim();
  if (!trimmedPrice) {
    errors.unitPrice = '판매가를 입력해 주세요.';
  } else {
    const unitPrice = parseStrictInteger(trimmedPrice);
    if (unitPrice === null) {
      errors.unitPrice = '판매가는 정수로 입력해 주세요.';
    } else if (unitPrice < UNIT_PRICE_MIN || unitPrice > UNIT_PRICE_MAX) {
      errors.unitPrice = `판매가는 ${UNIT_PRICE_MIN.toLocaleString('ko-KR')}원 이상 ${UNIT_PRICE_MAX.toLocaleString('ko-KR')}원 이하로 입력해 주세요.`;
    }
  }

  const startsAtDate = parseDateTimeLocal(basic.startsAt);
  if (!basic.startsAt.trim()) {
    errors.startsAt = '판매 시작일시를 선택해 주세요.';
  } else if (!startsAtDate) {
    errors.startsAt = '올바른 판매 시작일시를 입력해 주세요.';
  } else if (startsAtDate.getTime() <= now.getTime()) {
    errors.startsAt = '판매 시작일시는 현재 시각 이후로 선택해 주세요.';
  }

  const endsAtDate = parseDateTimeLocal(basic.endsAt);
  if (!basic.endsAt.trim()) {
    errors.endsAt = '판매 종료일시를 선택해 주세요.';
  } else if (!endsAtDate) {
    errors.endsAt = '올바른 판매 종료일시를 입력해 주세요.';
  } else if (startsAtDate && endsAtDate.getTime() <= startsAtDate.getTime()) {
    errors.endsAt = '판매 종료일시는 판매 시작일시보다 이후여야 해요.';
  }

  let parsedSupply: number | null = null;
  const trimmedSupply = basic.supplyQuantity.trim();
  if (!trimmedSupply) {
    errors.supplyQuantity = '재고수량을 입력해 주세요.';
  } else {
    parsedSupply = parseStrictInteger(trimmedSupply);
    if (parsedSupply === null) {
      errors.supplyQuantity = '재고수량은 정수로 입력해 주세요.';
    } else if (parsedSupply < SUPPLY_QUANTITY_MIN || parsedSupply > SUPPLY_QUANTITY_MAX) {
      errors.supplyQuantity = `재고수량은 ${SUPPLY_QUANTITY_MIN}개 이상 ${SUPPLY_QUANTITY_MAX.toLocaleString('ko-KR')}개 이하로 입력해 주세요.`;
    }
  }

  const trimmedLimit = basic.perMemberLimit.trim();
  if (!trimmedLimit) {
    errors.perMemberLimit = '회원별 누적 구매 한도를 입력해 주세요.';
  } else {
    const parsedLimit = parseStrictInteger(trimmedLimit);
    if (parsedLimit === null) {
      errors.perMemberLimit = '회원별 누적 구매 한도는 정수로 입력해 주세요.';
    } else if (parsedLimit < PER_MEMBER_LIMIT_MIN || parsedLimit > PER_MEMBER_LIMIT_MAX) {
      errors.perMemberLimit = `회원별 누적 구매 한도는 ${PER_MEMBER_LIMIT_MIN}개 이상 ${PER_MEMBER_LIMIT_MAX}개 이하로 입력해 주세요.`;
    } else if (
      parsedSupply !== null &&
      parsedSupply >= SUPPLY_QUANTITY_MIN &&
      parsedLimit > parsedSupply
    ) {
      errors.perMemberLimit = '회원별 누적 구매 한도는 재고수량 이하로 입력해 주세요.';
    }
  }

  return errors;
}

export function getPolicyFieldValue(
  draft: ProductRegistrationDraft,
  field: FieldDefinition,
  section: 'product' | 'notice',
): string {
  if (field.source_field) {
    if (field.source_field === 'name') {
      return draft.basic.name;
    }
    if (field.source_field === 'certification_type') {
      return draft.certification.certificationType;
    }
    if (field.source_field === 'certification_number') {
      return draft.certification.certificationNumber;
    }
    if (isProductBaseSourceField(field.source_field)) {
      return draft.productBase[field.source_field];
    }
  }

  const bucket = section === 'product' ? draft.attributeValues : draft.noticeValues;
  return bucket[field.field_key] ?? '';
}

export function setPolicyFieldValue(
  draft: ProductRegistrationDraft,
  field: FieldDefinition,
  section: 'product' | 'notice',
  value: string,
): void {
  if (field.source_field) {
    if (field.source_field === 'name') {
      draft.basic.name = value;
      return;
    }
    if (field.source_field === 'certification_type') {
      draft.certification.certificationType = value;
      return;
    }
    if (field.source_field === 'certification_number') {
      draft.certification.certificationNumber = value;
      return;
    }
    if (isProductBaseSourceField(field.source_field)) {
      draft.productBase[field.source_field] = value;
      if (field.source_field === 'manufactured_on') {
        draft.manufactureDatePrecision = value.trim() ? resolveFieldDatePrecision(field) : null;
      }
      return;
    }
  }

  const bucket = section === 'product' ? draft.attributeValues : draft.noticeValues;
  bucket[field.field_key] = value;
}

export function validatePolicyFieldValue(field: FieldDefinition, rawValue: string): string | null {
  const trimmed = rawValue.trim();
  if (!trimmed) {
    if (field.required) {
      return field.value_type === 'SELECT'
        ? `${field.label} 항목을 선택해 주세요.`
        : `${field.label} 항목을 입력해 주세요.`;
    }
    return null;
  }

  switch (field.value_type) {
    case 'TEXT': {
      const maxLength = field.validation.max_length;
      if (typeof maxLength === 'number' && getCodePointLength(trimmed) > maxLength) {
        return `${field.label} 항목은 최대 ${maxLength}자까지 입력할 수 있어요.`;
      }
      return null;
    }
    case 'NUMBER': {
      if (!NUMBER_PATTERN.test(trimmed)) {
        return `${field.label} 항목은 숫자로 입력해 주세요.`;
      }
      const numeric = Number(trimmed);
      if (!Number.isFinite(numeric)) {
        return `${field.label} 항목은 올바른 숫자로 입력해 주세요.`;
      }
      if (typeof field.validation.min === 'number' && numeric < field.validation.min) {
        return `${field.label} 항목은 ${field.validation.min} 이상으로 입력해 주세요.`;
      }
      if (typeof field.validation.max === 'number' && numeric > field.validation.max) {
        return `${field.label} 항목은 ${field.validation.max} 이하로 입력해 주세요.`;
      }
      return null;
    }
    case 'SELECT': {
      const options = Array.isArray(field.validation.options) ? field.validation.options : [];
      if (!options.includes(trimmed)) {
        return `${field.label} 항목의 허용된 선택지를 골라 주세요.`;
      }
      return null;
    }
    case 'DATE': {
      if (!isValidIsoDay(trimmed)) {
        return `${field.label} 항목은 YYYY-MM-DD 형식의 올바른 날짜로 입력해 주세요.`;
      }
      return null;
    }
    case 'MONTH': {
      if (!isValidIsoMonth(trimmed)) {
        return `${field.label} 항목은 YYYY-MM 형식의 올바른 연월로 입력해 주세요.`;
      }
      return null;
    }
  }
}

export function validatePolicySection(
  draft: ProductRegistrationDraft,
  policy: RegistrationPolicy | null,
  section: 'product' | 'notice',
): FieldErrorsMap {
  const readiness = getPolicyReadiness(policy);
  if (!readiness.ready || !policy) {
    return {
      _policy: readiness.reason ?? '등록 정책을 확인할 수 없어요.',
    };
  }

  const fields = section === 'product' ? policy.product_fields : policy.notice_fields;
  const errors: FieldErrorsMap = {};

  for (const field of fields) {
    const value = getPolicyFieldValue(draft, field, section);
    const error = validatePolicyFieldValue(field, value);
    if (error) {
      errors[field.field_key] = error;
    }
  }

  return errors;
}

export function reconcileDraftForPolicy(
  draft: ProductRegistrationDraft,
  policy: RegistrationPolicy | null,
): PolicyReconcileSummary {
  const removedAttributeKeys: string[] = [];
  const removedNoticeKeys: string[] = [];
  let resetManufacturedOn = false;
  let resetCertification = false;

  if (!policy || !policy.policy_ready) {
    for (const key of Object.keys(draft.attributeValues)) {
      if (draft.attributeValues[key]?.trim()) {
        removedAttributeKeys.push(key);
      }
      delete draft.attributeValues[key];
    }
    for (const key of Object.keys(draft.noticeValues)) {
      if (draft.noticeValues[key]?.trim()) {
        removedNoticeKeys.push(key);
      }
      delete draft.noticeValues[key];
    }
    if (draft.productBase.manufactured_on.trim()) {
      draft.productBase.manufactured_on = '';
      resetManufacturedOn = true;
    }
    draft.manufactureDatePrecision = null;
    if (draft.certification.certificationType || draft.certification.certificationNumber) {
      draft.certification.certificationType = '';
      draft.certification.certificationNumber = '';
      resetCertification = true;
    }
    return {
      removedAttributeKeys,
      removedNoticeKeys,
      resetManufacturedOn,
      resetCertification,
    };
  }

  const productJsonFields = new Map<string, FieldDefinition>();
  const noticeJsonFields = new Map<string, FieldDefinition>();
  const allowedSourceFields = new Set<string>();
  let manufacturedField: FieldDefinition | null = null;

  for (const field of policy.product_fields) {
    if (field.source_field) {
      allowedSourceFields.add(field.source_field);
      if (field.source_field === 'manufactured_on') {
        manufacturedField = field;
      }
    } else {
      productJsonFields.set(field.field_key, field);
    }
  }

  for (const field of policy.notice_fields) {
    if (field.source_field) {
      allowedSourceFields.add(field.source_field);
      if (field.source_field === 'manufactured_on' && !manufacturedField) {
        manufacturedField = field;
      }
    } else {
      noticeJsonFields.set(field.field_key, field);
    }
  }

  for (const key of Object.keys(draft.attributeValues)) {
    const nextField = productJsonFields.get(key);
    const currentValue = draft.attributeValues[key] ?? '';
    if (
      !nextField ||
      (currentValue.trim() && validatePolicyFieldValue(nextField, currentValue) !== null)
    ) {
      if (currentValue.trim()) {
        removedAttributeKeys.push(key);
      }
      delete draft.attributeValues[key];
    }
  }

  for (const key of Object.keys(draft.noticeValues)) {
    const nextField = noticeJsonFields.get(key);
    const currentValue = draft.noticeValues[key] ?? '';
    if (
      !nextField ||
      (currentValue.trim() && validatePolicyFieldValue(nextField, currentValue) !== null)
    ) {
      if (currentValue.trim()) {
        removedNoticeKeys.push(key);
      }
      delete draft.noticeValues[key];
    }
  }

  const expectedPrecision = manufacturedField ? resolveFieldDatePrecision(manufacturedField) : null;
  if (draft.productBase.manufactured_on.trim()) {
    const matchesPrecision =
      expectedPrecision === 'DAY'
        ? isValidIsoDay(draft.productBase.manufactured_on)
        : expectedPrecision === 'MONTH'
          ? isValidIsoMonth(draft.productBase.manufactured_on)
          : false;
    if (!matchesPrecision) {
      draft.productBase.manufactured_on = '';
      draft.manufactureDatePrecision = null;
      resetManufacturedOn = true;
    } else {
      draft.manufactureDatePrecision = expectedPrecision;
    }
  } else {
    draft.manufactureDatePrecision = null;
  }

  for (const sourceField of PRODUCT_BASE_SOURCE_FIELDS) {
    if (sourceField === 'manufactured_on') {
      continue;
    }
    if (!allowedSourceFields.has(sourceField)) {
      draft.productBase[sourceField as ProductBaseSourceField] = '';
    }
  }

  const allowedCertTypes = new Set(
    policy.certification_types.map((item) => item.certification_type),
  );
  if (
    draft.certification.certificationType &&
    !allowedCertTypes.has(draft.certification.certificationType)
  ) {
    draft.certification.certificationType = '';
    draft.certification.certificationNumber = '';
    resetCertification = true;
  }

  return {
    removedAttributeKeys,
    removedNoticeKeys,
    resetManufacturedOn,
    resetCertification,
  };
}

export function getSourceFieldReuseHint(sourceField: string | null): string | null {
  switch (sourceField) {
    case 'name':
      return '2단계 기본 판매정보의 상품명을 불러왔어요.';
    case 'model_name':
    case 'derivative_model':
    case 'seller_sku':
    case 'brand':
    case 'manufacturer':
    case 'manufactured_on':
      return '5단계 상품 주요정보와 자동으로 연동돼요.';
    case 'certification_type':
    case 'certification_number':
      return '6단계 인증정보와 자동으로 연동돼요.';
    case 'quality_assurance':
      return '상품 기본 품질보증 안내로 저장돼요.';
    default:
      return null;
  }
}
