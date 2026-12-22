import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type {
  ProductSaleRegisterRequest,
  ProductSaleReplaceRequest,
  SellerSaleEditSource,
  SellerSaleRegistrationResponse,
} from '../types';

// PRODUCT-03 · 상품·판매 통합 등록 (로컬 계약 및 백엔드 DTO 확인 2026-12-22)
export async function registerSellerSale(
  payload: ProductSaleRegisterRequest,
  signal?: AbortSignal,
): Promise<SellerSaleRegistrationResponse> {
  const response = await http.post<ApiResponse<SellerSaleRegistrationResponse>>(
    '/seller/sales',
    payload,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

// PRODUCT-05 · 상품·판매 통합 수정 (로컬 계약 및 백엔드 #152 DTO 확인 2026-12-22)
export async function replaceSellerSale(
  saleId: string,
  payload: ProductSaleReplaceRequest,
  signal?: AbortSignal,
): Promise<SellerSaleRegistrationResponse> {
  const response = await http.put<ApiResponse<SellerSaleRegistrationResponse>>(
    `/seller/sales/${encodeURIComponent(saleId)}`,
    payload,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

// 수정 화면 초기값 조회 (PUBLIC-03 상세 응답 + 판매자 확장 필드 optional 지원)
export async function fetchSaleForEdit(
  saleId: string,
  signal?: AbortSignal,
): Promise<SellerSaleEditSource> {
  const response = await http.get<ApiResponse<SellerSaleEditSource>>(
    `/sales/${encodeURIComponent(saleId)}`,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}
