import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type {
  ConfirmPaymentRequest,
  CreateOrderRequest,
  FetchMyOrdersParams,
  FetchMyOrdersResponse,
  FetchOrderDetailResponse,
  FetchPaymentSessionResponse,
  OrderDetail,
  OrderListPage,
  OrderResult,
  PaymentActionResultResponse,
  PaymentInterruptionRequest,
  PaymentSession,
  RecheckOrderResultResponse,
} from '../types';

// ORDER-01/02: 응답이 불명확하면 화면에서 기존 UUID 조회를 먼저 수행한다.
export async function createOrder(payload: CreateOrderRequest): Promise<OrderResult> {
  const response = await http.post<ApiResponse<OrderResult>>('/orders', payload, {
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function fetchOrderByRequestId(requestId: string): Promise<OrderResult> {
  const response = await http.get<ApiResponse<OrderResult>>(
    `/orders/by-request/${encodeURIComponent(requestId)}`,
    { skipAuthHandler: true },
  );
  return response.data.data;
}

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

export async function fetchPaymentSession(
  orderId: string,
  signal?: AbortSignal,
): Promise<FetchPaymentSessionResponse> {
  const response = await http.get<ApiResponse<PaymentSession>>(
    `/orders/${encodeURIComponent(orderId)}/payment-session`,
    {
      signal,
      skipAuthHandler: true,
    },
  );

  return {
    session: response.data.data,
    serverTime: response.data.meta.server_time,
  };
}

export async function confirmOrderPayment(
  orderId: string,
  payload: ConfirmPaymentRequest,
  signal?: AbortSignal,
): Promise<PaymentActionResultResponse> {
  const response = await http.post<ApiResponse<OrderResult>>(
    `/orders/${encodeURIComponent(orderId)}/payment-confirmation`,
    payload,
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

export async function reportOrderPaymentInterruption(
  orderId: string,
  payload?: PaymentInterruptionRequest,
  signal?: AbortSignal,
): Promise<PaymentActionResultResponse> {
  const response = await http.post<ApiResponse<OrderResult>>(
    `/orders/${encodeURIComponent(orderId)}/payment-interruption`,
    payload ?? {},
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

// ORDER-09: 구매자 전체 취소 확정 요청 (요청 본문 없음)
export async function cancelOrder(
  orderId: string,
  signal?: AbortSignal,
): Promise<PaymentActionResultResponse> {
  const response = await http.post<ApiResponse<OrderResult>>(
    `/orders/${encodeURIComponent(orderId)}/cancellation`,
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
