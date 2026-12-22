import { http } from '../../../lib/http';
import type { ApiPage, ApiResponse } from '../../../types/api';
import type {
  MyTradePostItem,
  TradeDetail,
  TradeFileSummary,
  TradePostCreateRequest,
  TradePostUpdateRequest,
  TradeRegion,
} from '../types';

export async function createTradePost(
  payload: TradePostCreateRequest,
  signal?: AbortSignal,
): Promise<TradeDetail> {
  const response = await http.post<ApiResponse<TradeDetail>>('/trade-posts', payload, {
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function updateTradePost(
  postId: string,
  payload: TradePostUpdateRequest,
  signal?: AbortSignal,
): Promise<TradeDetail> {
  const response = await http.patch<ApiResponse<TradeDetail>>(
    `/trade-posts/${encodeURIComponent(postId)}`,
    payload,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function deleteTradePost(postId: string, signal?: AbortSignal): Promise<void> {
  await http.delete(`/trade-posts/${encodeURIComponent(postId)}`, {
    signal,
    skipAuthHandler: true,
  });
}

export async function uploadTradeImage(
  file: File,
  signal?: AbortSignal,
): Promise<TradeFileSummary> {
  const formData = new FormData();
  formData.append('file', file);
  formData.append('purpose', 'TRADE_IMAGE');

  const response = await http.post<ApiResponse<TradeFileSummary>>('/files', formData, {
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function resolveTradeRegion(
  regionCode: string,
  level: 'SIGUNGU' | 'DONG',
  signal?: AbortSignal,
): Promise<TradeRegion> {
  const response = await http.post<ApiResponse<TradeRegion>>(
    '/regions/resolve',
    {
      region_code: regionCode,
      level,
    },
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function fetchMyTradePosts(
  params: { q?: string; page?: number; size?: number } = {},
  signal?: AbortSignal,
): Promise<ApiPage<MyTradePostItem>> {
  const response = await http.get<ApiResponse<ApiPage<MyTradePostItem>>>('/me/trade-posts', {
    params: {
      page: params.page ?? 1,
      size: params.size ?? 10,
      ...(params.q ? { q: params.q } : {}),
    },
    signal,
    skipAuthHandler: true,
  });
  const payload = response.data.data;
  return {
    items: Array.isArray(payload?.items) ? payload.items : [],
    page: typeof payload?.page === 'number' ? payload.page : (params.page ?? 1),
    size: typeof payload?.size === 'number' ? payload.size : (params.size ?? 10),
    has_next: Boolean(payload?.has_next),
  };
}
