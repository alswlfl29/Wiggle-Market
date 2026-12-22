import { isApiError } from '../../../types/apiError';
import type { TradeType } from '../../trade/types';
import type {
  ConversationMessageSummary,
  ConversationPerspective,
  ConversationReservationScope,
  ConversationSummary,
  MessageListErrorState,
  ReservationScopeMap,
} from '../types';

const POSITIVE_ID_PATTERN = /^[1-9][0-9]*$/;
const SCROLL_STORAGE_PREFIX = 'wm:messages:scroll:';

export function normalizePerspective(raw: unknown): ConversationPerspective {
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (typeof value === 'string' && value.toUpperCase() === 'REQUESTER') {
    return 'REQUESTER';
  }
  return 'AUTHOR';
}

export function normalizePositiveId(raw: unknown): string | null {
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (typeof value !== 'string') {
    return null;
  }
  const trimmed = value.trim();
  return POSITIVE_ID_PATTERN.test(trimmed) ? trimmed : null;
}

export function normalizeSearchQuery(raw: unknown): string {
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (typeof value !== 'string') {
    return '';
  }
  return value.trim().slice(0, 100);
}

export function formatMessageTradePrice(tradeType: TradeType | string, price: number): string {
  if (tradeType === 'GIVEAWAY' || tradeType === 'SHARE' || price <= 0) {
    return '무료 나눔';
  }
  return `${price.toLocaleString('ko-KR')}원`;
}

export function formatLastMessagePreview(
  lastMessage: ConversationMessageSummary | null | undefined,
): string {
  if (!lastMessage) {
    return '아직 주고받은 메시지가 없어요.';
  }
  const body = lastMessage.body?.trim();
  if (body) {
    return body;
  }
  if (lastMessage.kind === 'SYSTEM') {
    switch (lastMessage.system_event) {
      case 'RESERVATION_CONFIRMED':
        return '예약이 확정되었어요.';
      case 'RESERVATION_CANCELED':
        return '예약이 취소되었어요.';
      case 'TRADE_COMPLETED':
        return '거래가 완료되었어요.';
      default:
        return '거래 상태가 변경되었어요.';
    }
  }
  return '메시지를 확인해 보세요.';
}

export function formatNewMessageBadge(count: number | undefined | null): string | null {
  if (!count || count <= 0) {
    return null;
  }
  if (count > 99) {
    return '99+';
  }
  return String(count);
}

export function getReservationBadgeLabel(
  mode: 'author-post' | 'requester',
  postStatus: string,
  scope: ConversationReservationScope | undefined,
): { label: string; tone: 'info' | 'warning' } | null {
  if (postStatus !== 'RESERVED' || !scope) {
    return null;
  }
  if (scope === 'THIS_CONVERSATION') {
    return {
      label: mode === 'author-post' ? '예약 상대' : '내 예약',
      tone: 'info',
    };
  }
  // scope === 'OTHER': 타 예약 상대의 닉네임·ID는 절대 노출하지 않는다.
  return {
    label: '다른 상대와 예약 중',
    tone: 'warning',
  };
}

export function sortConversationsWithReservationPriority(
  items: ConversationSummary[],
  reservationScopes: ReservationScopeMap,
): ConversationSummary[] {
  return [...items].sort((a, b) => {
    const aReserved =
      a.post.status === 'RESERVED' && reservationScopes[a.id] === 'THIS_CONVERSATION' ? 0 : 1;
    const bReserved =
      b.post.status === 'RESERVED' && reservationScopes[b.id] === 'THIS_CONVERSATION' ? 0 : 1;
    if (aReserved !== bReserved) {
      return aReserved - bReserved;
    }

    const aTime = a.last_message_at ? Date.parse(a.last_message_at) : Number.NEGATIVE_INFINITY;
    const bTime = b.last_message_at ? Date.parse(b.last_message_at) : Number.NEGATIVE_INFINITY;
    const aValid = Number.isFinite(aTime);
    const bValid = Number.isFinite(bTime);
    if (aValid !== bValid) {
      return aValid ? -1 : 1;
    }
    if (aValid && bValid && aTime !== bTime) {
      return bTime - aTime;
    }

    if (a.id.length !== b.id.length) {
      return b.id.length - a.id.length;
    }
    return b.id.localeCompare(a.id);
  });
}

export function resolveMessageListError(
  error: unknown,
  context: 'profile' | 'author-posts' | 'author-post-conversations' | 'requester-conversations',
): MessageListErrorState {
  if (isApiError(error)) {
    if (
      error.status === 401 ||
      error.code === 'UNAUTHENTICATED' ||
      error.code === 'TOKEN_EXPIRED'
    ) {
      return {
        kind: 'UNAUTHENTICATED',
        title: '로그인이 필요해요',
        description: '나눔·중고 쪽지를 확인하려면 일반 회원으로 로그인해 주세요.',
        actionLabel: '로그인하기',
      };
    }

    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        kind: 'FORBIDDEN',
        title: '이 화면을 볼 수 없어요',
        description: '접근 권한을 확인하거나 홈으로 이동해 주세요.',
        actionLabel: '홈으로 이동',
      };
    }

    if (
      context === 'author-post-conversations' &&
      (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')
    ) {
      return {
        kind: 'NOT_FOUND',
        title: '게시글을 찾을 수 없어요',
        description:
          '본인이 작성한 글의 쪽지만 확인할 수 있어요. 내 판매·나눔 글 목록으로 돌아가 주세요.',
        actionLabel: '판매·나눔 목록으로',
      };
    }

    return {
      kind: 'NETWORK_OR_SERVER',
      title: '연결을 확인해 주세요',
      description: '정보를 불러오지 못했어요. 잠시 후 다시 시도해 주세요.',
      actionLabel: '다시 시도',
    };
  }

  return {
    kind: 'NETWORK_OR_SERVER',
    title: '연결을 확인해 주세요',
    description: '정보를 불러오지 못했어요. 잠시 후 다시 시도해 주세요.',
    actionLabel: '다시 시도',
  };
}

export function saveMessagesScrollPosition(fullPath: string, scrollY: number): void {
  if (typeof window === 'undefined' || !window.sessionStorage) {
    return;
  }
  try {
    window.sessionStorage.setItem(
      `${SCROLL_STORAGE_PREFIX}${fullPath}`,
      String(Math.max(0, scrollY)),
    );
  } catch {
    // sessionStorage 사용 불가 환경은 무시한다.
  }
}

export function readMessagesScrollPosition(fullPath: string): number | null {
  if (typeof window === 'undefined' || !window.sessionStorage) {
    return null;
  }
  try {
    const raw = window.sessionStorage.getItem(`${SCROLL_STORAGE_PREFIX}${fullPath}`);
    if (raw === null) {
      return null;
    }
    const parsed = Number(raw);
    return Number.isFinite(parsed) && parsed >= 0 ? parsed : null;
  } catch {
    return null;
  }
}

export function clearMessagesScrollPositions(): void {
  if (typeof window === 'undefined' || !window.sessionStorage) {
    return;
  }
  try {
    const keysToRemove: string[] = [];
    for (let i = 0; i < window.sessionStorage.length; i += 1) {
      const key = window.sessionStorage.key(i);
      if (key?.startsWith(SCROLL_STORAGE_PREFIX)) {
        keysToRemove.push(key);
      }
    }
    for (const key of keysToRemove) {
      window.sessionStorage.removeItem(key);
    }
  } catch {
    // sessionStorage 사용 불가 환경은 무시한다.
  }
}
