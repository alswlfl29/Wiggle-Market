import type { ApiId, ApiPage, ApiTimestamp } from '../../types/api';

export type ReportReasonCode =
  'NO_SHOW' | 'CONDITION_MISMATCH' | 'ADVANCE_PAYMENT' | 'PERSONAL_DATA' | 'OTHER';

export type ReportTargetType = 'TRADE_POST';

export interface CreateReportRequest {
  trade_post_id?: ApiId;
  conversation_id?: ApiId;
  reason_code: ReportReasonCode;
  body: string;
}

export interface CreateReportResponse {
  id: ApiId;
  created_at: ApiTimestamp;
}

export interface MyReportTarget {
  type: ReportTargetType;
  id: ApiId;
  title: string;
}

export interface MyReportItem {
  id: ApiId;
  target: MyReportTarget | null;
  conversation_id: ApiId | null;
  reason_code: ReportReasonCode;
  body: string;
  created_at: ApiTimestamp;
}

export type MyReportPage = ApiPage<MyReportItem>;

export interface MyReportListQuery {
  page?: number;
  size?: number;
}

export type ReportSourceMode = 'trade' | 'conversation';

export interface ReportTargetContext {
  mode: ReportSourceMode;
  tradePostId: ApiId | null;
  conversationId: ApiId | null;
  postTitle: string;
  postDeleted: boolean;
  counterpartyNickname: string | null;
}

export interface ReportReceipt {
  id: ApiId;
  created_at: ApiTimestamp;
  reason_code: ReportReasonCode | null;
  source: ReportSourceMode;
  trade_post_id: ApiId | null;
  conversation_id: ApiId | null;
  target_title: string | null;
  counterparty_nickname: string | null;
}
