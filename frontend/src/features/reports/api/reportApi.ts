import { http } from '../../../lib/http';
import type { ApiId, ApiResponse } from '../../../types/api';
import type {
  CreateReportRequest,
  CreateReportResponse,
  MyReportItem,
  MyReportListQuery,
  MyReportPage,
} from '../types';

export async function createReport(
  payload: CreateReportRequest,
  signal?: AbortSignal,
): Promise<CreateReportResponse> {
  const response = await http.post<ApiResponse<CreateReportResponse>>('/reports', payload, {
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function fetchMyReports(
  query: MyReportListQuery = {},
  signal?: AbortSignal,
): Promise<MyReportPage> {
  const params: Record<string, number> = {
    page: query.page ?? 1,
    size: query.size ?? 20,
  };

  const response = await http.get<ApiResponse<MyReportPage>>('/me/reports', {
    params,
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function fetchMyReportDetail(
  reportId: ApiId,
  signal?: AbortSignal,
): Promise<MyReportItem> {
  const response = await http.get<ApiResponse<MyReportItem>>(
    `/me/reports/${encodeURIComponent(reportId)}`,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}
