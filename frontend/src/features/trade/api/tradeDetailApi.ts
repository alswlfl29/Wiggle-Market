import { http } from '../../../lib/http';
import type { ApiPage, ApiResponse } from '../../../types/api';
import type {
  ConversationDetail,
  ConversationPerspective,
  ConversationSummary,
  TradeDetail,
} from '../types';

export async function fetchTradeDetail(postId: string, signal?: AbortSignal): Promise<TradeDetail> {
  const response = await http.get<ApiResponse<TradeDetail>>(
    `/trade-posts/${encodeURIComponent(postId)}`,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function createOrGetTradeConversation(
  postId: string,
  signal?: AbortSignal,
): Promise<ConversationDetail> {
  const response = await http.post<ApiResponse<ConversationDetail>>(
    `/trade-posts/${encodeURIComponent(postId)}/conversations`,
    undefined,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}

export async function fetchMyTradeConversations(
  postId: string,
  perspective: ConversationPerspective,
  signal?: AbortSignal,
): Promise<ApiPage<ConversationSummary>> {
  const response = await http.get<ApiResponse<ApiPage<ConversationSummary>>>('/me/conversations', {
    params: {
      perspective,
      post_id: postId,
      page: 1,
      size: 1,
    },
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function fetchConversationDetail(
  conversationId: string,
  signal?: AbortSignal,
): Promise<ConversationDetail> {
  const response = await http.get<ApiResponse<ConversationDetail>>(
    `/conversations/${encodeURIComponent(conversationId)}`,
    {
      signal,
      skipAuthHandler: true,
    },
  );
  return response.data.data;
}
