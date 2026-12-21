import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type { SaleCertificationView, SaleDetail, SaleNoticeView } from '../types';

export async function fetchSaleDetail(saleId: string, signal?: AbortSignal): Promise<SaleDetail> {
  const response = await http.get<ApiResponse<SaleDetail>>(`/sales/${encodeURIComponent(saleId)}`, {
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function fetchSaleNotice(
  saleId: string,
  signal?: AbortSignal,
): Promise<SaleNoticeView> {
  const response = await http.get<ApiResponse<SaleNoticeView>>(
    `/sales/${encodeURIComponent(saleId)}/notice`,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function fetchSaleCertification(
  saleId: string,
  signal?: AbortSignal,
): Promise<SaleCertificationView> {
  const response = await http.get<ApiResponse<SaleCertificationView>>(
    `/sales/${encodeURIComponent(saleId)}/certification`,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}
