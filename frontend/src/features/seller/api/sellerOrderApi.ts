import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type { SellerOrderDetail, SellerOrderFilters, SellerOrderPage } from '../types';
import { dateRange } from '../utils/sellerListQuery';
import { ORDER_STATUS_OPTIONS } from '../utils/sellerOrderQuery';
import { validCounts, validSale } from './sellerSaleApi';

const ID = /^[1-9]\d*$/;
const COUNT_KEYS = ['all', 'payment_pending', 'paid', 'failed', 'expired', 'cancelled'];
const STATUSES: string[] = ORDER_STATUS_OPTIONS.filter((o) => o.value).map((o) => o.value);

function checkId(value: string) {
  if (!ID.test(value)) throw new Error('올바른 번호가 아니에요.');
}
const invalid = () => new Error('주문 응답을 확인할 수 없어요.');

// PRODUCT-06 · 로컬 계약 확인 2026-12-22 (PDF 사본 2026-12-18). 본인 판매글의 주문만 조회한다.
export async function fetchSellerOrders(
  saleId: string,
  filters: SellerOrderFilters,
  page: number,
  signal: AbortSignal,
  size = 20,
) {
  checkId(saleId);
  const response = await http.get<ApiResponse<SellerOrderPage>>(
    `/seller/sales/${encodeURIComponent(saleId)}/orders`,
    {
      params: {
        q: filters.q || undefined,
        status: filters.status || undefined,
        ...dateRange(filters.from, filters.to),
        page,
        size,
      },
      signal,
      skipAuthHandler: true,
    },
  );
  const data = response.data.data;
  if (
    !Array.isArray(data?.items) ||
    data.sale?.id !== saleId ||
    !validSale(data.sale) ||
    !validCounts(data.counts, COUNT_KEYS) ||
    data.page !== page ||
    typeof data.has_next !== 'boolean' ||
    !data.items.every(
      (order) =>
        typeof order.id === 'string' &&
        ID.test(order.id) &&
        order.sale_id === saleId &&
        typeof order.order_number === 'string' &&
        typeof order.buyer_name_masked === 'string' &&
        Number.isSafeInteger(order.total_amount) &&
        STATUSES.includes(order.status),
    )
  ) {
    throw invalid();
  }
  return data;
}

// PRODUCT-07 · 두 경로 ID가 응답과 일치할 때만 표시한다. 수령 정보는 마스킹된 값만 받는다.
export async function fetchSellerOrderDetail(saleId: string, orderId: string, signal: AbortSignal) {
  checkId(saleId);
  checkId(orderId);
  const response = await http.get<ApiResponse<SellerOrderDetail>>(
    `/seller/sales/${encodeURIComponent(saleId)}/orders/${encodeURIComponent(orderId)}`,
    { signal, skipAuthHandler: true },
  );
  const data = response.data.data;
  if (
    !data ||
    data.id !== orderId ||
    data.sale_id !== saleId ||
    !STATUSES.includes(data.status) ||
    typeof data.order_number !== 'string' ||
    !data.recipient_masked ||
    typeof data.recipient_masked.name !== 'string'
  ) {
    throw invalid();
  }
  return data;
}
