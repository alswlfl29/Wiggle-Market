import type { UiBadgeTone, UiButtonTone } from '../../../components/ui';
import type { MemberRole } from '../../auth/types';
import { isApiError } from '../../../types/apiError';
import type {
  ConversationReservationScope,
  TradeDetail,
  TradeRegion,
  TradeStatus,
  TradeType,
} from '../types';

export type ViewerRole = MemberRole | 'GUEST';

export interface TradeStatusBadgeInfo {
  label: string;
  tone: UiBadgeTone;
  variant: 'solid' | 'soft';
}

export interface TradeReservationNotice {
  scope: ConversationReservationScope;
  title: string;
  description: string;
  tone: 'info' | 'warning';
}

export interface TradeDetailActionPlan {
  mode:
    | 'AUTHOR_AVAILABLE'
    | 'AUTHOR_LOCKED'
    | 'MEMBER_MESSAGE'
    | 'MEMBER_EXISTING_ONLY'
    | 'MEMBER_CLOSED'
    | 'GUEST_LOGIN_FOR_MESSAGE'
    | 'GUEST_CLOSED'
    | 'READ_ONLY_ROLE';
  showStickyBar: boolean;
  showReportEntry: boolean;
  primaryLabel: string | null;
  primaryTone: UiButtonTone;
  primaryDisabled: boolean;
  primaryTargetPath: string | null;
  secondaryLabel: string | null;
  secondaryTargetPath: string | null;
  helperTitle: string | null;
  helperDescription: string | null;
  reservationNotice: TradeReservationNotice | null;
}

export function isSafeTradeImageUrl(raw: string | null | undefined): boolean {
  if (!raw) {
    return false;
  }
  const trimmed = raw.trim();
  if (!trimmed) {
    return false;
  }
  if (trimmed.startsWith('/')) {
    return !trimmed.startsWith('//');
  }
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === 'https:' || parsed.protocol === 'http:';
  } catch {
    return false;
  }
}

export function getTradeTypeLabel(tradeType: TradeType): string {
  return tradeType === 'GIVEAWAY' ? '나눔' : '중고거래';
}

export function formatTradePrice(tradeType: TradeType, price: number): string {
  if (tradeType === 'GIVEAWAY' || price <= 0) {
    return '나눔';
  }
  return `${price.toLocaleString('ko-KR')}원`;
}

export function getTradeStatusBadge(status: TradeStatus): TradeStatusBadgeInfo {
  switch (status) {
    case 'AVAILABLE':
      return {
        label: '거래 가능',
        tone: 'brand',
        variant: 'solid',
      };
    case 'RESERVED':
      return {
        label: '예약 중',
        tone: 'warning',
        variant: 'soft',
      };
    case 'COMPLETED':
      return {
        label: '거래 완료',
        tone: 'neutral',
        variant: 'soft',
      };
  }
}

export function formatTradeRegion(region: TradeRegion | string | null | undefined): string {
  if (!region) {
    return '지역 정보 없음';
  }
  if (typeof region === 'string') {
    const trimmed = region.trim();
    return trimmed || '지역 정보 없음';
  }
  if (Array.isArray(region.path) && region.path.length > 0) {
    const names = region.path.map((node) => node.name.trim()).filter(Boolean);
    if (names.length > 0) {
      return names.join(' ');
    }
  }
  return region.name?.trim() || '지역 정보 없음';
}

export function formatTradeTimestamp(
  isoTimestamp: string | null | undefined,
  nowMs = Date.now(),
): string {
  if (!isoTimestamp) {
    return '';
  }
  const parsedMs = Date.parse(isoTimestamp);
  if (Number.isNaN(parsedMs)) {
    return '';
  }

  const diffSeconds = Math.floor((nowMs - parsedMs) / 1000);
  if (diffSeconds >= 0 && diffSeconds < 60) {
    return '방금 전';
  }
  if (diffSeconds >= 60 && diffSeconds < 3600) {
    return `${Math.floor(diffSeconds / 60)}분 전`;
  }
  if (diffSeconds >= 3600 && diffSeconds < 86400) {
    return `${Math.floor(diffSeconds / 3600)}시간 전`;
  }
  if (diffSeconds >= 86400 && diffSeconds < 86400 * 7) {
    return `${Math.floor(diffSeconds / 86400)}일 전`;
  }

  try {
    return new Intl.DateTimeFormat('ko-KR', {
      timeZone: 'Asia/Seoul',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    }).format(new Date(parsedMs));
  } catch {
    return isoTimestamp.slice(0, 10);
  }
}

export function buildLoginRedirectPath(returnTo: string): string {
  const safePath = returnTo.startsWith('/') && !returnTo.startsWith('//') ? returnTo : '/';
  return `/login?redirect=${encodeURIComponent(safePath)}`;
}

export interface ResolveTradeDetailActionParams {
  trade: TradeDetail;
  viewerRole: ViewerRole;
  existingConversationId?: string | null;
  reservationScope?: ConversationReservationScope | null;
}

export function resolveTradeDetailAction(
  params: ResolveTradeDetailActionParams,
): TradeDetailActionPlan {
  const { trade, viewerRole, existingConversationId, reservationScope } = params;
  const encodedId = encodeURIComponent(trade.id);
  const contactPath = `/trades/${encodedId}/contact`;
  const existingMessagePath = existingConversationId
    ? `/messages/${encodeURIComponent(existingConversationId)}`
    : null;

  // 1. 판매업체(SELLER) / 관리자(ADMIN)는 조회 전용 (쪽지·거래·신고 액션 숨김)
  if (viewerRole === 'SELLER' || viewerRole === 'ADMIN') {
    return {
      mode: 'READ_ONLY_ROLE',
      showStickyBar: false,
      showReportEntry: false,
      primaryLabel: null,
      primaryTone: 'neutral',
      primaryDisabled: true,
      primaryTargetPath: null,
      secondaryLabel: null,
      secondaryTargetPath: null,
      helperTitle:
        viewerRole === 'ADMIN' ? '관리자 조회 전용 화면이에요' : '일반 회원 전용 거래예요',
      helperDescription:
        viewerRole === 'ADMIN'
          ? '관리자 계정에서는 쪽지 및 거래 행동을 사용할 수 없어요.'
          : '나눔·중고 쪽지와 신고 기능은 일반 회원 계정에서만 이용할 수 있어요.',
      reservationNotice: null,
    };
  }

  // 2. 작성자 본인 (MEMBER + viewer.is_author)
  if (trade.viewer.is_author) {
    const authorMessagesPath = `/messages?perspective=AUTHOR&post_id=${encodedId}`;
    if (trade.status === 'AVAILABLE' && (trade.viewer.can_edit || trade.viewer.can_delete)) {
      return {
        mode: 'AUTHOR_AVAILABLE',
        showStickyBar: true,
        showReportEntry: false,
        primaryLabel: '수정하기',
        primaryTone: 'brand',
        primaryDisabled: !trade.viewer.can_edit,
        primaryTargetPath: `/trades/${encodedId}/edit`,
        secondaryLabel: '삭제하기',
        secondaryTargetPath: null,
        helperTitle: null,
        helperDescription: '거래 가능 상태에서만 게시글을 수정하거나 삭제할 수 있어요.',
        reservationNotice: null,
      };
    }

    const statusDescription =
      trade.status === 'RESERVED'
        ? '예약 중인 게시글은 수정하거나 삭제할 수 없어요. 쪽지함에서 거래를 관리해 주세요.'
        : '거래 완료된 게시글은 수정하거나 삭제할 수 없어요. 기존 대화는 쪽지함에서 확인할 수 있어요.';

    return {
      mode: 'AUTHOR_LOCKED',
      showStickyBar: true,
      showReportEntry: false,
      primaryLabel: '받은 쪽지 확인',
      primaryTone: 'brand',
      primaryDisabled: false,
      primaryTargetPath: authorMessagesPath,
      secondaryLabel: null,
      secondaryTargetPath: null,
      helperTitle:
        trade.status === 'RESERVED' ? '예약 중인 내 게시글이에요' : '거래가 완료된 내 게시글이에요',
      helperDescription: statusDescription,
      reservationNotice: null,
    };
  }

  // 타인 관점 예약 안내 (타 예약 상대 신원은 절대 노출하지 않음)
  const reservationNotice = resolveOtherViewerReservationNotice(trade.status, reservationScope);

  // 3. 비회원 (GUEST)
  if (viewerRole === 'GUEST') {
    if (trade.status === 'COMPLETED') {
      return {
        mode: 'GUEST_CLOSED',
        showStickyBar: true,
        showReportEntry: true,
        primaryLabel: '로그인하고 기존 대화 확인',
        primaryTone: 'neutral',
        primaryDisabled: false,
        primaryTargetPath: buildLoginRedirectPath('/messages'),
        secondaryLabel: null,
        secondaryTargetPath: null,
        helperTitle: '거래 완료된 게시글이에요',
        helperDescription:
          '새 대화를 시작할 수 없어요. 이미 나누던 대화가 있다면 로그인 후 쪽지함에서 확인할 수 있어요.',
        reservationNotice: null,
      };
    }

    return {
      mode: 'GUEST_LOGIN_FOR_MESSAGE',
      showStickyBar: true,
      showReportEntry: true,
      primaryLabel: '쪽지 보내기',
      primaryTone: 'brand',
      primaryDisabled: false,
      primaryTargetPath: contactPath,
      secondaryLabel: null,
      secondaryTargetPath: null,
      helperTitle: null,
      helperDescription: null,
      reservationNotice,
    };
  }

  // 4. 로그인한 일반 회원 타인 (MEMBER, !is_author)
  if (trade.status === 'COMPLETED') {
    if (existingMessagePath) {
      return {
        mode: 'MEMBER_EXISTING_ONLY',
        showStickyBar: true,
        showReportEntry: true,
        primaryLabel: '기존 대화 보기',
        primaryTone: 'brand',
        primaryDisabled: false,
        primaryTargetPath: existingMessagePath,
        secondaryLabel: null,
        secondaryTargetPath: null,
        helperTitle: '거래 완료된 게시글이에요',
        helperDescription:
          '새 대화를 시작할 수 없지만, 이전에 나누던 기존 대화 내역은 계속 확인할 수 있어요.',
        reservationNotice: null,
      };
    }

    return {
      mode: 'MEMBER_CLOSED',
      showStickyBar: true,
      showReportEntry: true,
      primaryLabel: '거래 완료 · 새 대화 불가',
      primaryTone: 'neutral',
      primaryDisabled: true,
      primaryTargetPath: null,
      secondaryLabel: null,
      secondaryTargetPath: null,
      helperTitle: '거래 완료된 게시글이에요',
      helperDescription:
        '거래가 완료되어 새 대화를 시작할 수 없어요. 기존 대화가 있다면 쪽지함에서 확인해 주세요.',
      reservationNotice: null,
    };
  }

  // AVAILABLE 또는 RESERVED (can_message 허용)
  if (!trade.viewer.can_message) {
    return {
      mode: 'MEMBER_CLOSED',
      showStickyBar: true,
      showReportEntry: true,
      primaryLabel: '쪽지를 보낼 수 없어요',
      primaryTone: 'neutral',
      primaryDisabled: true,
      primaryTargetPath: null,
      secondaryLabel: null,
      secondaryTargetPath: null,
      helperTitle: null,
      helperDescription: '현재 상태에서는 새 쪽지를 시작할 수 없어요.',
      reservationNotice,
    };
  }

  return {
    mode: 'MEMBER_MESSAGE',
    showStickyBar: true,
    showReportEntry: true,
    primaryLabel: existingMessagePath ? '기존 쪽지 이어가기' : '쪽지 보내기',
    primaryTone: 'brand',
    primaryDisabled: false,
    primaryTargetPath: contactPath,
    secondaryLabel: null,
    secondaryTargetPath: null,
    helperTitle: null,
    helperDescription: null,
    reservationNotice,
  };
}

export function resolveOtherViewerReservationNotice(
  status: TradeStatus,
  reservationScope?: ConversationReservationScope | null,
): TradeReservationNotice | null {
  if (status !== 'RESERVED') {
    return null;
  }

  if (reservationScope === 'THIS_CONVERSATION') {
    return {
      scope: 'THIS_CONVERSATION',
      title: '내 대화에서 예약 중인 물품이에요',
      description: '기존 쪽지방에서 약속 시간과 장소를 계속 확인할 수 있어요.',
      tone: 'info',
    };
  }

  // reservationScope가 'OTHER'이거나 아직 확인 전(null/undefined)이어도 타인 신원은 노출하지 않고 OTHER 상태로 안내
  return {
    scope: 'OTHER',
    title: '다른 회원과 예약 중인 물품이에요',
    description:
      '예약 상대 정보는 공개되지 않아요. 거래가 취소될 경우를 대비해 쪽지로 문의할 수 있어요.',
    tone: 'warning',
  };
}

export interface TradeContactErrorInfo {
  kind: 'UNAUTHENTICATED' | 'OWN_POST' | 'TRADE_CLOSED' | 'NOT_FOUND' | 'GENERIC';
  title: string;
  description: string;
}

export function resolveTradeContactError(error: unknown): TradeContactErrorInfo {
  if (isApiError(error)) {
    if (error.status === 401 || error.code === 'UNAUTHENTICATED') {
      return {
        kind: 'UNAUTHENTICATED',
        title: '로그인이 필요해요',
        description: '쪽지로 거래를 협의하려면 일반 회원으로 로그인해 주세요.',
      };
    }
    if (error.status === 403 || error.code === 'OWN_POST') {
      return {
        kind: 'OWN_POST',
        title: '본인 게시글에는 쪽지를 보낼 수 없어요',
        description: '내가 작성한 글의 문의는 쪽지함에서 확인할 수 있어요.',
      };
    }
    if (error.status === 409 || error.code === 'TRADE_CLOSED') {
      return {
        kind: 'TRADE_CLOSED',
        title: '새 대화를 시작할 수 없어요',
        description:
          '거래가 완료되었거나 삭제된 게시글은 새 대화를 열 수 없어요. 기존 대화가 있다면 쪽지함에서 확인해 주세요.',
      };
    }
    if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
      return {
        kind: 'NOT_FOUND',
        title: '게시글을 찾을 수 없어요',
        description:
          '삭제되었거나 존재하지 않는 게시글이에요. 기존 대화가 있다면 쪽지함에서 확인할 수 있어요.',
      };
    }
    return {
      kind: 'GENERIC',
      title: '쪽지방으로 이동하지 못했어요',
      description: error.message || '잠시 후 다시 시도해 주세요.',
    };
  }

  return {
    kind: 'GENERIC',
    title: '쪽지방으로 이동하지 못했어요',
    description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
  };
}
