import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type {
  FetchMyOrdersParams,
  FetchMyOrdersResponse,
  FetchOrderDetailResponse,
  OrderDetail,
  OrderListPage,
  OrderResult,
  RecheckOrderResultResponse,
} from '../types';

export async function fetchMyOrders(
  params: FetchMyOrdersParams = {},
  signal?: AbortSignal,
): Promise<FetchMyOrdersResponse> {
  const query: Record<string, string | number> = {
    page: params.page ?? 1,
    size: params.size ?? 20,
  };
  if (params.status) {
    query.status = params.status;
  }
  if (params.from) {
    query.from = params.from;
  }
  if (params.to) {
    query.to = params.to;
  }

  const response = await http.get<ApiResponse<OrderListPage>>('/me/orders', {
    params: query,
    signal,
    skipAuthHandler: true,
  });

  return {
    data: response.data.data,
    serverTime: response.data.meta.server_time,
  };
}

export async function fetchOrderDetail(
  orderId: string,
  signal?: AbortSignal,
): Promise<FetchOrderDetailResponse> {
  const response = await http.get<ApiResponse<OrderDetail>>(
    `/orders/${encodeURIComponent(orderId)}`,
    {
      signal,
      skipAuthHandler: true,
    },
  );

  return {
    order: response.data.data,
    serverTime: response.data.meta.server_time,
  };
}

export async function recheckOrderPaymentResult(
  orderId: string,
  signal?: AbortSignal,
): Promise<RecheckOrderResultResponse> {
  const response = await http.post<ApiResponse<OrderResult>>(
    `/orders/${encodeURIComponent(orderId)}/payment-result`,
    undefined,
    {
      signal,
      skipAuthHandler: true,
    },
  );

  return {
    data: response.data.data,
    httpStatus: response.status,
    serverTime: response.data.meta.server_time,
  };
}
