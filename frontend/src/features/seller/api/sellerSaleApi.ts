import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type { ExploreSaleSummary } from '../../explore/types';
import type { SellerSaleFilters, SellerSalePage } from '../types';
import { dateRange, SALE_STATUS_FILTERS } from '../utils/sellerListQuery';

export function validCounts(value: unknown, keys: string[]): boolean {
  if (!value || typeof value !== 'object') return false;
  const counts = value as Record<string, unknown>;
  return keys.every((key) => Number.isSafeInteger(counts[key]) && Number(counts[key]) >= 0);
}
export function validSale(sale: ExploreSaleSummary | null | undefined): boolean {
  return Boolean(
    sale &&
    typeof sale.id === 'string' &&
    /^[1-9]\d*$/.test(sale.id) &&
    typeof sale.title === 'string' &&
    typeof sale.seller?.id === 'string' &&
    typeof sale.starts_at === 'string' &&
    typeof sale.ends_at === 'string' &&
    Number.isSafeInteger(sale.unit_price) &&
    sale.unit_price >= 0 &&
    SALE_STATUS_FILTERS.some((option) => option.value === sale.display_status),
  );
}

// PRODUCT-01 · 로컬 계약 확인 2026-12-22 (PDF 사본 2026-12-18).
export async function fetchSellerSales(
  filters: SellerSaleFilters,
  page: number,
  signal: AbortSignal,
) {
  const response = await http.get<ApiResponse<SellerSalePage>>('/seller/sales', {
    params: {
      q: filters.q || undefined,
      display_status: filters.display_status || undefined,
      question_filter: filters.question_filter,
      ...dateRange(filters.from, filters.to),
      page,
      size: 20,
    },
    signal,
    skipAuthHandler: true,
  });
  const data = response.data.data;
  if (
    !Array.isArray(data?.items) ||
    !validCounts(
      data.counts,
      SALE_STATUS_FILTERS.map((option) => option.count),
    ) ||
    !data.items.every(
      (sale) =>
        validSale(sale) &&
        validCounts(sale.order_counts, [
          'all',
          'payment_pending',
          'paid',
          'failed',
          'expired',
          'cancelled',
        ]) &&
        validCounts(sale.question_counts, ['all', 'waiting', 'answered']),
    ) ||
    data.page !== page ||
    typeof data.has_next !== 'boolean'
  ) {
    throw new Error('판매글 목록 응답을 확인할 수 없어요.');
  }
  return data;
}

// #145/#146의 목록 화면이 연결될 진입점. 서버가 소유권을 확인한 sale만 표시한다.
export async function fetchSellerSaleContext(
  saleId: string,
  kind: 'orders' | 'questions',
  signal: AbortSignal,
) {
  if (!/^[1-9]\d*$/.test(saleId)) throw new Error('올바른 판매글 번호가 아니에요.');
  const response = await http.get<
    ApiResponse<{ sale: ExploreSaleSummary; counts: { all: number } }>
  >(`/seller/sales/${encodeURIComponent(saleId)}/${kind}`, {
    params: { page: 1, size: 1 },
    signal,
    skipAuthHandler: true,
  });
  const data = response.data.data;
  if (data?.sale?.id !== saleId || !validSale(data.sale) || !validCounts(data.counts, ['all'])) {
    throw new Error('선택한 판매글 정보를 확인할 수 없어요.');
  }
  return { sale: data.sale, count: data.counts.all };
}
