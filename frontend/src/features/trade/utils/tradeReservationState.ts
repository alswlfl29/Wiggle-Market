import { isApiError } from '../../../types/apiError';
import type { ApiId } from '../../../types/api';
import type {
  ConversationDetail,
  ConversationMessageSummary,
  TradeReservationMutationResult,
  TradeStatus,
} from '../types';

export interface TradeReservationErrorInfo {
  kind:
    | 'UNAUTHENTICATED'
    | 'FORBIDDEN'
    | 'NOT_FOUND'
    | 'PRECONDITION_FAILED'
    | 'ALREADY_RESERVED'
    | 'ALREADY_COMPLETED'
    | 'RESERVATION_CANCELLED'
    | 'STATE_CONFLICT'
    | 'INVALID_INPUT'
    | 'GENERIC';
  title: string;
  description: string;
  shouldReload: boolean;
}

export type ConversationTradePanelMode =
  | 'AUTHOR_CAN_CONFIRM'
  | 'AUTHOR_RESERVED_THIS'
  | 'AUTHOR_RESERVED_OTHER'
  | 'AUTHOR_COMPLETED'
  | 'BUYER_AVAILABLE'
  | 'BUYER_RESERVED_THIS'
  | 'BUYER_RESERVED_OTHER'
  | 'BUYER_COMPLETED'
  | 'DELETED_POST';

export interface ConversationTradePanelState {
  mode: ConversationTradePanelMode;
  isAuthorActionsAllowed: boolean;
  canConfirm: boolean;
  canCancel: boolean;
  canComplete: boolean;
  reservationId: ApiId | null;
}

const latestReservationIdByPost = new Map<ApiId, ApiId>();
const lastFeedbackByConversation = new Map<
  ApiId,
  { tone: 'positive' | 'normal'; message: string }
>();

export function compareNumericString(
  a: string | null | undefined,
  b: string | null | undefined,
): number {
  const left = normalizePositiveNumeric(a);
  const right = normalizePositiveNumeric(b);
  if (left === right) {
    return 0;
  }
  if (left === null) {
    return -1;
  }
  if (right === null) {
    return 1;
  }
  if (left < right) {
    return -1;
  }
  return 1;
}

function normalizePositiveNumeric(raw: string | null | undefined): bigint | null {
  if (!raw) {
    return null;
  }
  const trimmed = raw.trim();
  if (!/^[0-9]+$/.test(trimmed)) {
    return null;
  }
  try {
    return BigInt(trimmed);
  } catch {
    return null;
  }
}

export function pickNewerId(
  current: ApiId | null | undefined,
  candidate: ApiId | null | undefined,
): ApiId | null {
  if (!candidate) {
    return current ?? null;
  }
  if (!current) {
    return candidate;
  }
  return compareNumericString(candidate, current) >= 0 ? candidate : current;
}

export function recordLatestReservationId(
  postId: ApiId,
  reservationId: ApiId | null | undefined,
): void {
  if (!postId || !reservationId) {
    return;
  }
  const existing = latestReservationIdByPost.get(postId) ?? null;
  const next = pickNewerId(existing, reservationId);
  if (next) {
    latestReservationIdByPost.set(postId, next);
  }
}

export function getCachedLatestReservationId(postId: ApiId): ApiId | null {
  return latestReservationIdByPost.get(postId) ?? null;
}

export function resolveExpectedLatestReservationId(
  postId: ApiId,
  fetchedLatestId: ApiId | null | undefined,
): ApiId | null {
  const cached = getCachedLatestReservationId(postId);
  const resolved = pickNewerId(cached, fetchedLatestId);
  if (resolved) {
    latestReservationIdByPost.set(postId, resolved);
  }
  return resolved;
}

export function setConversationTradeFeedback(
  conversationId: ApiId,
  tone: 'positive' | 'normal',
  message: string,
): void {
  lastFeedbackByConversation.set(conversationId, { tone, message });
}

export function consumeConversationTradeFeedback(
  conversationId: ApiId,
): { tone: 'positive' | 'normal'; message: string } | null {
  const entry = lastFeedbackByConversation.get(conversationId) ?? null;
  if (entry) {
    lastFeedbackByConversation.delete(conversationId);
  }
  return entry;
}

export function clearTradeReservationSyncCache(): void {
  latestReservationIdByPost.clear();
  lastFeedbackByConversation.clear();
}

/**
 * 오래된 응답이나 후속 상태 변화로 인해 현재 상태를 되돌리지 않도록 방어적으로 병합한다.
 */
export function applyReservationMutationSafely(
  current: ConversationDetail,
  result: TradeReservationMutationResult,
): ConversationDetail {
  const currentReservationId = current.reservation?.id ?? null;
  const incomingReservationId = result.reservation.id;
  const incomingSeq = result.system_message?.sequence_no;

  // 최신 예약 이력 ID는 단조 증가로 항상 기록
  recordLatestReservationId(current.post.id, incomingReservationId);

  // 1. 이미 거래 완료된 상태는 어떤 오래된 응답으로도 되돌리지 않는다.
  if (current.post.status === 'COMPLETED' && result.post_status !== 'COMPLETED') {
    return current;
  }

  // 2. 더 최신 예약 ID가 이미 반영돼 있으면 이전 예약의 지연 응답을 무시한다.
  if (
    currentReservationId &&
    compareNumericString(incomingReservationId, currentReservationId) < 0
  ) {
    return current;
  }

  // 3. 이미 더 큰 sequence_no가 반영돼 있고, 더 새로운 예약도 아니라면 오래된 응답을 무시한다.
  if (
    incomingSeq &&
    current.last_sequence &&
    compareNumericString(incomingSeq, current.last_sequence) < 0 &&
    compareNumericString(incomingReservationId, currentReservationId) <= 0
  ) {
    return current;
  }

  const nextStatus: TradeStatus = result.post_status;
  const nextLastSequence =
    incomingSeq && compareNumericString(incomingSeq, current.last_sequence) > 0
      ? incomingSeq
      : current.last_sequence;

  // 취소 재전송(멱등)인데 후속 예약이 이미 존재해 post_status가 AVAILABLE이 아니면 현재 예약을 덮어쓰지 않는다.
  if (result.reservation.status === 'CANCELLED' && nextStatus !== 'AVAILABLE') {
    return {
      ...current,
      post: {
        ...current.post,
        status: nextStatus,
      },
      last_sequence: nextLastSequence,
    };
  }

  if (nextStatus === 'AVAILABLE') {
    return {
      ...current,
      post: {
        ...current.post,
        status: 'AVAILABLE',
      },
      reservation: null,
      can_confirm: true,
      can_cancel: false,
      can_complete: false,
      last_message: result.system_message ?? current.last_message,
      last_message_at: result.system_message?.created_at ?? current.last_message_at,
      last_sequence: nextLastSequence,
    };
  }

  if (nextStatus === 'RESERVED') {
    return {
      ...current,
      post: {
        ...current.post,
        status: 'RESERVED',
      },
      reservation: {
        id: result.reservation.id,
        post_id: result.reservation.post_id,
        scope: 'THIS_CONVERSATION',
        reserved_member: result.reservation.reserved_member ?? current.other_member,
        status: result.reservation.status,
        created_at: result.reservation.created_at,
        ended_at: result.reservation.ended_at,
      },
      can_confirm: false,
      can_cancel: true,
      can_complete: true,
      last_message: result.system_message ?? current.last_message,
      last_message_at: result.system_message?.created_at ?? current.last_message_at,
      last_sequence: nextLastSequence,
    };
  }

  // COMPLETED
  return {
    ...current,
    post: {
      ...current.post,
      status: 'COMPLETED',
    },
    reservation: {
      id: result.reservation.id,
      post_id: result.reservation.post_id,
      scope: 'THIS_CONVERSATION',
      reserved_member: result.reservation.reserved_member ?? current.other_member,
      status: 'COMPLETED',
      created_at: result.reservation.created_at,
      ended_at: result.reservation.ended_at,
    },
    can_confirm: false,
    can_cancel: false,
    can_complete: false,
    last_message: result.system_message ?? current.last_message,
    last_message_at: result.system_message?.created_at ?? current.last_message_at,
    last_sequence: nextLastSequence,
  };
}

export function mergeConversationMessages(
  existing: ConversationMessageSummary[],
  incoming: ConversationMessageSummary[],
): ConversationMessageSummary[] {
  const byKey = new Map<string, ConversationMessageSummary>();
  for (const item of existing) {
    byKey.set(item.id || `seq:${item.sequence_no}`, item);
  }
  for (const item of incoming) {
    byKey.set(item.id || `seq:${item.sequence_no}`, item);
  }
  return Array.from(byKey.values()).sort((a, b) =>
    compareNumericString(a.sequence_no, b.sequence_no),
  );
}

export function resolveConversationTradePanelState(
  conversation: ConversationDetail,
  isAuthor: boolean,
): ConversationTradePanelState {
  if (conversation.post.deleted) {
    return {
      mode: 'DELETED_POST',
      isAuthorActionsAllowed: false,
      canConfirm: false,
      canCancel: false,
      canComplete: false,
      reservationId: null,
    };
  }

  const status = conversation.post.status;
  const reservation = conversation.reservation ?? null;
  const isThisConversation = reservation?.scope === 'THIS_CONVERSATION';
  const reservationId = isThisConversation ? (reservation?.id ?? null) : null;

  if (isAuthor) {
    if (status === 'AVAILABLE') {
      return {
        mode: 'AUTHOR_CAN_CONFIRM',
        isAuthorActionsAllowed: true,
        canConfirm: Boolean(conversation.can_confirm),
        canCancel: false,
        canComplete: false,
        reservationId: null,
      };
    }
    if (status === 'RESERVED') {
      if (isThisConversation) {
        return {
          mode: 'AUTHOR_RESERVED_THIS',
          isAuthorActionsAllowed: true,
          canConfirm: false,
          canCancel: Boolean(conversation.can_cancel && reservationId),
          canComplete: Boolean(conversation.can_complete && reservationId),
          reservationId,
        };
      }
      return {
        mode: 'AUTHOR_RESERVED_OTHER',
        isAuthorActionsAllowed: true,
        canConfirm: false,
        canCancel: false,
        canComplete: false,
        reservationId: null,
      };
    }
    return {
      mode: 'AUTHOR_COMPLETED',
      isAuthorActionsAllowed: true,
      canConfirm: false,
      canCancel: false,
      canComplete: false,
      reservationId,
    };
  }

  // 구매자(상대방)는 어떤 상태에서도 직접 확정·취소·완료할 수 없다.
  if (status === 'AVAILABLE') {
    return {
      mode: 'BUYER_AVAILABLE',
      isAuthorActionsAllowed: false,
      canConfirm: false,
      canCancel: false,
      canComplete: false,
      reservationId: null,
    };
  }
  if (status === 'RESERVED') {
    return {
      mode: isThisConversation ? 'BUYER_RESERVED_THIS' : 'BUYER_RESERVED_OTHER',
      isAuthorActionsAllowed: false,
      canConfirm: false,
      canCancel: false,
      canComplete: false,
      reservationId: null,
    };
  }
  return {
    mode: 'BUYER_COMPLETED',
    isAuthorActionsAllowed: false,
    canConfirm: false,
    canCancel: false,
    canComplete: false,
    reservationId: null,
  };
}

export function resolveTradeReservationError(error: unknown): TradeReservationErrorInfo {
  if (!isApiError(error)) {
    return {
      kind: 'GENERIC',
      title: '거래 상태를 변경하지 못했어요',
      description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
      shouldReload: false,
    };
  }

  if (error.status === 401 || error.code === 'UNAUTHENTICATED' || error.code === 'TOKEN_EXPIRED') {
    return {
      kind: 'UNAUTHENTICATED',
      title: '로그인이 필요해요',
      description: '일반 회원으로 로그인한 뒤 다시 시도해 주세요.',
      shouldReload: false,
    };
  }

  if (error.status === 403 || error.code === 'FORBIDDEN') {
    return {
      kind: 'FORBIDDEN',
      title: '거래 상태를 변경할 권한이 없어요',
      description: '일반 회원 작성자만 거래 상태를 변경할 수 있어요.',
      shouldReload: false,
    };
  }

  if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
    return {
      kind: 'NOT_FOUND',
      title: '작성자만 거래 상태를 변경할 수 있어요',
      description:
        error.message ||
        '권한이 없거나 게시글·예약 정보가 변경되었어요. 최신 상태를 확인해 주세요.',
      shouldReload: true,
    };
  }

  if (error.code === 'RESERVATION_PRECONDITION_FAILED') {
    return {
      kind: 'PRECONDITION_FAILED',
      title: '예약 이력이 변경되었어요',
      description:
        '다른 예약 또는 취소 내역이 반영되어 최신 상태를 다시 불러왔어요. 현재 상태를 확인한 뒤 다시 진행해 주세요.',
      shouldReload: true,
    };
  }

  if (error.code === 'ALREADY_RESERVED') {
    return {
      kind: 'ALREADY_RESERVED',
      title: '이미 다른 대화 상대와 예약 중이에요',
      description: '중복으로 예약할 수 없어요. 최신 거래 상태를 확인해 주세요.',
      shouldReload: true,
    };
  }

  if (error.code === 'RESERVATION_ALREADY_COMPLETED') {
    return {
      kind: 'ALREADY_COMPLETED',
      title: '이미 완료된 거래예요',
      description: '완료된 거래는 예약을 취소할 수 없어요. 최신 상태를 반영했어요.',
      shouldReload: true,
    };
  }

  if (error.code === 'RESERVATION_CANCELLED') {
    return {
      kind: 'RESERVATION_CANCELLED',
      title: '이미 취소된 예약이에요',
      description: '취소된 예약은 완료 처리할 수 없어요. 최신 상태를 확인해 주세요.',
      shouldReload: true,
    };
  }

  if (error.status === 409 || error.code === 'STATE_CONFLICT') {
    return {
      kind: 'STATE_CONFLICT',
      title: '현재 상태에서는 변경할 수 없어요',
      description:
        error.message ||
        '거래 상태가 동시에 변경되었어요. 최신 상태를 확인한 뒤 다시 시도해 주세요.',
      shouldReload: true,
    };
  }

  if (error.status === 400 || error.code === 'INVALID_INPUT') {
    return {
      kind: 'INVALID_INPUT',
      title: '요청 정보를 확인해 주세요',
      description: error.message || '잘못된 요청이에요. 화면을 새로고침한 뒤 다시 시도해 주세요.',
      shouldReload: true,
    };
  }

  return {
    kind: 'GENERIC',
    title: '거래 상태를 변경하지 못했어요',
    description: error.message || '잠시 후 다시 시도해 주세요.',
    shouldReload: false,
  };
}

export function formatCompletedDateTime(isoTimestamp: string | null | undefined): string {
  if (!isoTimestamp) {
    return '';
  }
  const parsedMs = Date.parse(isoTimestamp);
  if (Number.isNaN(parsedMs)) {
    return '';
  }
  try {
    const parts = new Intl.DateTimeFormat('ko-KR', {
      timeZone: 'Asia/Seoul',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    }).formatToParts(new Date(parsedMs));
    const map = new Map(parts.map((part) => [part.type, part.value]));
    return `${map.get('year')}.${map.get('month')}.${map.get('day')} ${map.get('hour')}:${map.get('minute')}`;
  } catch {
    return isoTimestamp.slice(0, 16).replace('T', ' ').replace(/-/g, '.');
  }
}

export function getSystemEventCopy(
  systemEvent: string | null | undefined,
  fallbackBody: string | null | undefined,
  otherNickname: string,
): { title: string; body: string } {
  switch (systemEvent) {
    case 'RESERVED':
      return {
        title: '거래 확정',
        body: `${otherNickname}님이 거래 상대로 확정되어 게시글이 예약 중으로 변경됐어요.`,
      };
    case 'CANCELLED':
      return {
        title: '예약 취소',
        body: '예약이 취소되어 게시글이 거래 가능으로 돌아갔어요. 대화는 계속 이어갈 수 있어요.',
      };
    case 'COMPLETED':
      return {
        title: '거래 완료',
        body: `${otherNickname}님과 물품 전달을 완료했어요.`,
      };
    default:
      return {
        title: '거래 안내',
        body: fallbackBody || '거래 상태가 변경되었어요.',
      };
  }
}
