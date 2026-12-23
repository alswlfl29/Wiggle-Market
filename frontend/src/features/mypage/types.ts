import type { ApiId, ApiPage, ApiTimestamp } from '../../types/api';
import type {
  MyTradePostItem,
  TradeFileSummary,
  TradeMember,
  TradeRegion,
  TradeStatus,
  TradeType,
} from '../trade/types';

export type TradePerspective = 'AUTHOR' | 'PARTNER';

export type TradeReservationStatus = 'RESERVED' | 'CANCELLED' | 'COMPLETED';

export type MyPageMenuKey =
  | 'member-profile'
  | 'member-orders'
  | 'member-posts'
  | 'member-trades'
  | 'member-messages'
  | 'member-reports'
  | 'seller-products'
  | 'seller-orders'
  | 'seller-questions'
  | 'seller-profile'
  | 'seller-product-create'
  | 'admin-reports'
  | 'admin-sellers';

export interface MyPageMenuItem {
  key: MyPageMenuKey;
  label: string;
  description: string;
  to: string;
}

export interface MyTradePostQuery {
  q?: string;
  status?: TradeStatus;
  page?: number;
  size?: number;
}

export type MyTradePostPage = ApiPage<MyTradePostItem>;

export interface MyTradePostSummary {
  id: ApiId;
  title: string;
  trade_type: TradeType;
  price: number;
  status: TradeStatus;
  deleted: boolean;
  region?: TradeRegion | string | null;
  category_id: ApiId;
  representative_image?: TradeFileSummary | null;
  created_at: ApiTimestamp;
  updated_at?: ApiTimestamp;
}

export interface MyTradeReservation {
  id: ApiId;
  post_id: ApiId;
  reserved_member: TradeMember;
  status: TradeReservationStatus;
  created_at: ApiTimestamp;
  ended_at?: ApiTimestamp | null;
}

export interface MyTradeHistoryItem {
  post: MyTradePostSummary;
  reservation: MyTradeReservation;
  perspective: TradePerspective;
}

export interface MyTradeHistoryQuery {
  perspective: TradePerspective;
  status?: TradeReservationStatus;
  page?: number;
  size?: number;
}

export type MyTradeHistoryPage = ApiPage<MyTradeHistoryItem>;
