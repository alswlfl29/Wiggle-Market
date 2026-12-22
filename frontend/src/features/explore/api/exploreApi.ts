import { http } from '../../../lib/http';
import type { ApiPage, ApiResponse } from '../../../types/api';
import type {
  ExploreCategoryItem,
  ExploreRegionItem,
  ExploreSaleSummary,
  ExploreTradeSummary,
  SaleListFilters,
  TradeListFilters,
} from '../types';
import { buildSaleApiParams, buildTradeApiParams } from '../utils/listQuery';

export interface ExplorePageResult<T> {
  data: ApiPage<T>;
  serverTime: string;
}

export async function fetchTradePosts(
  filters: TradeListFilters,
  page: number,
  size: number,
  signal?: AbortSignal,
): Promise<ExplorePageResult<ExploreTradeSummary>> {
  const response = await http.get<ApiResponse<ApiPage<ExploreTradeSummary>>>('/trade-posts', {
    params: buildTradeApiParams(filters, page, size),
    signal,
    skipAuthHandler: true,
  });

  const payload = response.data.data;
  return {
    data: {
      items: Array.isArray(payload?.items) ? payload.items : [],
      page: typeof payload?.page === 'number' ? payload.page : page,
      size: typeof payload?.size === 'number' ? payload.size : size,
      has_next: Boolean(payload?.has_next),
    },
    serverTime: response.data.meta.server_time,
  };
}

export async function fetchSales(
  filters: SaleListFilters,
  page: number,
  size: number,
  signal?: AbortSignal,
): Promise<ExplorePageResult<ExploreSaleSummary>> {
  const response = await http.get<ApiResponse<ApiPage<ExploreSaleSummary>>>('/sales', {
    params: buildSaleApiParams(filters, page, size),
    signal,
    skipAuthHandler: true,
  });

  const payload = response.data.data;
  return {
    data: {
      items: Array.isArray(payload?.items) ? payload.items : [],
      page: typeof payload?.page === 'number' ? payload.page : page,
      size: typeof payload?.size === 'number' ? payload.size : size,
      has_next: Boolean(payload?.has_next),
    },
    serverTime: response.data.meta.server_time,
  };
}

export async function fetchExploreCategories(signal?: AbortSignal): Promise<ExploreCategoryItem[]> {
  const response = await http.get<ApiResponse<{ items: ExploreCategoryItem[] }>>('/categories', {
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

export async function fetchExploreRegions(
  parentId?: string | null,
  signal?: AbortSignal,
): Promise<ExploreRegionItem[]> {
  const params: Record<string, string> = {};
  if (parentId) {
    params.parent_id = parentId;
  }
  const response = await http.get<ApiResponse<{ items: ExploreRegionItem[] }>>('/regions', {
    params,
    signal,
    skipAuthHandler: true,
  });
  const items = response.data.data?.items;
  return Array.isArray(items) ? items : [];
}
