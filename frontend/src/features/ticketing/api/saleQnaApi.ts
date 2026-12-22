import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type {
  CreateProductQuestionRequest,
  FetchMyProductQuestionsParams,
  MyProductQuestionsPage,
  ProductQuestion,
  UpdateProductQuestionRequest,
} from '../types';

export async function fetchMyProductQuestions(
  saleId: string,
  params: FetchMyProductQuestionsParams = {},
  signal?: AbortSignal,
): Promise<MyProductQuestionsPage> {
  const response = await http.get<ApiResponse<MyProductQuestionsPage>>(
    `/sales/${encodeURIComponent(saleId)}/my-questions`,
    {
      params,
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function createProductQuestion(
  saleId: string,
  payload: CreateProductQuestionRequest,
  signal?: AbortSignal,
): Promise<ProductQuestion> {
  const response = await http.post<ApiResponse<ProductQuestion>>(
    `/sales/${encodeURIComponent(saleId)}/questions`,
    payload,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function fetchProductQuestionDetail(
  questionId: string,
  signal?: AbortSignal,
): Promise<ProductQuestion> {
  const response = await http.get<ApiResponse<ProductQuestion>>(
    `/questions/${encodeURIComponent(questionId)}`,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function updateProductQuestion(
  questionId: string,
  payload: UpdateProductQuestionRequest,
  signal?: AbortSignal,
): Promise<ProductQuestion> {
  const response = await http.patch<ApiResponse<ProductQuestion>>(
    `/questions/${encodeURIComponent(questionId)}`,
    payload,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function deleteProductQuestion(
  questionId: string,
  signal?: AbortSignal,
): Promise<void> {
  await http.delete(`/questions/${encodeURIComponent(questionId)}`, {
    signal,
    skipAuthHandler: true,
  });
}
