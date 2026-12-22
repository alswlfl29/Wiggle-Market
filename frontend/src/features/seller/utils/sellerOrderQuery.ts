import type { LocationQuery } from 'vue-router';
import type { SellerOrderFilters, SellerOrderStatus } from '../types';
import type { OrderCounts } from '../../orders/types';

export const ORDER_STATUS_OPTIONS: readonly {
  value: SellerOrderStatus | '';
  label: string;
  count: keyof OrderCounts;
}[] = [
  { value: '', label: '전체', count: 'all' },
  { value: 'PAID', label: '결제 완료', count: 'paid' },
  { value: 'PAYMENT_PENDING', label: '대기', count: 'payment_pending' },
  { value: 'CANCELLED', label: '취소', count: 'cancelled' },
  { value: 'FAILED', label: '결제 실패', count: 'failed' },
  { value: 'EXPIRED', label: '기한 만료', count: 'expired' },
];

export function readOrderFilters(query: LocationQuery): SellerOrderFilters {
  const text = (key: string) => (typeof query[key] === 'string' ? query[key] : '');
  const status = ORDER_STATUS_OPTIONS.find((o) => o.value && o.value === text('status'));
  return {
    q: text('q').trim(),
    status: (status?.value || null) as SellerOrderStatus | null,
    from: text('from'),
    to: text('to'),
  };
}

export function orderFiltersQuery(filters: SellerOrderFilters, returnTo?: string) {
  return Object.fromEntries(
    Object.entries({ ...filters, return_to: returnTo }).filter(([, value]) => value),
  );
}

// 주문 목록·상세에서는 같은 판매글 경로로만 복귀한다.
export function orderListReturnTo(value: unknown, saleId: string): string {
  const fallback = `/seller/sales/${saleId}/orders`;
  if (typeof value !== 'string') return fallback;
  return value.split('?')[0] === fallback ? value : fallback;
}
