import type { ApiId } from '../../types/api';
import type {
  ConversationDetail,
  ConversationMessageSummary,
  ConversationPerspective,
  ConversationPostSummary,
  ConversationReservationScope,
  ConversationSummary,
  MyTradePostItem,
  TradeStatus,
} from '../trade/types';

export type {
  ConversationDetail,
  ConversationMessageSummary,
  ConversationPerspective,
  ConversationPostSummary,
  ConversationReservationScope,
  ConversationSummary,
  MyTradePostItem,
  TradeStatus,
};

export interface FetchMyTradePostsParams {
  q?: string;
  status?: TradeStatus;
  page?: number;
  size?: number;
}

export interface FetchMyConversationsParams {
  perspective: ConversationPerspective;
  post_id?: ApiId;
  q?: string;
  page?: number;
  size?: number;
}

export type MessageListErrorKind =
  'UNAUTHENTICATED' | 'FORBIDDEN' | 'NOT_FOUND' | 'NETWORK_OR_SERVER';

export interface MessageListErrorState {
  kind: MessageListErrorKind;
  title: string;
  description: string;
  actionLabel: string;
}

export interface ReservationScopeMap {
  [conversationId: string]: ConversationReservationScope;
}
