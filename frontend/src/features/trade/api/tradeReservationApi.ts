import { http } from '../../../lib/http';
import type { ApiId, ApiPage, ApiResponse } from '../../../types/api';
import type {
  ConversationPerspective,
  MyTradeHistoryItem,
  TradeReservationConfirmRequest,
  TradeReservationMutationResult,
} from '../types';

export async function confirmTradeReservation(
  postId: ApiId,
  payload: TradeReservationConfirmRequest,
  signal?: AbortSignal,
): Promise<TradeReservationMutationResult> {
  const response = await http.post<ApiResponse<TradeReservationMutationResult>>(
    `/trade-posts/${encodeURIComponent(postId)}/reservations`,
    {
      conversation_id: payload.conversation_id,
      expected_latest_reservation_id: payload.expected_latest_reservation_id,
    },
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function cancelTradeReservation(
  reservationId: ApiId,
  signal?: AbortSignal,
): Promise<TradeReservationMutationResult> {
  const response = await http.post<ApiResponse<TradeReservationMutationResult>>(
    `/trade-reservations/${encodeURIComponent(reservationId)}/cancel`,
    undefined,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function completeTradeReservation(
  reservationId: ApiId,
  signal?: AbortSignal,
): Promise<TradeReservationMutationResult> {
  const response = await http.post<ApiResponse<TradeReservationMutationResult>>(
    `/trade-reservations/${encodeURIComponent(reservationId)}/complete`,
    undefined,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function fetchMyTradeHistories(
  params: {
    perspective?: ConversationPerspective;
    status?: string;
    page?: number;
    size?: number;
  } = {},
  signal?: AbortSignal,
): Promise<ApiPage<MyTradeHistoryItem>> {
  const response = await http.get<ApiResponse<ApiPage<MyTradeHistoryItem>>>('/me/trades', {
    params: {
      perspective: params.perspective ?? 'AUTHOR',
      status: params.status,
      page: params.page ?? 1,
      size: params.size ?? 50,
    },
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function fetchLatestReservationIdForPost(
  postId: ApiId,
  signal?: AbortSignal,
): Promise<ApiId | null> {
  const maxPages = 5;
  for (let page = 1; page <= maxPages; page += 1) {
    const result = await fetchMyTradeHistories({ perspective: 'AUTHOR', page, size: 50 }, signal);
    const matched = result.items.find((item) => item.post.id === postId);
    if (matched) {
      return matched.reservation.id;
    }
    if (!result.has_next) {
      break;
    }
  }
  return null;
}
