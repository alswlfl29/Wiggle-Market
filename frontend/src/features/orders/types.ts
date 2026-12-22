import type { ApiId, ApiPage, ApiTimestamp } from '../../types/api';

export type OrderStatus = 'PAYMENT_PENDING' | 'PAID' | 'FAILED' | 'EXPIRED' | 'CANCELLED';

export type OrderFilterKey = 'ALL' | OrderStatus;

export type PaymentStatus =
  | 'READY'
  | 'APPROVING'
  | 'APPROVAL_UNKNOWN'
  | 'SUCCEEDED'
  | 'CANCELLING'
  | 'CANCEL_UNKNOWN'
  | 'FAILED'
  | 'CANCELLED';

export type OrderAllocationState = 'HELD' | 'SOLD' | 'RELEASED';

export type PaymentProvider = 'TOSS_TEST' | 'NO_CHARGE';

export type OrderResultCode =
  'READY' | 'CONFIRMED' | 'CHECK_REQUIRED' | 'FAILED' | 'EXPIRED' | 'CANCELLED' | 'NO_CHARGE';

export type OrderNextAction = 'CHECK_RESULT' | 'PAY' | 'VIEW_ORDER' | 'RETRY_PURCHASE' | 'NONE';

export type PaymentOperationKind = 'APPROVE' | 'CANCEL';

export type PaymentOperationOrigin = 'BUYER' | 'SYSTEM_LATE_APPROVAL' | 'SYSTEM_RECOVERY';

export type PaymentOperationStatus = 'IN_FLIGHT' | 'PENDING' | 'UNKNOWN' | 'SUCCEEDED' | 'FAILED';

export interface OrderCounts {
  all: number;
  payment_pending: number;
  paid: number;
  failed: number;
  expired: number;
  cancelled: number;
}

export interface OrderSummary {
  id: ApiId;
  order_number: string;
  sale_id: ApiId;
  product_name: string;
  quantity: number;
  unit_price: number;
  delivery_fee: number;
  total_amount: number;
  status: OrderStatus;
  payment_status: PaymentStatus;
  allocation_state: OrderAllocationState;
  created_at: ApiTimestamp;
  expires_at: ApiTimestamp;
  paid_at: ApiTimestamp | null;
  cancelled_at: ApiTimestamp | null;
}

export interface OrderListPage extends ApiPage<OrderSummary> {
  counts: OrderCounts;
}

export interface OrderProductSnapshotGalleryItem {
  id: ApiId;
  purpose?: string;
  mime_type?: string;
  byte_size?: number;
  content_url: string;
  created_at?: ApiTimestamp;
}

export interface OrderProductSnapshotNoticeField {
  field_key: string;
  label: string;
  value: string;
  source_field?: string;
}

export interface OrderProductSnapshotSeller {
  id: ApiId;
  display_name: string;
  introduction?: string | null;
  customer_phone?: string | null;
  store_url?: string | null;
}

export interface OrderProductSnapshot {
  name?: string;
  model_name?: string | null;
  brand?: string | null;
  attribute_values?: Record<string, unknown> | null;
  gallery?: OrderProductSnapshotGalleryItem[];
  description_doc?: unknown;
  notice_fields?: OrderProductSnapshotNoticeField[];
  seller?: OrderProductSnapshotSeller | null;
}

export interface BuyerOrderAddress {
  recipient_name: string;
  phone: string;
  postal_code: string;
  road_address: string;
  detail_address: string | null;
  delivery_request: string | null;
}

export interface OrderPaymentOperation {
  id: ApiId;
  kind: PaymentOperationKind;
  origin: PaymentOperationOrigin;
  status: PaymentOperationStatus;
  error_code?: string | null;
  finished_at?: ApiTimestamp | null;
  created_at: ApiTimestamp;
  updated_at: ApiTimestamp;
}

export interface OrderDetail extends OrderSummary {
  payment_provider?: PaymentProvider;
  cancel_origin?: string | null;
  updated_at?: ApiTimestamp | null;
  product_snapshot: OrderProductSnapshot | null;
  dispatch_notice: string | null;
  address: BuyerOrderAddress | null;
  latest_operation: OrderPaymentOperation | null;
  can_pay?: boolean;
  can_cancel?: boolean;
  requires_result_check?: boolean;
  next_action?: OrderNextAction;
  notice_codes?: string[];
}

export interface OrderResult {
  order: OrderDetail;
  result: OrderResultCode | string;
  next_check_after_seconds: number | null;
}

export interface PaymentSession {
  order_id: ApiId;
  order_number: string;
  order_name: string;
  amount: number;
  currency: string;
  provider: PaymentProvider;
  success_path: string;
  fail_path: string;
  expires_at: ApiTimestamp;
}

export interface FetchPaymentSessionResponse {
  session: PaymentSession;
  serverTime: ApiTimestamp;
}

export interface ConfirmPaymentRequest {
  order_number: string;
  payment_key: string;
  amount: number;
}

export interface PaymentInterruptionRequest {
  provider_code?: string | null;
}

export interface PaymentActionResultResponse {
  data: OrderResult;
  httpStatus: number;
  serverTime: ApiTimestamp;
}

export interface CreateOrderRequest {
  client_request_id: string;
  reservation_id: ApiId;
  sale_id: ApiId;
  quantity: number;
  address: BuyerOrderAddress;
  order_agreed: true;
}

export interface FetchMyOrdersParams {
  status?: OrderStatus;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

export interface FetchMyOrdersResponse {
  data: OrderListPage;
  serverTime: ApiTimestamp;
}

export interface FetchOrderDetailResponse {
  order: OrderDetail;
  serverTime: ApiTimestamp;
}

export interface RecheckOrderResultResponse {
  data: OrderResult;
  httpStatus: number;
  serverTime: ApiTimestamp;
}
