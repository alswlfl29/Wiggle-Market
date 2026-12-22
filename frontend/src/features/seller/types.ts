import type { ExploreSaleSummary } from '../explore/types';
import type { OrderCounts } from '../orders/types';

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
