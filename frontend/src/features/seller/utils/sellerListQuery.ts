import type { LocationQuery } from 'vue-router';
import type { SellerSaleFilters, SellerTab } from '../types';

export const SELLER_TABS = [
  { key: 'products', label: '상품', title: '상품 관리', path: '/seller' },
  { key: 'orders', label: '주문', title: '주문 관리', path: '/seller/orders' },
  { key: 'questions', label: 'Q&A', title: 'Q&A 관리', path: '/seller/questions' },
] as const;
export const SALE_STATUS_FILTERS = [
  { value: '', label: '전체', shortLabel: '전체', count: 'all' },
  { value: 'SCHEDULED', label: '판매 예정', shortLabel: '예정', count: 'scheduled' },
  { value: 'ON_SALE', label: '판매 중', shortLabel: '판매 중', count: 'on_sale' },
  { value: 'ENDED', label: '종료', shortLabel: '종료', count: 'ended' },
  { value: 'SOLD_OUT', label: '품절', shortLabel: '품절', count: 'sold_out' },
  { value: 'RESTRICTED', label: '판매 제한', shortLabel: '판매 제한', count: 'restricted' },
] as const;
export const QUESTION_FILTERS = [
  { value: 'ALL', label: '전체' },
  { value: 'HAS_WAITING', label: '답변 대기 있음' },
  { value: 'HAS_ANSWERED', label: '답변 완료 있음' },
] as const;

export function readSellerFilters(query: LocationQuery, tab: SellerTab): SellerSaleFilters {
  const text = (key: string) => (typeof query[key] === 'string' ? query[key] : '');
  const status = SALE_STATUS_FILTERS.find((item) => item.value === text('display_status'));
  const question = QUESTION_FILTERS.find((item) => item.value === text('question_filter'));
  return {
    q: text('q').trim(),
    display_status: status?.value || null,
    question_filter: tab === 'questions' ? (question?.value ?? 'ALL') : 'ALL',
    from: text('from'),
    to: text('to'),
  };
}

export function sellerFiltersQuery(filters: SellerSaleFilters) {
  return Object.fromEntries(
    Object.entries(filters).filter(
      ([key, value]) => value && !(key === 'question_filter' && value === 'ALL'),
    ),
  );
}

// 날짜 입력은 한국 시각으로 해석하며 끝 날짜 다음 날 00:00을 배타 상한으로 보낸다.
export function dateRange(from: string, to: string): { from?: string; to?: string } {
  const parse = (value: string) => {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) throw new Error('올바른 날짜를 입력해 주세요.');
    const date = new Date(`${value}T00:00:00+09:00`);
    if (
      !Number.isFinite(date.getTime()) ||
      new Date(date.getTime() + 9 * 3600000).toISOString().slice(0, 10) !== value
    ) {
      throw new Error('올바른 날짜를 입력해 주세요.');
    }
    return date;
  };
  const start = from ? parse(from) : null;
  const end = to ? parse(to) : null;
  if (start && end && start > end) throw new Error('종료 날짜는 시작 날짜보다 빠를 수 없어요.');
  return {
    from: start?.toISOString(),
    to: end ? new Date(end.getTime() + 86400000).toISOString() : undefined,
  };
}

export function sellerListReturnTo(value: unknown, kind: 'orders' | 'questions'): string {
  const fallback = `/seller/${kind}`;
  if (typeof value !== 'string') return fallback;
  // 판매글 목록으로만 돌아갈 수 있다. 외부 경로·다른 판매글 경로는 허용하지 않는다.
  const [path] = value.split('?');
  return path === '/seller' || path === '/seller/orders' || path === '/seller/questions'
    ? value
    : fallback;
}
