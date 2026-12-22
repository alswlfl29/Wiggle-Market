import type { LocationQuery } from 'vue-router';
import type { SellerQuestionFilters } from '../api/sellerQuestionApi';
export const QUESTION_STATUS_OPTIONS = [
  { value: '', label: '전체', count: 'all' },
  { value: 'WAITING', label: '답변 대기', count: 'waiting' },
  { value: 'ANSWERED', label: '답변 완료', count: 'answered' },
] as const;

export function readQuestionFilters(query: LocationQuery): SellerQuestionFilters {
  const text = (key: string) => (typeof query[key] === 'string' ? query[key] : '');
  const status = QUESTION_STATUS_OPTIONS.find((o) => o.value && o.value === text('answer_status'));
  return {
    q: text('q').trim(),
    answer_status: (status?.value || null) as 'WAITING' | 'ANSWERED' | null,
    from: text('from'),
    to: text('to'),
  };
}

export function questionFiltersQuery(filters: SellerQuestionFilters, returnTo?: string) {
  return Object.fromEntries(
    Object.entries({ ...filters, return_to: returnTo }).filter(([, value]) => value),
  );
}

// 질문 목록·상세에서는 같은 판매글 경로로만 복귀한다.
export function questionListReturnTo(value: unknown, saleId: string): string {
  const fallback = `/seller/sales/${saleId}/questions`;
  if (typeof value !== 'string') return fallback;
  return value.split('?')[0] === fallback ? value : fallback;
}
