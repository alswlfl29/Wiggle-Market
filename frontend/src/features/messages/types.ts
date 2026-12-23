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

export interface Message extends ConversationMessageSummary {
  kind: 'USER' | 'SYSTEM';
  body: string;
  system_event: 'RESERVED' | 'CANCELLED' | 'COMPLETED' | null;
  client_request_id?: string;
}

export interface MessageHistory {
  items: Message[];
  has_more: boolean;
  next_after_sequence: string;
  next_before_sequence: string | null;
  last_sequence: string;
}
