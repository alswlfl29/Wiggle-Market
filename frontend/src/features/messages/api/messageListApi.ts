import { http } from '../../../lib/http';
import type { ApiPage, ApiResponse } from '../../../types/api';
import type {
  ConversationDetail,
  ConversationSummary,
  FetchMyConversationsParams,
  FetchMyTradePostsParams,
  MyTradePostItem,
} from '../types';

export async function fetchMyTradePosts(
  params: FetchMyTradePostsParams = {},
  signal?: AbortSignal,
): Promise<ApiPage<MyTradePostItem>> {
  const query: Record<string, string | number> = {
    page: params.page ?? 1,
    size: params.size ?? 20,
  };
  const trimmedQ = params.q?.trim();
  if (trimmedQ) {
    query.q = trimmedQ;
  }
  if (params.status) {
    query.status = params.status;
  }

  const response = await http.get<ApiResponse<ApiPage<MyTradePostItem>>>('/me/trade-posts', {
    params: query,
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function fetchMyConversations(
  params: FetchMyConversationsParams,
  signal?: AbortSignal,
): Promise<ApiPage<ConversationSummary>> {
  const query: Record<string, string | number> = {
    perspective: params.perspective,
    page: params.page ?? 1,
    size: params.size ?? 20,
  };
  const trimmedPostId = params.post_id?.trim();
  if (trimmedPostId) {
    query.post_id = trimmedPostId;
  }
  const trimmedQ = params.q?.trim();
  if (trimmedQ) {
    query.q = trimmedQ;
  }

  const response = await http.get<ApiResponse<ApiPage<ConversationSummary>>>('/me/conversations', {
    params: query,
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
