import { isApiError } from '../../../types/apiError';
import type { SaleDetail } from '../types';

export const MIN_ORDER_QUANTITY = 1;
export const MAX_ORDER_QUANTITY = 100;

export type QuantityBoundStatus =
  'AVAILABLE' | 'SOLD_OUT' | 'LIMIT_REACHED' | 'NOT_ON_SALE' | 'ROLE_NOT_ALLOWED';

export interface QuantityBounds {
  min: number;
  max: number;
  status: QuantityBoundStatus;
  limitHint: string;
  disabledReason: string | null;
}

export interface OrderPriceSummary {
  unitPrice: number;
  quantity: number;
  itemTotal: number;
  deliveryFee: number;
  totalAmount: number;
}

export interface ReservationErrorFeedback {
  title: string;
  message: string;
  keepClientRequestId: boolean;
  shouldRefreshSale: boolean;
  actionKind: 'RETRY' | 'REFRESH' | 'LOGIN' | 'NONE';
  code: string;
}

export interface CountdownResult {
  remainingMs: number;
  isExpired: boolean;
  formatted: string;
}

export function resolveQuantityBounds(sale: SaleDetail): QuantityBounds {
  if (sale.display_status === 'SCHEDULED') {
    return {
      min: MIN_ORDER_QUANTITY,
      max: 0,
      status: 'NOT_ON_SALE',
      limitHint: '판매 시작 전 상품이에요.',
      disabledReason: '판매 시작 후 수량을 선택해 구매할 수 있어요.',
    };
  }

  if (sale.display_status === 'ENDED') {
    return {
      min: MIN_ORDER_QUANTITY,
      max: 0,
      status: 'NOT_ON_SALE',
      limitHint: '판매가 종료된 상품이에요.',
      disabledReason: '판매기간이 종료되어 구매할 수 없어요.',
    };
  }

  if (sale.display_status === 'RESTRICTED') {
    return {
      min: MIN_ORDER_QUANTITY,
      max: 0,
      status: 'NOT_ON_SALE',
      limitHint: '판매가 제한된 상품이에요.',
      disabledReason: '판매 제한 사유로 현재 구매할 수 없어요.',
    };
  }

  if (sale.display_status === 'SOLD_OUT' || sale.remaining_quantity <= 0) {
    return {
      min: MIN_ORDER_QUANTITY,
      max: 0,
      status: 'SOLD_OUT',
      limitHint: '현재 남은 재고가 없어요.',
      disabledReason: '품절되어 현재 구매할 수 없어요.',
    };
  }

  const viewer = sale.viewer ?? null;
  if (
    viewer &&
    (viewer.action === 'ROLE_NOT_ALLOWED' ||
      viewer.action === 'NONE' ||
      (viewer.role && viewer.role !== 'MEMBER'))
  ) {
    return {
      min: MIN_ORDER_QUANTITY,
      max: 0,
      status: 'ROLE_NOT_ALLOWED',
      limitHint: '일반 회원만 구매할 수 있어요.',
      disabledReason: '일반 회원 계정으로만 티켓팅 상품을 구매할 수 있어요.',
    };
  }

  const remainingLimit =
    viewer && typeof viewer.remaining_limit === 'number' ? viewer.remaining_limit : null;
  const purchasableQuantity =
    viewer && typeof viewer.purchasable_quantity === 'number' ? viewer.purchasable_quantity : null;

  if (
    viewer?.action === 'LIMIT_REACHED' ||
    (remainingLimit !== null && remainingLimit <= 0) ||
    (purchasableQuantity !== null && purchasableQuantity <= 0)
  ) {
    return {
      min: MIN_ORDER_QUANTITY,
      max: 0,
      status: 'LIMIT_REACHED',
      limitHint: `회원당 구매 한도(${sale.per_member_limit}개)를 모두 사용했어요.`,
      disabledReason: `현재 구매 가능한 수량이 없어요. (회원당 최대 ${sale.per_member_limit}개)`,
    };
  }

  const candidates = [MAX_ORDER_QUANTITY, sale.remaining_quantity, sale.per_member_limit];
  if (remainingLimit !== null) {
    candidates.push(remainingLimit);
  }
  if (purchasableQuantity !== null) {
    candidates.push(purchasableQuantity);
  }

  const max = Math.max(0, Math.floor(Math.min(...candidates)));
  if (max <= 0) {
    return {
      min: MIN_ORDER_QUANTITY,
      max: 0,
      status: 'SOLD_OUT',
      limitHint: '현재 구매 가능한 수량이 없어요.',
      disabledReason: '현재 구매 가능한 수량이 없어요.',
    };
  }

  const limitParts: string[] = [`최대 ${max}개 선택 가능`];
  if (remainingLimit !== null) {
    limitParts.push(`잔여 한도 ${remainingLimit}개`);
  } else {
    limitParts.push(`회원당 ${sale.per_member_limit}개 한도`);
  }

  return {
    min: MIN_ORDER_QUANTITY,
    max,
    status: 'AVAILABLE',
    limitHint: limitParts.join(' · '),
    disabledReason: null,
  };
}

export function clampQuantity(quantity: number, min: number, max: number): number {
  if (max <= 0) {
    return 0;
  }
  if (!Number.isFinite(quantity)) {
    return min;
  }
  return Math.min(max, Math.max(min, Math.trunc(quantity)));
}

export function calculateOrderTotal(
  unitPrice: number,
  quantity: number,
  deliveryFee: number,
): OrderPriceSummary {
  const safeQuantity = Math.max(0, Math.trunc(quantity));
  if (safeQuantity <= 0) {
    return {
      unitPrice,
      quantity: 0,
      itemTotal: 0,
      deliveryFee: 0,
      totalAmount: 0,
    };
  }
  const itemTotal = unitPrice * safeQuantity;
  const safeDeliveryFee = Math.max(0, deliveryFee);
  return {
    unitPrice,
    quantity: safeQuantity,
    itemTotal,
    deliveryFee: safeDeliveryFee,
    totalAmount: itemTotal + safeDeliveryFee,
  };
}

export function generateClientRequestId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }

  // RFC4122 v4 fallback for environments without crypto.randomUUID
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (char) => {
    const rand = Math.floor(Math.random() * 16);
    const value = char === 'x' ? rand : (rand & 0x3) | 0x8;
    return value.toString(16);
  });
}

export function resolveReservationError(error: unknown): ReservationErrorFeedback {
  if (!isApiError(error)) {
    return {
      title: '재고 확보 요청을 확인하지 못했어요',
      message: '네트워크 상태를 확인한 뒤 같은 요청으로 다시 시도해 주세요.',
      keepClientRequestId: true,
      shouldRefreshSale: false,
      actionKind: 'RETRY',
      code: 'UNKNOWN_ERROR',
    };
  }

  if (error.isNetworkError || (error.status !== null && error.status >= 500)) {
    return {
      title: '재고 확보 결과를 확인하지 못했어요',
      message:
        '요청 응답이 지연되거나 유실됐어요. 중복 차감을 막기 위해 같은 요청으로 다시 시도해 주세요.',
      keepClientRequestId: true,
      shouldRefreshSale: false,
      actionKind: 'RETRY',
      code: error.code,
    };
  }

  if (error.isUnauthorized || error.status === 401) {
    return {
      title: '로그인이 필요해요',
      message: '로그인 세션이 만료됐어요. 다시 로그인한 뒤 구매를 진행해 주세요.',
      keepClientRequestId: false,
      shouldRefreshSale: false,
      actionKind: 'LOGIN',
      code: error.code,
    };
  }

  if (error.status === 403) {
    return {
      title: '구매 권한이 없어요',
      message: error.message || '일반 회원 계정으로만 티켓팅 상품을 구매할 수 있어요.',
      keepClientRequestId: false,
      shouldRefreshSale: true,
      actionKind: 'NONE',
      code: error.code,
    };
  }

  switch (error.code) {
    case 'SOLD_OUT':
      return {
        title: '남은 재고가 부족해요',
        message: '선택한 수량만큼 재고가 남아 있지 않아요. 최신 재고 상태를 확인해 주세요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: error.code,
      };
    case 'MEMBER_LIMIT_EXCEEDED':
      return {
        title: '구매 한도를 초과했어요',
        message:
          '회원별 누적 구매 한도(진행 중인 확보·주문 포함)를 초과했어요. 수량을 줄이거나 진행 중인 주문을 확인해 주세요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: error.code,
      };
    case 'SALE_NOT_STARTED':
      return {
        title: '아직 판매 시작 전이에요',
        message: '판매 시작 시각 이후에 다시 시도해 주세요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: error.code,
      };
    case 'SALE_ENDED':
      return {
        title: '판매가 종료됐어요',
        message: '판매기간이 지나 재고를 확보할 수 없어요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: error.code,
      };
    case 'PRODUCT_RESTRICTED':
      return {
        title: '판매가 제한된 상품이에요',
        message: '인증 또는 리콜 제한 상태로 신규 재고를 확보할 수 없어요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: error.code,
      };
    case 'IDEMPOTENCY_CONFLICT':
      return {
        title: '이전 요청과 수량이 달라요',
        message: '새로운 요청으로 다시 시도할 수 있도록 초기화했어요. 한 번 더 눌러 주세요.',
        keepClientRequestId: false,
        shouldRefreshSale: false,
        actionKind: 'RETRY',
        code: error.code,
      };
    case 'RESOURCE_NOT_FOUND':
      return {
        title: '판매 상품을 찾을 수 없어요',
        message: '삭제되었거나 존재하지 않는 판매글이에요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: error.code,
      };
    case 'INVALID_INPUT':
      return {
        title: '구매 수량을 확인해 주세요',
        message: error.message || '구매 수량은 1개 이상 100개 이하만 선택할 수 있어요.',
        keepClientRequestId: false,
        shouldRefreshSale: false,
        actionKind: 'NONE',
        code: error.code,
      };
    default:
      return {
        title: '재고를 확보하지 못했어요',
        message: error.message || '잠시 후 다시 시도해 주세요.',
        keepClientRequestId: false,
        shouldRefreshSale: true,
        actionKind: 'REFRESH',
        code: error.code,
      };
  }
}

export function formatRemainingCountdown(expiresAt: string, nowMs: number): CountdownResult {
  const expiresMs = Date.parse(expiresAt);
  if (Number.isNaN(expiresMs)) {
    return {
      remainingMs: 0,
      isExpired: true,
      formatted: '00:00',
    };
  }

  const diff = expiresMs - nowMs;
  if (diff <= 0) {
    return {
      remainingMs: 0,
      isExpired: true,
      formatted: '00:00',
    };
  }

  const totalSeconds = Math.ceil(diff / 1000);
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return {
    remainingMs: diff,
    isExpired: false,
    formatted: `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`,
  };
}
