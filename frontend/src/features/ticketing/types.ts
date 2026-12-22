import type { ApiId, ApiTimestamp } from '../../types/api';

export type SaleDisplayStatus = 'SCHEDULED' | 'ON_SALE' | 'SOLD_OUT' | 'ENDED' | 'RESTRICTED';

export type SaleViewerAction =
  | 'BUY'
  | 'CHECK_ORDER'
  | 'LOGIN'
  | 'SCHEDULED'
  | 'SOLD_OUT'
  | 'ENDED'
  | 'RESTRICTED'
  | 'LIMIT_REACHED'
  | 'ROLE_NOT_ALLOWED'
  | 'NONE';

export type ManufactureDatePrecision = 'YEAR' | 'MONTH' | 'DAY';

export interface SaleFileImage {
  id: ApiId;
  purpose: string;
  mime_type: string;
  byte_size: number;
  content_url: string;
  created_at: ApiTimestamp;
}

export interface SaleSellerSummary {
  id: ApiId;
  display_name: string;
  introduction?: string | null;
  customer_phone?: string | null;
  store_url?: string | null;
}

export interface DescriptionMark {
  type: string;
  attrs?: Record<string, unknown>;
}

export interface DescriptionDocNode {
  type: string;
  text?: string;
  attrs?: Record<string, unknown>;
  marks?: DescriptionMark[];
  content?: DescriptionDocNode[];
}

export interface SaleProductDetail {
  id: ApiId;
  category_id: ApiId;
  name: string;
  model_name?: string | null;
  seller_sku?: string | null;
  brand?: string | null;
  manufacturer?: string | null;
  manufactured_date?: string | null;
  manufacture_date_precision?: ManufactureDatePrecision | null;
  attribute_values?: Record<string, string | number | boolean | null> | null;
  notice_values?: Record<string, string | number | boolean | null> | null;
  quality_assurance?: string | null;
  description_doc?: DescriptionDocNode | null;
  certification_type?: string | null;
  certification_number?: string | null;
  gallery_image_ids?: ApiId[];
  gallery?: SaleFileImage[];
}

export interface SaleViewerContext {
  remaining_limit: number | null;
  purchasable_quantity: number | null;
  pending_order_ids: ApiId[];
  action: SaleViewerAction;
  role?: 'MEMBER' | 'SELLER' | 'ADMIN' | null;
}

export interface SaleDetail {
  id: ApiId;
  product_id: ApiId;
  title: string;
  category_id: ApiId;
  seller: SaleSellerSummary;
  representative_image?: SaleFileImage | null;
  unit_price: number;
  delivery_fee: number;
  starts_at: ApiTimestamp;
  ends_at: ApiTimestamp;
  display_status: SaleDisplayStatus;
  remaining_quantity: number;
  product: SaleProductDetail;
  per_member_limit: number;
  dispatch_notice?: string | null;
  viewer?: SaleViewerContext | null;
}

export interface SaleNoticeField {
  field_key: string;
  label: string;
  value: string | null;
  source_field?: string | null;
}

export interface SaleNoticeView {
  sale_id: ApiId;
  notice_group_code: string;
  notice_group_name?: string | null;
  fields: SaleNoticeField[];
  quality_assurance?: string | null;
}

export type CheckResultStatus = 'SUCCESS' | 'EMPTY' | 'UNSUPPORTED' | 'ERROR';
export type CheckMatchStatus = 'MATCH' | 'MISMATCH' | 'INDETERMINATE' | 'NOT_APPLICABLE';

export interface CheckSourceMetadata {
  provider: string;
  api_id: string;
  endpoint?: string | null;
  display_name: string;
  external_result_code?: string | null;
}

export interface CheckDifferenceItem {
  field: string;
  severity: 'BLOCKING' | 'MINOR';
  blocking: boolean;
  seller_value: string | null;
  official_value: string | null;
  reason_code: string;
  message: string;
}

export interface CertificationOfficialRecord {
  record_id?: string | null;
  certification_number?: string | null;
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
  derivation_models?: string[] | null;
  category_name?: string | null;
  import_division?: string | null;
  manufacturer?: string | null;
  manufacturer_country?: string | null;
  importer?: string | null;
}

export interface RecallOfficialRecord {
  record_id?: string | null;
  scope?: 'DOMESTIC' | 'FOREIGN' | string | null;
  product_name?: string | null;
  brand_name?: string | null;
  model_names?: string[] | null;
  model_name_raw?: string | null;
  certification_numbers?: string[] | null;
  category_name?: string | null;
  recall_type?: string | null;
  recall_means?: string | null;
  company_division?: string | null;
  company_name?: string | null;
  manufacturer?: string | null;
  making_country?: string | null;
  published_country?: string | null;
  published_organ?: string | null;
  published_on?: string | null;
  registered_on?: string | null;
  hazard_summary?: string | null;
  accident_info?: string | null;
  consumer_action?: string | null;
  product_description?: string | null;
  reference_url?: string | null;
}

export interface RecallScopeCheck {
  result_status: CheckResultStatus;
  match_status: CheckMatchStatus;
  restriction_found: boolean | null;
  checked_at: ApiTimestamp | null;
  source?: CheckSourceMetadata | null;
  official_records: RecallOfficialRecord[];
  differences: CheckDifferenceItem[];
}

export interface CertificationCheckItem {
  check_kind: 'CERTIFICATION';
  result_status: CheckResultStatus;
  match_status: CheckMatchStatus;
  checked_at: ApiTimestamp | null;
  restriction_found: boolean | null;
  source?: CheckSourceMetadata | null;
  official_records: CertificationOfficialRecord[];
  differences: CheckDifferenceItem[];
}

export interface RecallCheckItem {
  check_kind: 'RECALL';
  result_status: CheckResultStatus;
  match_status: CheckMatchStatus;
  checked_at: ApiTimestamp | null;
  restriction_found: boolean | null;
  domestic?: RecallScopeCheck | null;
  foreign?: RecallScopeCheck | null;
}

export type ProductCheckItem = CertificationCheckItem | RecallCheckItem;

export interface CertificationSellerInput {
  category_id: ApiId;
  name: string;
  model_name?: string | null;
  manufacturer?: string | null;
  certification_type?: string | null;
  certification_number?: string | null;
}

export interface SaleCertificationView {
  sale_id: ApiId;
  seller_input: CertificationSellerInput;
  checks: ProductCheckItem[];
  guidance?: string[];
}

export type SaleDetailTab = 'detail' | 'qna' | 'certification';

export type OrderReservationState = 'HELD' | 'CONSUMED' | 'RELEASED';

export interface OrderReservation {
  id: ApiId;
  sale_id: ApiId;
  quantity: number;
  state: OrderReservationState;
  created_at: ApiTimestamp;
  expires_at: ApiTimestamp;
}

export interface CreateOrderReservationRequest {
  client_request_id: string;
  sale_id: ApiId;
  quantity: number;
}

export interface OrderReservationSaleSnapshot {
  id: ApiId;
  title: string;
  unit_price: number;
  delivery_fee: number;
  per_member_limit: number;
  remaining_quantity: number;
  starts_at: ApiTimestamp;
  ends_at: ApiTimestamp;
  dispatch_notice?: string | null;
}

export interface ActiveOrderReservationSession {
  reservation: OrderReservation;
  sale: OrderReservationSaleSnapshot;
  server_time_offset_ms: number;
}

export type QuestionAnswerStatus = 'WAITING' | 'ANSWERED';

export interface QuestionAuthor {
  id: ApiId;
  nickname: string;
}

export interface QuestionAnswer {
  id: ApiId;
  body: string;
  created_at: ApiTimestamp;
  updated_at: ApiTimestamp;
}

export interface ProductQuestion {
  id: ApiId;
  sale_id: ApiId;
  author: QuestionAuthor;
  title: string;
  body: string;
  answer_status: QuestionAnswerStatus;
  current_answer: QuestionAnswer | null;
  created_at: ApiTimestamp;
  updated_at: ApiTimestamp;
  can_edit: boolean;
  can_delete: boolean;
}

export interface ProductQuestionCounts {
  all: number;
  waiting: number;
  answered: number;
}

export interface MyProductQuestionsPage {
  items: ProductQuestion[];
  page: number;
  size: number;
  has_next: boolean;
  counts: ProductQuestionCounts;
}

export interface FetchMyProductQuestionsParams {
  answer_status?: QuestionAnswerStatus;
  page?: number;
  size?: number;
}

export interface CreateProductQuestionRequest {
  title: string;
  body: string;
}

export interface UpdateProductQuestionRequest {
  title?: string;
  body?: string;
}
