import type { DescriptionDocNode } from '../ticketing/types';

export type SellerFilePurpose = 'PRODUCT_GALLERY' | 'PRODUCT_BODY';

export interface UploadedSellerFile {
  id: string;
  purpose: SellerFilePurpose;
  mime_type: string;
  byte_size: number;
  content_url: string;
  created_at: string;
}

export interface UploadedGalleryImage extends UploadedSellerFile {
  purpose: 'PRODUCT_GALLERY';
  file_name?: string;
}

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

export type DeliveryFeeType = 'PAID' | 'FREE';

export interface DeliveryDraft {
  deliveryFeeType: DeliveryFeeType;
  deliveryFee: string;
  dispatchNotice: string;
}

export interface ProductRegistrationDraft {
  parentCategoryId: string | null;
  categoryId: string | null;
  basic: BasicSaleDraft;
  galleryImages: UploadedGalleryImage[];
  descriptionDoc: DescriptionDocNode;
  bodyImageIds: string[];
  productBase: Record<ProductBaseSourceField, string>;
  manufactureDatePrecision: DatePrecision | null;
  attributeValues: Record<string, string>;
  noticeValues: Record<string, string>;
  certification: CertificationDraft;
  delivery: DeliveryDraft;
}

export type FieldErrorsMap = Record<string, string>;

export interface PolicyReconcileSummary {
  removedAttributeKeys: string[];
  removedNoticeKeys: string[];
  resetManufacturedOn: boolean;
  resetCertification: boolean;
}

export type CheckResultStatus = 'SUCCESS' | 'EMPTY' | 'UNSUPPORTED' | 'ERROR';
export type CheckMatchStatus = 'MATCH' | 'MISMATCH' | 'INDETERMINATE' | 'NOT_APPLICABLE';
export type CheckDifferenceSeverity = 'BLOCKING' | 'MINOR';

export interface ProductCheckQueryCondition {
  key: string;
  value: string;
}

export interface ProductCheckSource {
  provider: string;
  api_id: string;
  endpoint?: string | null;
  display_name: string;
  query_conditions?: ProductCheckQueryCondition[];
  external_result_code?: string | null;
}

export interface CertificationOfficialRecord {
  record_id?: string | null;
  certification_number: string | null;
  first_certification_number?: string | null;
  certification_division?: string | null;
  certification_status_raw?: string | null;
  certification_status?: 'VALID' | 'INVALID' | 'UNKNOWN' | string | null;
  certification_organ?: string | null;
  certified_on?: string | null;
  registered_on?: string | null;
  product_name?: string | null;
  brand_name?: string | null;
  model_name?: string | null;
  derivation_models?: string[];
  category_name?: string | null;
  import_division?: string | null;
  manufacturer?: string | null;
  manufacturer_country?: string | null;
  importer?: string | null;
  image_urls?: string[];
}

export interface DomesticRecallOfficialRecord {
  record_id?: string | null;
  scope?: 'DOMESTIC' | string | null;
  product_name?: string | null;
  brand_name?: string | null;
  model_names?: string[];
  model_name_raw?: string | null;
  certification_numbers?: string[];
  category_name?: string | null;
  recall_type?: string | null;
  recall_means?: string | null;
  company_division?: string | null;
  company_name?: string | null;
  manufacturer?: string | null;
  making_country?: string | null;
  published_on?: string | null;
  hazard_summary?: string | null;
  accident_info?: string | null;
  consumer_action?: string | null;
}

export interface ForeignRecallOfficialRecord {
  record_id?: string | null;
  scope?: 'FOREIGN' | string | null;
  product_name?: string | null;
  brand_name?: string | null;
  model_names?: string[];
  model_name_raw?: string | null;
  manufacturer?: string | null;
  making_country?: string | null;
  recall_type?: string | null;
  recall_means?: string | null;
  published_country?: string | null;
  published_organ?: string | null;
  published_on?: string | null;
  registered_on?: string | null;
  hazard_summary?: string | null;
  accident_info?: string | null;
  consumer_action?: string | null;
  product_description?: string | null;
  reference_url?: string | null;
  image_urls?: string[];
}

export interface CheckDifference {
  field: string;
  severity: CheckDifferenceSeverity | string;
  blocking: boolean;
  seller_value: string | null;
  official_value: string | null;
  reason_code: string;
  message: string;
}

export interface ProductCertificationCheck {
  check_kind: 'CERTIFICATION';
  result_status: CheckResultStatus;
  match_status: CheckMatchStatus;
  checked_at: string | null;
  restriction_found: boolean | null;
  source: ProductCheckSource | null;
  official_records: CertificationOfficialRecord[];
  differences: CheckDifference[];
}

export interface ProductRecallScopeCheck<T> {
  result_status: CheckResultStatus;
  match_status: CheckMatchStatus;
  restriction_found: boolean | null;
  checked_at: string | null;
  source: ProductCheckSource | null;
  official_records: T[];
  differences: CheckDifference[];
}

export interface ProductRecallCheck {
  check_kind: 'RECALL';
  result_status: CheckResultStatus;
  match_status: CheckMatchStatus;
  checked_at: string | null;
  restriction_found: boolean | null;
  domestic: ProductRecallScopeCheck<DomesticRecallOfficialRecord> | null;
  foreign: ProductRecallScopeCheck<ForeignRecallOfficialRecord> | null;
}

export interface ProductCheckRequest {
  category_id: string;
  name: string;
  model_name: string | null;
  derivative_model: string | null;
  manufacturer: string | null;
  certification_type: string;
  certification_number: string | null;
}

export interface ProductCheckInputs {
  category_id: string;
  name: string;
  model_name: string | null;
  derivative_model?: string | null;
  manufacturer: string | null;
  certification_type: string;
  certification_number: string | null;
}

export interface ProductCheckAssessment {
  inputs: ProductCheckInputs;
  checks: Array<ProductCertificationCheck | ProductRecallCheck>;
  registration_allowed: boolean;
  blocking_codes: string[];
  guidance: string[];
}

export type CertificationStepSubView = 'input' | 'result';
export type ReviewStepSubView = 'delivery' | 'summary' | 'preview' | 'complete';
export type RegistrationFormMode = 'create' | 'edit';

export interface ProductRegistrationPayload {
  category_id: string;
  name: string;
  model_name: string | null;
  derivative_model: string | null;
  seller_sku: string | null;
  brand: string | null;
  manufacturer: string | null;
  manufactured_date: string | null;
  manufacture_date_precision: DatePrecision | null;
  attribute_values: Record<string, string | number>;
  notice_values: Record<string, string | number>;
  quality_assurance: string;
  description_doc: DescriptionDocNode;
  certification_type: string;
  certification_number: string | null;
  gallery_image_ids: string[];
}

export interface SaleRegistrationPayload {
  unit_price: number;
  supply_quantity: number;
  per_member_limit: number;
  starts_at: string;
  ends_at: string;
  delivery_fee: number;
  dispatch_notice: string;
}

export interface ProductSaleRegisterRequest {
  product: ProductRegistrationPayload;
  sale: SaleRegistrationPayload;
}

export interface ProductSaleReplaceRequest extends ProductSaleRegisterRequest {
  product_version: number;
  sale_version: number;
}

export interface SellerSalePublicSeller {
  id: string;
  display_name: string;
  introduction?: string | null;
  customer_phone?: string | null;
  store_url?: string | null;
}

export interface SellerSaleFileImage {
  id: string;
  purpose: SellerFilePurpose;
  mime_type: string;
  byte_size: number;
  content_url: string;
  created_at: string;
}

export interface SellerSaleProductDetail {
  id: string;
  category_id: string;
  name: string;
  model_name?: string | null;
  derivative_model?: string | null;
  seller_sku?: string | null;
  brand?: string | null;
  manufacturer?: string | null;
  manufactured_date?: string | null;
  manufacture_date_precision?: DatePrecision | null;
  attribute_values?: Record<string, unknown> | null;
  notice_values?: Record<string, unknown> | null;
  quality_assurance?: string | null;
  description_doc: DescriptionDocNode;
  certification_type: string;
  certification_number?: string | null;
  gallery_image_ids: string[];
  gallery: SellerSaleFileImage[];
}

export interface SellerSaleRegistrationResponse {
  id: string;
  product_id: string;
  title: string;
  category_id: string;
  seller: SellerSalePublicSeller;
  representative_image: SellerSaleFileImage | null;
  unit_price: number;
  delivery_fee: number;
  starts_at: string;
  ends_at: string;
  display_status: string;
  remaining_quantity: number;
  product: SellerSaleProductDetail;
  per_member_limit: number;
  dispatch_notice: string;
  product_version: number;
  sale_version: number;
  supply_quantity: number;
  held_quantity: number;
  sold_quantity: number;
  can_edit: boolean;
  created_at?: string;
  updated_at?: string;
}

export interface SellerSaleEditSource {
  id: string;
  product_id: string;
  title: string;
  category_id: string;
  seller: SellerSalePublicSeller;
  representative_image: SellerSaleFileImage | null;
  unit_price: number;
  delivery_fee: number;
  starts_at: string;
  ends_at: string;
  display_status: string;
  remaining_quantity: number;
  product: SellerSaleProductDetail;
  per_member_limit: number;
  dispatch_notice: string;
  product_version?: number;
  sale_version?: number;
  supply_quantity?: number;
  held_quantity?: number;
  sold_quantity?: number;
  can_edit?: boolean;
}

export interface StepReadinessItem {
  stepId: RegistrationStepId;
  stepNumber: number;
  label: string;
  complete: boolean;
  summary: string;
  errorMessage: string | null;
}

export type SubmitErrorRecoveryAction =
  'edit-step' | 'reload-edit' | 'check-my-sales' | 'go-list' | 'go-login' | 'retry';

export interface SubmitErrorState {
  code: string;
  title: string;
  message: string;
  targetStepId: RegistrationStepId | null;
  targetStepLabel: string | null;
  recoveryAction: SubmitErrorRecoveryAction;
  uncertainResponse: boolean;
  blockingCodes: string[];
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
    galleryImages: [],
    descriptionDoc: {
      type: 'doc',
      content: [{ type: 'paragraph' }],
    },
    bodyImageIds: [],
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
    delivery: {
      deliveryFeeType: 'PAID',
      deliveryFee: '',
      dispatchNotice: '',
    },
  };
}
