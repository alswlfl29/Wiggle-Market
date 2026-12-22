import type { ApiId, ApiTimestamp } from '../../types/api';

export type HomeSaleDisplayStatus =
  'SCHEDULED' | 'UPCOMING' | 'ON_SALE' | 'SOLD_OUT' | 'ENDED' | 'RESTRICTED';

export type HomeTradeType = 'SHARE' | 'USED';
export type HomeTradeStatus = 'AVAILABLE' | 'RESERVED' | 'COMPLETED';
export type HomeTradeFilter = 'ALL' | HomeTradeType;

export interface HomeFileSummary {
  id: ApiId;
  purpose: string;
  mime_type: string;
  byte_size: number;
  content_url: string;
  created_at?: ApiTimestamp;
}

export interface HomeSellerSummary {
  id: ApiId;
  display_name: string;
  introduction?: string | null;
  customer_phone?: string | null;
  store_url?: string | null;
}

export interface HomeSaleSummary {
  id: ApiId;
  product_id: ApiId;
  title: string;
  category_id: ApiId;
  seller: HomeSellerSummary;
  representative_image?: HomeFileSummary | null;
  unit_price: number;
  delivery_fee: number;
  starts_at: ApiTimestamp;
  ends_at: ApiTimestamp;
  display_status: HomeSaleDisplayStatus;
  remaining_quantity: number;
}

export interface HomeRegionPathNode {
  id: ApiId;
  name: string;
  level: string;
}

export interface HomeRegionSummary {
  id: ApiId;
  parent_id?: ApiId | null;
  code: string;
  name: string;
  level: string;
  path?: HomeRegionPathNode[];
}

export interface HomeTradeSummary {
  id: ApiId;
  title: string;
  trade_type: HomeTradeType;
  price: number;
  status: HomeTradeStatus;
  region?: HomeRegionSummary | null;
  category_id: ApiId;
  representative_image?: HomeFileSummary | null;
  created_at: ApiTimestamp;
  updated_at?: ApiTimestamp;
}

export interface HomeData {
  today_sales: HomeSaleSummary[];
  upcoming_sales: HomeSaleSummary[];
  nearby_trades: HomeTradeSummary[];
}

export interface HomeCategoryChild {
  id: ApiId;
  code: string;
  name: string;
  display_order: number;
}

export interface HomeCategoryItem {
  id: ApiId;
  code: string;
  name: string;
  display_order: number;
  children?: HomeCategoryChild[];
}

export interface HomeCategoryListData {
  items: HomeCategoryItem[];
}

export interface HomeViewerProfile {
  id: ApiId;
  role: 'MEMBER' | 'SELLER' | 'ADMIN';
  name?: string | null;
  nickname?: string | null;
  region?: string | { name?: string | null } | null;
}
