import type { ApiId, ApiTimestamp } from '../../types/api';

export type ExploreTradeType = 'GIVEAWAY' | 'USED';
export type ExploreTradeStatus = 'AVAILABLE' | 'RESERVED' | 'COMPLETED';
export type ExploreTradeSort = 'LATEST' | 'PRICE_ASC';

export type ExploreSaleDisplayStatus =
  'SCHEDULED' | 'ON_SALE' | 'SOLD_OUT' | 'ENDED' | 'RESTRICTED';
export type ExploreSaleSort = 'DEFAULT' | 'STARTS_ASC' | 'STARTS_DESC';

export interface ExploreFileSummary {
  id: ApiId;
  purpose: string;
  mime_type: string;
  byte_size: number;
  content_url: string;
  created_at?: ApiTimestamp;
}

export interface ExploreRegionPathNode {
  id: ApiId;
  name: string;
  level: string;
}

export interface ExploreRegionItem {
  id: ApiId;
  parent_id?: ApiId | null;
  code: string;
  name: string;
  level: string;
  path?: ExploreRegionPathNode[];
}

export interface ExploreCategoryChild {
  id: ApiId;
  code: string;
  name: string;
  display_order: number;
}

export interface ExploreCategoryItem {
  id: ApiId;
  code: string;
  name: string;
  display_order: number;
  children?: ExploreCategoryChild[];
}

export interface ExploreSellerSummary {
  id: ApiId;
  display_name: string;
  introduction?: string | null;
  customer_phone?: string | null;
  store_url?: string | null;
}

export interface ExploreTradeSummary {
  id: ApiId;
  title: string;
  trade_type: ExploreTradeType;
  price: number;
  status: ExploreTradeStatus;
  region?: ExploreRegionItem | null;
  category_id: ApiId;
  representative_image?: ExploreFileSummary | null;
  created_at: ApiTimestamp;
  updated_at?: ApiTimestamp;
}

export interface ExploreSaleSummary {
  id: ApiId;
  product_id: ApiId;
  title: string;
  category_id: ApiId;
  seller: ExploreSellerSummary;
  representative_image?: ExploreFileSummary | null;
  unit_price: number;
  delivery_fee: number;
  starts_at: ApiTimestamp;
  ends_at: ApiTimestamp;
  display_status: ExploreSaleDisplayStatus;
  remaining_quantity: number;
}

export interface TradeListFilters {
  q: string;
  tradeType: ExploreTradeType | null;
  categoryId: string | null;
  regionId: string | null;
  minPrice: number | null;
  maxPrice: number | null;
  excludeCompleted: boolean;
  sort: ExploreTradeSort;
}

export interface SaleListFilters {
  q: string;
  categoryId: string | null;
  displayStatus: ExploreSaleDisplayStatus | null;
  minPrice: number | null;
  maxPrice: number | null;
  sort: ExploreSaleSort;
}
