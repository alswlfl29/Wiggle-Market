export interface CategoryChild {
  id: string;
  code: string;
  name: string;
  display_order: number;
}

export interface CategoryGroup {
  id: string;
  code: string;
  name: string;
  display_order: number;
  children: CategoryChild[];
}

export interface CategoryListData {
  items: CategoryGroup[];
}

export type FieldValueType = 'TEXT' | 'NUMBER' | 'DATE' | 'MONTH' | 'SELECT';
export type DatePrecision = 'DAY' | 'MONTH';

export interface FieldValidationRule {
  max_length?: number;
  min?: number;
  max?: number;
  options?: string[];
  date_precision?: DatePrecision;
}

export interface FieldDefinition {
  field_key: string;
  label: string;
  value_type: FieldValueType;
  required: boolean;
  source_field: string | null;
  validation: FieldValidationRule;
  display_order: number;
}

export interface CertificationTypePolicy {
  certification_type: string;
  number_required: boolean;
  lookup_supported: boolean;
  allow_cert_empty: boolean;
  allow_unsupported: boolean;
  match_required: boolean;
  guidance: string;
}

export interface PolicyCategory {
  id: string;
  code: string;
  name: string;
  parent_id: string | null;
}

export interface RegistrationPolicy {
  category: PolicyCategory;
  product_fields: FieldDefinition[];
  notice_group_code: string | null;
  notice_fields: FieldDefinition[];
  certification_types: CertificationTypePolicy[];
  policy_ready: boolean;
}

export type RegistrationStepId =
  | 'category'
  | 'basic'
  | 'images'
  | 'description'
  | 'details'
  | 'certification'
  | 'notice'
  | 'review';

export interface RegistrationStepMeta {
  stepNumber: number;
  id: RegistrationStepId;
  topTitle: string;
  progressLabel: string;
  nextButtonLabel: string;
}

export const REGISTRATION_STEPS: readonly RegistrationStepMeta[] = [
  {
    stepNumber: 1,
    id: 'category',
    topTitle: '카테고리 선택',
    progressLabel: '1 단계 카테고리',
    nextButtonLabel: '다음 · 기본 판매정보',
  },
  {
    stepNumber: 2,
    id: 'basic',
    topTitle: '기본 판매정보',
    progressLabel: '2 단계 상품명·가격·판매기간·재고',
    nextButtonLabel: '다음 · 상품 이미지',
  },
  {
    stepNumber: 3,
    id: 'images',
    topTitle: '상품 이미지',
    progressLabel: '3 단계 대표·추가 이미지',
    nextButtonLabel: '다음 · 상세설명',
  },
  {
    stepNumber: 4,
    id: 'description',
    topTitle: '상세설명 작성',
    progressLabel: '4 단계 상품 상세설명',
    nextButtonLabel: '다음 · 상품 주요정보',
  },
  {
    stepNumber: 5,
    id: 'details',
    topTitle: '상품 주요정보',
    progressLabel: '5 단계 모델·제조사·상품 속성',
    nextButtonLabel: '다음 · 인증정보',
  },
  {
    stepNumber: 6,
    id: 'certification',
    topTitle: '인증정보 입력',
    progressLabel: '6 단계 인증·리콜 확인',
    nextButtonLabel: '다음 · 상품정보제공고시',
  },
  {
    stepNumber: 7,
    id: 'notice',
    topTitle: '상품정보제공고시',
    progressLabel: '7 단계 품목별 상품정보제공고시',
    nextButtonLabel: '다음 · 연락처·배송비',
  },
  {
    stepNumber: 8,
    id: 'review',
    topTitle: '등록 내용 확인',
    progressLabel: '8 단계 연락처·배송비·최종 확인',
    nextButtonLabel: '등록 준비 확인',
  },
] as const;

export type ProductBaseSourceField =
  | 'model_name'
  | 'derivative_model'
  | 'seller_sku'
  | 'brand'
  | 'manufacturer'
  | 'manufactured_on'
  | 'quality_assurance';

export type SupportedSourceField =
  'name' | ProductBaseSourceField | 'certification_type' | 'certification_number';

export interface BasicSaleDraft {
  name: string;
  unitPrice: string;
  startsAt: string;
  endsAt: string;
  supplyQuantity: string;
  perMemberLimit: string;
}

export interface CertificationDraft {
  certificationType: string;
  certificationNumber: string;
}

export interface ProductRegistrationDraft {
  parentCategoryId: string | null;
  categoryId: string | null;
  basic: BasicSaleDraft;
  productBase: Record<ProductBaseSourceField, string>;
  manufactureDatePrecision: DatePrecision | null;
  attributeValues: Record<string, string>;
  noticeValues: Record<string, string>;
  certification: CertificationDraft;
}

export type FieldErrorsMap = Record<string, string>;

export interface PolicyReconcileSummary {
  removedAttributeKeys: string[];
  removedNoticeKeys: string[];
  resetManufacturedOn: boolean;
  resetCertification: boolean;
}

export function createEmptyProductRegistrationDraft(): ProductRegistrationDraft {
  return {
    parentCategoryId: null,
    categoryId: null,
    basic: {
      name: '',
      unitPrice: '',
      startsAt: '',
      endsAt: '',
      supplyQuantity: '',
      perMemberLimit: '',
    },
    productBase: {
      model_name: '',
      derivative_model: '',
      seller_sku: '',
      brand: '',
      manufacturer: '',
      manufactured_on: '',
      quality_assurance: '',
    },
    manufactureDatePrecision: null,
    attributeValues: {},
    noticeValues: {},
    certification: {
      certificationType: '',
      certificationNumber: '',
    },
  };
}
