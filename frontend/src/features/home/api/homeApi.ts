import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import { isApiError } from '../../../types/apiError';
import type { HomeCategoryItem, HomeCategoryListData, HomeData, HomeViewerProfile } from '../types';

export interface FetchHomeParams {
  regionId?: string | null;
  categoryId?: string | null;
}

export interface FetchHomeResult {
  data: HomeData;
  serverTime: string;
}

export async function fetchHome(
  params: FetchHomeParams = {},
  signal?: AbortSignal,
): Promise<FetchHomeResult> {
  const query: Record<string, string> = {};
  if (params.regionId) {
    query.region_id = params.regionId;
  }
  if (params.categoryId) {
    query.category_id = params.categoryId;
  }

  const response = await http.get<ApiResponse<HomeData>>('/home', {
    params: query,
    signal,
    skipAuthHandler: true,
  });

  const payload = response.data.data;
  return {
    data: {
      today_sales: Array.isArray(payload?.today_sales) ? payload.today_sales : [],
      upcoming_sales: Array.isArray(payload?.upcoming_sales) ? payload.upcoming_sales : [],
      nearby_trades: Array.isArray(payload?.nearby_trades) ? payload.nearby_trades : [],
    },
    serverTime: response.data.meta.server_time,
  };
}

export async function fetchViewerProfile(signal?: AbortSignal): Promise<HomeViewerProfile | null> {
  try {
    const response = await http.get<ApiResponse<HomeViewerProfile>>('/me', {
      signal,
      skipAuthHandler: true,
    });
    return response.data.data ?? null;
  } catch (error) {
    if (isApiError(error) && (error.isUnauthorized || error.status === 403)) {
      return null;
    }
    throw error;
  }
}

export async function fetchHomeCategories(signal?: AbortSignal): Promise<HomeCategoryItem[]> {
  const response = await http.get<ApiResponse<HomeCategoryListData>>('/categories', {
    signal,
    skipAuthHandler: true,
  });
  const items = response.data.data?.items;
  if (!Array.isArray(items)) {
    return [];
  }
  return [...items]
    .sort((a, b) => a.display_order - b.display_order)
    .map((item) => ({
      ...item,
      children: Array.isArray(item.children)
        ? [...item.children].sort((a, b) => a.display_order - b.display_order)
        : [],
    }));
}
