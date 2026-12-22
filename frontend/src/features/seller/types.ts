import type { RegionLevel, SellerSelfProfile } from '../auth/types';
import type { ExploreSaleSummary } from '../explore/types';
import type { OrderCounts, OrderDetail, OrderSummary } from '../orders/types';

export type SellerTab = 'products' | 'orders' | 'questions';
export type QuestionFilter = 'ALL' | 'HAS_WAITING' | 'HAS_ANSWERED';
export interface SellerSale extends ExploreSaleSummary {
  order_counts: OrderCounts;
  question_counts: { all: number; waiting: number; answered: number };
}
export interface SellerSaleCounts {
  all: number;
  scheduled: number;
  on_sale: number;
  sold_out: number;
  ended: number;
  restricted: number;
}
export interface SellerSalePage {
  items: SellerSale[];
  page: number;
  size: number;
  has_next: boolean;
  counts: SellerSaleCounts;
}
export interface SellerSaleFilters {
  q: string;
  display_status: ExploreSaleSummary['display_status'] | null;
  question_filter: QuestionFilter;
  from: string;
  to: string;
}

export type { SellerSelfProfile };

export interface SellerProfileUpdateRequest {
  legal_name?: string;
  birth_date?: string | null;
  display_name?: string;
  store_url?: string | null;
  introduction?: string;
  customer_phone?: string;
  postal_code?: string;
  road_address?: string;
  detail_address?: string | null;
  region_code?: string;
  region_level?: RegionLevel;
}

export type SellerOrderStatus = 'PAYMENT_PENDING' | 'PAID' | 'FAILED' | 'EXPIRED' | 'CANCELLED';
export interface SellerOrderFilters {
  q: string;
  status: SellerOrderStatus | null;
  from: string;
  to: string;
}
export interface SellerOrderSummary extends Omit<OrderSummary, 'status'> {
  status: SellerOrderStatus;
  buyer_name_masked: string;
}
export interface SellerOrderPage {
  items: SellerOrderSummary[];
  page: number;
  size: number;
  has_next: boolean;
  sale: ExploreSaleSummary;
  counts: OrderCounts;
}
export interface SellerOrderDetail extends Omit<
  OrderDetail,
  'status' | 'address' | 'can_pay' | 'can_cancel'
> {
  status: SellerOrderStatus;
  recipient_masked: {
    name: string;
    phone: string;
    region_path: string;
    road_address_masked: string;
    detail_address_masked: string;
  };
}
