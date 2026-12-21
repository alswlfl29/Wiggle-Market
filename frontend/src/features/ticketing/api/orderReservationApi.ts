import { CSRF_COOKIE_NAME, CSRF_HEADER_NAME, http, readCookie } from '../../../lib/http';
import type { ApiResponse, ApiTimestamp } from '../../../types/api';
import type { CreateOrderReservationRequest, OrderReservation } from '../types';

export interface CreateOrderReservationResult {
  reservation: OrderReservation;
  serverTime: ApiTimestamp | null;
}

export async function createOrderReservation(
  payload: CreateOrderReservationRequest,
  signal?: AbortSignal,
): Promise<CreateOrderReservationResult> {
  const response = await http.post<ApiResponse<OrderReservation>>('/order-reservations', payload, {
    signal,
  });

  return {
    reservation: response.data.data,
    serverTime: response.data.meta?.server_time ?? null,
  };
}

export async function releaseOrderReservation(
  reservationId: string,
  signal?: AbortSignal,
): Promise<OrderReservation> {
  const response = await http.delete<ApiResponse<OrderReservation>>(
    `/order-reservations/${encodeURIComponent(reservationId)}`,
    { signal },
  );

  return response.data.data;
}

export function releaseOrderReservationKeepalive(reservationId: string): void {
  if (typeof fetch !== 'function' || !reservationId) {
    return;
  }

  const baseUrl = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/$/, '');
  const url = `${baseUrl}/order-reservations/${encodeURIComponent(reservationId)}`;
  const headers: Record<string, string> = {
    Accept: 'application/json',
  };

  const csrfToken = readCookie(CSRF_COOKIE_NAME);
  if (csrfToken) {
    headers[CSRF_HEADER_NAME] = csrfToken;
  }

  try {
    void fetch(url, {
      method: 'DELETE',
      credentials: 'include',
      keepalive: true,
      headers,
    }).catch(() => {
      // 비정상 이탈 시 best-effort 해제이며, 실패해도 서버 30분 만료 워커가 회수한다.
    });
  } catch {
    // 브라우저 환경에서 keepalive 호출이 불가해도 이탈을 막지 않는다.
  }
}
