import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type { ExploreSaleSummary } from '../../explore/types';
import type { ProductQuestion, ProductQuestionCounts, QuestionAnswer } from '../../ticketing/types';
import { dateRange } from '../utils/sellerListQuery';
import { validCounts, validSale } from './sellerSaleApi';

export interface SellerQuestionFilters {
  q: string;
  answer_status: 'WAITING' | 'ANSWERED' | null;
  from: string;
  to: string;
}
export interface DeletedSellerQuestion {
  id: string;
  author_id: string;
  created_at: string;
  deleted_at: string;
}
export interface SellerQuestionPage {
  items: ProductQuestion[];
  sale: ExploreSaleSummary;
  counts: ProductQuestionCounts;
  page: number;
  size: number;
  has_next: boolean;
}
const ID = /^[1-9]\d*$/;
const invalid = () => new Error('문의 응답을 확인할 수 없어요.');
function checkId(id: string) {
  if (!ID.test(id)) throw invalid();
}
export function isDeletedQuestion(
  question: ProductQuestion | DeletedSellerQuestion,
): question is DeletedSellerQuestion {
  return 'deleted_at' in question;
}
function validAnswer(answer: QuestionAnswer): boolean {
  return Boolean(
    answer &&
    typeof answer.id === 'string' &&
    ID.test(answer.id) &&
    typeof answer.body === 'string' &&
    typeof answer.created_at === 'string' &&
    typeof answer.updated_at === 'string',
  );
}
function validQuestion(question: ProductQuestion, saleId: string): boolean {
  return Boolean(
    question &&
    !('deleted_at' in question) &&
    typeof question.id === 'string' &&
    ID.test(question.id) &&
    question.sale_id === saleId &&
    typeof question.author?.nickname === 'string' &&
    typeof question.title === 'string' &&
    typeof question.body === 'string' &&
    typeof question.created_at === 'string' &&
    ((question.answer_status === 'WAITING' && question.current_answer === null) ||
      (question.answer_status === 'ANSWERED' && validAnswer(question.current_answer!))),
  );
}
// PRODUCT-08 · PDF 사본 2026-12-18, 로컬 대조 2026-12-22. 판매글 소유권은 서버가 확인한다.
export async function fetchSellerQuestions(
  saleId: string,
  filters: SellerQuestionFilters,
  page: number,
  signal: AbortSignal,
) {
  checkId(saleId);
  const response = await http.get<ApiResponse<SellerQuestionPage>>(
    `/seller/sales/${saleId}/questions`,
    {
      params: {
        q: filters.q || undefined,
        answer_status: filters.answer_status || undefined,
        ...dateRange(filters.from, filters.to),
        page,
        size: 20,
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
    !validCounts(data.counts, ['all', 'waiting', 'answered']) ||
    data.page !== page ||
    typeof data.has_next !== 'boolean' ||
    !data.items.every((q) => validQuestion(q, saleId))
  )
    throw invalid();
  return data;
}
// PRODUCT-09 · QA-06~08: docs/API/비공개 Q&A/seller-answer-contract.md (2026-12-22).
export async function fetchSellerQuestion(saleId: string, questionId: string, signal: AbortSignal) {
  checkId(saleId);
  checkId(questionId);
  const response = await http.get<ApiResponse<ProductQuestion | DeletedSellerQuestion>>(
    `/seller/sales/${saleId}/questions/${questionId}`,
    { signal, skipAuthHandler: true },
  );
  const data = response.data.data;
  if (!data || data.id !== questionId) throw invalid();
  if (isDeletedQuestion(data)) {
    if (
      typeof data.deleted_at !== 'string' ||
      typeof data.created_at !== 'string' ||
      typeof data.author_id !== 'string'
    )
      throw invalid();
    // 삭제 원문/답변 필드는 예기치 않게 전달되어도 화면 데이터에 남기지 않는다.
    return {
      id: data.id,
      author_id: data.author_id,
      created_at: data.created_at,
      deleted_at: data.deleted_at,
    };
  }
  if (!validQuestion(data, saleId)) throw invalid();
  return data;
}
export async function saveSellerAnswer(
  questionId: string,
  answerId: string | null,
  body: string,
  signal: AbortSignal,
) {
  checkId(questionId);
  if (answerId) checkId(answerId);
  const payload = { body: body.trim() };
  if (!payload.body || payload.body.length > 2000)
    throw new Error('답변은 1~2000자로 입력해 주세요.');
  const config = { signal, skipAuthHandler: true };
  if (answerId) {
    const response = await http.patch<ApiResponse<QuestionAnswer & { question_id: string }>>(
      `/seller/answers/${answerId}`,
      payload,
      config,
    );
    const data = response.data.data;
    if (data?.id !== answerId || data.question_id !== questionId || !validAnswer(data))
      throw invalid();
  } else {
    const response = await http.post<
      ApiResponse<{ question_id: string; current_answer: QuestionAnswer; answer_status: string }>
    >(`/seller/questions/${questionId}/answers`, payload, config);
    const data = response.data.data;
    if (
      data?.question_id !== questionId ||
      data.answer_status !== 'ANSWERED' ||
      !validAnswer(data.current_answer)
    )
      throw invalid();
  }
}
export async function deleteSellerAnswer(answerId: string, signal: AbortSignal) {
  checkId(answerId);
  await http.delete(`/seller/answers/${answerId}`, { signal, skipAuthHandler: true });
}
