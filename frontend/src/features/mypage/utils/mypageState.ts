import type { LocationQuery } from 'vue-router';
import type { UiBadgeTone } from '../../../components/ui';
import { isApiError } from '../../../types/apiError';
import type { MemberProfile, MemberRole } from '../../auth/types';
import type { TradeStatus } from '../../trade/types';
import type {
  MyPageMenuItem,
  MyTradeHistoryItem,
  TradePerspective,
  TradeReservationStatus,
} from '../types';

export interface MyPageLoadErrorState {
  kind: 'unauthenticated' | 'forbidden' | 'error';
  title: string;
  description: string;
}

export interface ReservationStatusBadgeInfo {
  label: string;
  tone: UiBadgeTone;
  variant: 'solid' | 'soft';
}

export const MY_POST_STATUS_FILTERS: ReadonlyArray<{
  value: '' | TradeStatus;
  label: string;
}> = [
  { value: '', label: '전체' },
  { value: 'AVAILABLE', label: '거래 가능' },
  { value: 'RESERVED', label: '예약 중' },
  { value: 'COMPLETED', label: '거래 완료' },
];

export const MY_TRADE_PERSPECTIVE_TABS: ReadonlyArray<{
  value: TradePerspective;
  label: string;
}> = [
  { value: 'AUTHOR', label: '내가 올린 글' },
  { value: 'PARTNER', label: '내가 예약한 글' },
];

export const MY_TRADE_STATUS_FILTERS: ReadonlyArray<{
  value: '' | TradeReservationStatus;
  label: string;
}> = [
  { value: '', label: '전체' },
  { value: 'RESERVED', label: '예약 중' },
  { value: 'CANCELLED', label: '예약 취소' },
  { value: 'COMPLETED', label: '거래 완료' },
];

const MEMBER_MENUS: ReadonlyArray<MyPageMenuItem> = [
  {
    key: 'member-profile',
    label: '내 프로필',
    description: '닉네임·활동지역 변경',
    to: '/my/profile',
  },
  {
    key: 'member-orders',
    label: '내 주문 내역',
    description: '티켓팅 구매·결제·취소 내역',
    to: '/orders',
  },
  {
    key: 'member-posts',
    label: '내 게시글',
    description: '판매·나눔 중인 물건',
    to: '/my/posts',
  },
  {
    key: 'member-trades',
    label: '나의 거래',
    description: '확정한 거래와 완료한 거래',
    to: '/my/trades',
  },
  {
    key: 'member-messages',
    label: '쪽지',
    description: '구매·판매 대화 이어가기',
    to: '/messages',
  },
  {
    key: 'member-reports',
    label: '내 신고',
    description: '접수 및 처리 상태 확인',
    to: '/my/reports',
  },
];

const SELLER_MENUS: ReadonlyArray<MyPageMenuItem> = [
  {
    key: 'seller-products',
    label: '상품 관리',
    description: '등록한 티켓팅 상품 현황',
    to: '/seller',
  },
  {
    key: 'seller-orders',
    label: '주문 관리',
    description: '판매글별 주문 목록 확인',
    to: '/seller/orders',
  },
  {
    key: 'seller-questions',
    label: 'Q&A 관리',
    description: '비공개 상품 문의 답변',
    to: '/seller/questions',
  },
  {
    key: 'seller-profile',
    label: '업체 정보',
    description: '스토어·판매자 정보 수정',
    to: '/seller/profile',
  },
  {
    key: 'seller-product-create',
    label: '상품 등록',
    description: '새 티켓팅 상품 등록',
    to: '/seller/products/new',
  },
];

const ADMIN_MENUS: ReadonlyArray<MyPageMenuItem> = [
  {
    key: 'admin-reports',
    label: '신고 관리',
    description: '접수된 개인 거래 신고 조회',
    to: '/admin/reports',
  },
  {
    key: 'admin-sellers',
    label: '업체 관리',
    description: '등록된 판매업체 정보 조회',
    to: '/admin/sellers',
  },
];

export function getRoleLabel(role: MemberRole): string {
  switch (role) {
    case 'MEMBER':
      return '일반 회원';
    case 'SELLER':
      return '판매업체';
    case 'ADMIN':
      return '관리자';
  }
}

export function getRoleBadgeTone(role: MemberRole): UiBadgeTone {
  switch (role) {
    case 'MEMBER':
      return 'brand';
    case 'SELLER':
      return 'action';
    case 'ADMIN':
      return 'neutral';
  }
}

export function getMyPageMenusByRole(role: MemberRole): ReadonlyArray<MyPageMenuItem> {
  switch (role) {
    case 'MEMBER':
      return MEMBER_MENUS;
    case 'SELLER':
      return SELLER_MENUS;
    case 'ADMIN':
      return ADMIN_MENUS;
  }
}

export function getProfileSubtitle(member: MemberProfile): string {
  if (member.role === 'MEMBER') {
    const region = member.region?.trim();
    return region ? region : '활동지역 미설정';
  }
  if (member.role === 'SELLER') {
    return member.email?.trim() || '판매업체 계정';
  }
  return '관리자 조회 전용 계정';
}

export function getReservationStatusBadge(
  status: TradeReservationStatus,
): ReservationStatusBadgeInfo {
  switch (status) {
    case 'RESERVED':
      return {
        label: '예약 중',
        tone: 'warning',
        variant: 'soft',
      };
    case 'CANCELLED':
      return {
        label: '예약 취소',
        tone: 'error',
        variant: 'soft',
      };
    case 'COMPLETED':
      return {
        label: '거래 완료',
        tone: 'positive',
        variant: 'soft',
      };
  }
}

export function getTradeHistoryConversationPath(item: MyTradeHistoryItem): string {
  const perspectiveParam = item.perspective === 'AUTHOR' ? 'AUTHOR' : 'REQUESTER';
  return `/messages?perspective=${perspectiveParam}&post_id=${encodeURIComponent(item.post.id)}`;
}

export function getMyPostConversationPath(postId: string): string {
  return `/messages?perspective=AUTHOR&post_id=${encodeURIComponent(postId)}`;
}

export function formatMyDateTime(isoTimestamp: string | null | undefined): string {
  if (!isoTimestamp) {
    return '-';
  }
  const parsedMs = Date.parse(isoTimestamp);
  if (Number.isNaN(parsedMs)) {
    return '-';
  }
  try {
    return new Intl.DateTimeFormat('ko-KR', {
      timeZone: 'Asia/Seoul',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    }).format(new Date(parsedMs));
  } catch {
    return isoTimestamp.slice(0, 16).replace('T', ' ');
  }
}

function readSingleQueryValue(value: LocationQuery[string]): string {
  if (Array.isArray(value)) {
    return typeof value[0] === 'string' ? value[0] : '';
  }
  return typeof value === 'string' ? value : '';
}

export function parseMyPostsQuery(query: LocationQuery): {
  status: '' | TradeStatus;
  q: string;
} {
  const rawStatus = readSingleQueryValue(query.status);
  const status: '' | TradeStatus =
    rawStatus === 'AVAILABLE' || rawStatus === 'RESERVED' || rawStatus === 'COMPLETED'
      ? rawStatus
      : '';
  const q = readSingleQueryValue(query.q).trim().slice(0, 100);
  return { status, q };
}

export function parseMyTradesQuery(query: LocationQuery): {
  perspective: TradePerspective;
  status: '' | TradeReservationStatus;
} {
  const rawPerspective = readSingleQueryValue(query.perspective);
  const perspective: TradePerspective = rawPerspective === 'PARTNER' ? 'PARTNER' : 'AUTHOR';
  const rawStatus = readSingleQueryValue(query.status);
  const status: '' | TradeReservationStatus =
    rawStatus === 'RESERVED' || rawStatus === 'CANCELLED' || rawStatus === 'COMPLETED'
      ? rawStatus
      : '';
  return { perspective, status };
}

export function resolveMyPageLoadError(error: unknown): MyPageLoadErrorState {
  if (isApiError(error)) {
    if (error.isUnauthorized || error.status === 401) {
      return {
        kind: 'unauthenticated',
        title: '로그인이 필요해요',
        description: '마이페이지와 내 활동 내역을 확인하려면 로그인해 주세요.',
      };
    }
    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        kind: 'forbidden',
        title: '접근 권한이 없어요',
        description: '현재 계정 역할에서는 이 화면을 이용할 수 없어요.',
      };
    }
    return {
      kind: 'error',
      title: '내 정보를 불러오지 못했어요',
      description: error.message || '잠시 후 다시 시도해 주세요.',
    };
  }

  return {
    kind: 'error',
    title: '내 정보를 불러오지 못했어요',
    description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
  };
}

export function resolveMyTradeListError(
  error: unknown,
  targetLabel: '내 게시글' | '나의 거래',
): MyPageLoadErrorState {
  if (isApiError(error)) {
    if (error.isUnauthorized || error.status === 401) {
      return {
        kind: 'unauthenticated',
        title: '로그인이 필요해요',
        description: `${targetLabel}을 확인하려면 일반 회원으로 로그인해 주세요.`,
      };
    }
    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        kind: 'forbidden',
        title: '일반 회원 전용 메뉴예요',
        description: `${targetLabel}은 일반 회원 계정에서만 조회할 수 있어요.`,
      };
    }
    return {
      kind: 'error',
      title: `${targetLabel}을 불러오지 못했어요`,
      description: error.message || '잠시 후 다시 시도해 주세요.',
    };
  }

  return {
    kind: 'error',
    title: `${targetLabel}을 불러오지 못했어요`,
    description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
  };
}
