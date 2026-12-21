import type { UiBadgeTone, UiButtonTone } from '../../../components/ui';
import type { SaleDetail, SaleDisplayStatus } from '../types';
import { formatSaleStartSentence } from './formatters';

export interface SaleStatusBadgeInfo {
  label: string;
  tone: UiBadgeTone;
  variant: 'solid' | 'soft';
  description: string;
}

export interface SaleCtaState {
  kind:
    | 'BUY'
    | 'LOGIN'
    | 'CHECK_ORDER'
    | 'SCHEDULED'
    | 'SOLD_OUT'
    | 'ENDED'
    | 'RESTRICTED'
    | 'LIMIT_REACHED'
    | 'ROLE_NOT_ALLOWED';
  label: string;
  tone: UiButtonTone;
  disabled: boolean;
  helperText: string | null;
  targetPath: string | null;
}

export function getSaleStatusBadge(
  status: SaleDisplayStatus,
  startsAt?: string,
): SaleStatusBadgeInfo {
  switch (status) {
    case 'ON_SALE':
      return {
        label: '판매 중',
        tone: 'brand',
        variant: 'solid',
        description: '수량과 배송지를 확인하고 구매해 주세요.',
      };
    case 'SCHEDULED':
      return {
        label: '판매 시작 전',
        tone: 'info',
        variant: 'soft',
        description: startsAt ? formatSaleStartSentence(startsAt) : '곧 판매가 시작돼요.',
      };
    case 'SOLD_OUT':
      return {
        label: '품절',
        tone: 'neutral',
        variant: 'soft',
        description: '현재 구매 가능한 수량이 없어요.',
      };
    case 'ENDED':
      return {
        label: '판매 종료',
        tone: 'neutral',
        variant: 'soft',
        description: '판매기간이 종료됐어요.',
      };
    case 'RESTRICTED':
      return {
        label: '판매 제한',
        tone: 'error',
        variant: 'soft',
        description: '판매 제한 사유를 확인해 주세요.',
      };
  }
}

export function resolveSaleCta(sale: SaleDetail, currentFullPath: string): SaleCtaState {
  const viewer = sale.viewer ?? null;
  const status = sale.display_status;

  // 1. 로그인 회원의 확인 중/진행 중 주문은 어떤 상태보다 우선하여 기존 주문 확인으로 안내 (재결제 유도 금지)
  if (viewer && (viewer.action === 'CHECK_ORDER' || (viewer.pending_order_ids?.length ?? 0) > 0)) {
    const firstOrderId = viewer.pending_order_ids?.[0];
    return {
      kind: 'CHECK_ORDER',
      label: '진행 중인 주문 확인',
      tone: 'brand',
      disabled: false,
      helperText:
        '결제 또는 취소 결과를 확인 중인 주문이 있어요. 재결제하지 말고 진행 중인 주문 상태를 먼저 확인해 주세요.',
      targetPath: firstOrderId ? `/orders/${encodeURIComponent(firstOrderId)}` : '/orders',
    };
  }

  // 2. 판매 상태가 구매 불가능한 경우 (비회원·회원 공통)
  if (status === 'SCHEDULED') {
    return {
      kind: 'SCHEDULED',
      label: '판매 시작 전',
      tone: 'neutral',
      disabled: true,
      helperText: formatSaleStartSentence(sale.starts_at),
      targetPath: null,
    };
  }

  if (status === 'RESTRICTED') {
    return {
      kind: 'RESTRICTED',
      label: '판매 제한',
      tone: 'neutral',
      disabled: true,
      helperText: '판매 제한 사유로 현재 구매할 수 없어요.',
      targetPath: null,
    };
  }

  if (status === 'ENDED') {
    return {
      kind: 'ENDED',
      label: '판매 종료',
      tone: 'neutral',
      disabled: true,
      helperText: '판매기간이 종료됐어요.',
      targetPath: null,
    };
  }

  if (status === 'SOLD_OUT' || sale.remaining_quantity <= 0) {
    return {
      kind: 'SOLD_OUT',
      label: '품절',
      tone: 'neutral',
      disabled: true,
      helperText: '현재 구매 가능한 수량이 없어요.',
      targetPath: null,
    };
  }

  // 3. 비회원 (viewer 없음 또는 LOGIN 액션) → 현재 경로로 로그인 복귀
  if (!viewer || viewer.action === 'LOGIN') {
    return {
      kind: 'LOGIN',
      label: '로그인하고 구매하기',
      tone: 'action',
      disabled: false,
      helperText: null,
      targetPath: `/login?redirect=${encodeURIComponent(currentFullPath)}`,
    };
  }

  // 4. 비구매 역할 (SELLER / ADMIN 등)
  if (
    viewer.action === 'ROLE_NOT_ALLOWED' ||
    viewer.action === 'NONE' ||
    (viewer.role && viewer.role !== 'MEMBER')
  ) {
    return {
      kind: 'ROLE_NOT_ALLOWED',
      label: '일반 회원만 구매 가능',
      tone: 'neutral',
      disabled: true,
      helperText: '일반 회원 계정으로만 티켓팅 상품을 구매할 수 있어요.',
      targetPath: null,
    };
  }

  // 5. 본인 구매 한도 0 또는 구매 가능 수량 0
  const remainingLimit = viewer.remaining_limit;
  const purchasableQuantity = viewer.purchasable_quantity;
  if (
    viewer.action === 'LIMIT_REACHED' ||
    (remainingLimit !== null && remainingLimit <= 0) ||
    (purchasableQuantity !== null && purchasableQuantity <= 0)
  ) {
    return {
      kind: 'LIMIT_REACHED',
      label: '구매 한도 도달',
      tone: 'neutral',
      disabled: true,
      helperText: `회원당 구매 한도(${sale.per_member_limit}개)를 모두 사용했어요.`,
      targetPath: null,
    };
  }

  // 6. 정상 구매 가능
  return {
    kind: 'BUY',
    label: '구매하기',
    tone: 'action',
    disabled: false,
    helperText: null,
    targetPath: `/ticketing/${encodeURIComponent(sale.id)}/order`,
  };
}

export interface SaleStatusGuideItem {
  key: SaleDisplayStatus | 'CHECKING_ORDER';
  title: string;
  description: string;
}

export function getSaleStatusGuideItems(startsAt?: string): SaleStatusGuideItem[] {
  return [
    {
      key: 'SCHEDULED',
      title: '판매 시작 전',
      description: startsAt ? formatSaleStartSentence(startsAt) : '판매 시작 시각에 오픈해요.',
    },
    {
      key: 'ON_SALE',
      title: '판매 중',
      description: '수량과 배송지를 확인하고 구매해 주세요.',
    },
    {
      key: 'SOLD_OUT',
      title: '품절',
      description: '현재 구매 가능한 수량이 없어요.',
    },
    {
      key: 'ENDED',
      title: '판매 종료',
      description: '판매기간이 종료됐어요.',
    },
    {
      key: 'RESTRICTED',
      title: '판매 제한',
      description: '판매 제한 사유를 확인해 주세요.',
    },
    {
      key: 'CHECKING_ORDER',
      title: '결제 확인 중',
      description: '진행 중인 주문 상태를 먼저 확인해 주세요.',
    },
  ];
}
