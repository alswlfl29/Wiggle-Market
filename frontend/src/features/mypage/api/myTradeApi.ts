import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type {
  MyTradeHistoryPage,
  MyTradeHistoryQuery,
  MyTradePostPage,
  MyTradePostQuery,
} from '../types';

export async function fetchMyTradePosts(
  query: MyTradePostQuery = {},
  signal?: AbortSignal,
): Promise<MyTradePostPage> {
  const params: Record<string, string | number> = {
    page: query.page ?? 1,
    size: query.size ?? 20,
  };
  const trimmedQ = query.q?.trim();
  if (trimmedQ) {
    params.q = trimmedQ;
  }
  if (query.status) {
    params.status = query.status;
  }

  const response = await http.get<ApiResponse<MyTradePostPage>>('/me/trade-posts', {
    params,
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function fetchMyTrades(
  query: MyTradeHistoryQuery,
  signal?: AbortSignal,
): Promise<MyTradeHistoryPage> {
  const params: Record<string, string | number> = {
    perspective: query.perspective,
    page: query.page ?? 1,
    size: query.size ?? 20,
  };
  if (query.status) {
    params.status = query.status;
  }

  const response = await http.get<ApiResponse<MyTradeHistoryPage>>('/me/trades', {
    params,
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}
