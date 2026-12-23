import type { ApiId, ApiTimestamp } from '../../types/api';

export type TradeType = 'GIVEAWAY' | 'USED';
export type TradeStatus = 'AVAILABLE' | 'RESERVED' | 'COMPLETED';

export interface TradeFileSummary {
  id: ApiId;
  purpose: string;
  mime_type: string;
  byte_size: number;
  content_url: string;
  created_at?: ApiTimestamp;
}

export interface TradeRegionPathNode {
  id: ApiId;
  name: string;
  level: string;
}

export interface TradeRegion {
  id: ApiId;
  parent_id?: ApiId | null;
  code: string;
  name: string;
  level: string;
  path?: TradeRegionPathNode[];
}

export interface TradeMember {
  id: ApiId;
  nickname: string;
}

export interface TradeDetailViewer {
  is_author: boolean;
  can_edit: boolean;
  can_delete: boolean;
  can_message: boolean;
}

export interface TradeDetail {
  id: ApiId;
  title: string;
  trade_type: TradeType;
  price: number;
  status: TradeStatus;
  region?: TradeRegion | string | null;
  category_id: ApiId;
  representative_image?: TradeFileSummary | null;
  created_at: ApiTimestamp;
  updated_at?: ApiTimestamp;
  body: string;
  meeting_place?: string | null;
  images?: TradeFileSummary[] | null;
  author: TradeMember;
  viewer: TradeDetailViewer;
}

export type ConversationPerspective = 'AUTHOR' | 'REQUESTER';

export type ConversationReservationScope = 'THIS_CONVERSATION' | 'OTHER';

export interface ConversationPostSummary {
  id: ApiId;
  title: string;
  trade_type: TradeType;
  price: number;
  status: TradeStatus;
  deleted?: boolean;
  representative_image?: TradeFileSummary | null;
}

export interface ConversationMessageSummary {
  id: ApiId;
  conversation_id: ApiId;
  kind: string;
  sender?: TradeMember | null;
  sequence_no: string;
  body?: string | null;
  system_event?: string | null;
  created_at: ApiTimestamp;
}

export interface ConversationSummary {
  id: ApiId;
  post: ConversationPostSummary;
  other_member: TradeMember;
  last_message?: ConversationMessageSummary | null;
  last_message_at?: ApiTimestamp | null;
  new_message_count: number;
}

export interface ConversationReservation {
  id?: ApiId | null;
  post_id: ApiId;
  scope: ConversationReservationScope;
  reserved_member?: TradeMember | null;
  status: string;
  created_at?: ApiTimestamp | null;
  ended_at?: ApiTimestamp | null;
}

export interface ConversationDetail {
  id: ApiId;
  post: ConversationPostSummary;
  other_member: TradeMember;
  last_message?: ConversationMessageSummary | null;
  last_message_at?: ApiTimestamp | null;
  new_message_count: number;
  seen_sequence: string;
  last_sequence: string;
  can_send: boolean;
  can_confirm: boolean;
  can_cancel: boolean;
  can_complete: boolean;
  reservation?: ConversationReservation | null;
}

export interface TradePostCreateRequest {
  trade_type: TradeType;
  title: string;
  body: string;
  category_id: ApiId;
  region_id: ApiId;
  price: number;
  meeting_place: string | null;
  image_ids: ApiId[];
}

export interface TradePostUpdateRequest {
  trade_type?: TradeType;
  title?: string;
  body?: string;
  category_id?: ApiId;
  region_id?: ApiId;
  price?: number;
  meeting_place?: string | null;
  image_ids?: ApiId[];
}

export interface TradeFormImageItem {
  id: ApiId;
  content_url: string;
  mime_type: string;
  byte_size: number;
  file_name?: string;
}

export interface MyTradePostItem {
  id: ApiId;
  title: string;
  trade_type: TradeType;
  price: number;
  status: TradeStatus;
  region?: TradeRegion | string | null;
  category_id: ApiId;
  representative_image?: TradeFileSummary | null;
  created_at: ApiTimestamp;
  updated_at?: ApiTimestamp;
  conversation_count?: number;
  new_message_count?: number;
}

export type TradeReservationStatus = 'RESERVED' | 'CANCELLED' | 'COMPLETED';

export interface TradeReservationRecord {
  id: ApiId;
  post_id: ApiId;
  reserved_member?: TradeMember | null;
  status: TradeReservationStatus;
  created_at?: ApiTimestamp | null;
  ended_at?: ApiTimestamp | null;
}

export interface TradeReservationConfirmRequest {
  conversation_id: ApiId;
  expected_latest_reservation_id: ApiId | null;
}

export interface TradeReservationMutationResult {
  reservation: TradeReservationRecord;
  post_status: TradeStatus;
  system_message: ConversationMessageSummary;
}

export interface MyTradeHistoryItem {
  post: ConversationPostSummary;
  reservation: TradeReservationRecord;
  perspective: ConversationPerspective;
}

export type TradeFormFieldName =
  | 'trade_type'
  | 'title'
  | 'category_id'
  | 'price'
  | 'body'
  | 'region_id'
  | 'meeting_place'
  | 'image_ids';

export type TradeFormFieldErrors = Partial<Record<TradeFormFieldName, string>>;
