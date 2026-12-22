import type { UiBadgeTone } from '../../../components/ui';
import type {
  OrderCounts,
  OrderDetail,
  OrderFilterKey,
  OrderPaymentOperation,
  OrderStatus,
  OrderSummary,
  PaymentStatus,
} from '../types';

export interface OrderFilterOption {
  key: OrderFilterKey;
  label: string;
  countKey: keyof OrderCounts;
}

export const ORDER_FILTER_OPTIONS: readonly OrderFilterOption[] = [
  { key: 'ALL', label: '전체', countKey: 'all' },
  { key: 'PAYMENT_PENDING', label: '결제 확인 중', countKey: 'payment_pending' },
  { key: 'PAID', label: '결제 완료', countKey: 'paid' },
  { key: 'CANCELLED', label: '취소', countKey: 'cancelled' },
  { key: 'FAILED', label: '결제 실패', countKey: 'failed' },
  { key: 'EXPIRED', label: '기한 만료', countKey: 'expired' },
] as const;

const VALID_FILTER_KEYS = new Set<OrderFilterKey>([
  'ALL',
  'PAYMENT_PENDING',
  'PAID',
  'CANCELLED',
  'FAILED',
  'EXPIRED',
]);

export function parseOrderFilterQuery(raw: unknown): OrderFilterKey {
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (typeof value === 'string' && VALID_FILTER_KEYS.has(value as OrderFilterKey)) {
    return value as OrderFilterKey;
  }
  return 'ALL';
}

export function filterKeyToOrderStatus(filter: OrderFilterKey): OrderStatus | undefined {
  return filter === 'ALL' ? undefined : filter;
}

export interface OrderStatusPresentation {
  label: string;
  tone: UiBadgeTone;
  processLabel: string;
  processTone: UiBadgeTone;
  notice: string | null;
  noticeVariant: 'warning' | 'info' | 'error' | 'neutral';
  isUnresolved: boolean;
  unresolvedKind: 'APPROVE' | 'CANCEL' | null;
}

export interface OrderAllowedActions {
  canPay: boolean;
  canCancel: boolean;
  canRecheck: boolean;
}

const APPROVAL_UNRESOLVED_STATUSES = new Set<PaymentStatus>(['APPROVING', 'APPROVAL_UNKNOWN']);
const CANCEL_UNRESOLVED_STATUSES = new Set<PaymentStatus>(['CANCELLING', 'CANCEL_UNKNOWN']);

export function isApprovalUnresolved(
  paymentStatus: PaymentStatus,
  latestOperation?: OrderPaymentOperation | null,
): boolean {
  if (APPROVAL_UNRESOLVED_STATUSES.has(paymentStatus)) {
    return true;
  }
  return (
    latestOperation?.kind === 'APPROVE' &&
    (latestOperation.status === 'IN_FLIGHT' ||
      latestOperation.status === 'PENDING' ||
      latestOperation.status === 'UNKNOWN')
  );
}

export function isCancelUnresolved(
  paymentStatus: PaymentStatus,
  latestOperation?: OrderPaymentOperation | null,
): boolean {
  if (CANCEL_UNRESOLVED_STATUSES.has(paymentStatus)) {
    return true;
  }
  return (
    latestOperation?.kind === 'CANCEL' &&
    (latestOperation.status === 'IN_FLIGHT' ||
      latestOperation.status === 'PENDING' ||
      latestOperation.status === 'UNKNOWN')
  );
}

export function isOrderUnresolved(
  order: Pick<OrderSummary, 'payment_status'> & { latest_operation?: OrderPaymentOperation | null },
): boolean {
  return (
    isApprovalUnresolved(order.payment_status, order.latest_operation) ||
    isCancelUnresolved(order.payment_status, order.latest_operation)
  );
}

export function isSystemLateApprovalCancel(
  order: Pick<OrderDetail, 'cancel_origin' | 'latest_operation'>,
): boolean {
  return (
    order.cancel_origin === 'SYSTEM_LATE_APPROVAL' ||
    order.latest_operation?.origin === 'SYSTEM_LATE_APPROVAL'
  );
}

export function isZeroAmountOrder(
  order: Pick<OrderDetail, 'total_amount' | 'payment_provider'>,
): boolean {
  return order.total_amount === 0 || order.payment_provider === 'NO_CHARGE';
}

export function isCancelRejected(
  order: Pick<OrderDetail, 'status' | 'payment_status' | 'latest_operation'>,
): boolean {
  return (
    order.status === 'PAID' &&
    order.payment_status === 'SUCCEEDED' &&
    order.latest_operation?.kind === 'CANCEL' &&
    order.latest_operation?.status === 'FAILED'
  );
}

function isOrderExpiredAt(expiresAt: string, serverTime?: string | null): boolean {
  const expiresMs = Date.parse(expiresAt);
  if (Number.isNaN(expiresMs)) {
    return false;
  }
  const nowMs = serverTime ? Date.parse(serverTime) : Date.now();
  if (Number.isNaN(nowMs)) {
    return false;
  }
  return expiresMs <= nowMs;
}

export function getPaymentStatusLabel(paymentStatus: PaymentStatus): string {
  switch (paymentStatus) {
    case 'READY':
      return '결제 시작 전';
    case 'APPROVING':
      return '결제 승인 요청 중';
    case 'APPROVAL_UNKNOWN':
      return '승인 결과 확인 중';
    case 'SUCCEEDED':
      return '결제 승인 완료';
    case 'CANCELLING':
      return '전체 취소 요청 중';
    case 'CANCEL_UNKNOWN':
      return '취소 결과 확인 중';
    case 'FAILED':
      return '결제 승인 실패';
    case 'CANCELLED':
      return '전체 취소 완료';
  }
}

export function getOperationOriginLabel(origin: OrderPaymentOperation['origin']): string {
  switch (origin) {
    case 'BUYER':
      return '구매자 요청';
    case 'SYSTEM_LATE_APPROVAL':
      return '지연 승인 자동 취소';
    case 'SYSTEM_RECOVERY':
      return '시스템 결과 확인';
  }
}

export function getOrderStatusPresentation(
  order: Pick<OrderSummary, 'status' | 'payment_status' | 'total_amount' | 'expires_at'> & {
    cancel_origin?: OrderDetail['cancel_origin'];
    latest_operation?: OrderPaymentOperation | null;
  },
  serverTime?: string | null,
): OrderStatusPresentation {
  const processLabel = getPaymentStatusLabel(order.payment_status);

  if (isCancelUnresolved(order.payment_status, order.latest_operation)) {
    return {
      label: '취소 확인 중',
      tone: 'warning',
      processLabel,
      processTone: 'warning',
      notice: '전체 취소 결과를 확인하고 있어요. 완료될 때까지 다시 요청하지 마세요.',
      noticeVariant: 'warning',
      isUnresolved: true,
      unresolvedKind: 'CANCEL',
    };
  }

  if (isApprovalUnresolved(order.payment_status, order.latest_operation)) {
    return {
      label: '결제 확인 중',
      tone: 'warning',
      processLabel,
      processTone: 'warning',
      notice: '결제 결과를 확인하고 있어요. 다시 결제하지 마세요.',
      noticeVariant: 'warning',
      isUnresolved: true,
      unresolvedKind: 'APPROVE',
    };
  }

  switch (order.status) {
    case 'PAYMENT_PENDING': {
      const expired = isOrderExpiredAt(order.expires_at, serverTime);
      if (expired) {
        return {
          label: '기한 만료',
          tone: 'neutral',
          processLabel: '결제 기한 초과',
          processTone: 'neutral',
          notice: '결제 기한이 지나 결제를 진행할 수 없어요.',
          noticeVariant: 'neutral',
          isUnresolved: false,
          unresolvedKind: null,
        };
      }
      return {
        label: '결제 대기',
        tone: 'info',
        processLabel,
        processTone: 'info',
        notice: '결제 기한 안에 테스트 결제를 완료해 주세요.',
        noticeVariant: 'info',
        isUnresolved: false,
        unresolvedKind: null,
      };
    }
    case 'PAID':
      return {
        label: '결제 완료',
        tone: 'positive',
        processLabel,
        processTone: 'positive',
        notice: null,
        noticeVariant: 'neutral',
        isUnresolved: false,
        unresolvedKind: null,
      };
    case 'CANCELLED': {
      const isLateCancel =
        order.cancel_origin === 'SYSTEM_LATE_APPROVAL' ||
        order.latest_operation?.origin === 'SYSTEM_LATE_APPROVAL';
      return {
        label: '취소',
        tone: 'neutral',
        processLabel: isLateCancel ? '지연 승인 자동 전액 취소' : processLabel,
        processTone: 'neutral',
        notice: isLateCancel
          ? '결제 기한 이후 승인이 확인되어 시스템이 자동으로 전액 취소했어요.'
          : null,
        noticeVariant: 'neutral',
        isUnresolved: false,
        unresolvedKind: null,
      };
    }
    case 'FAILED':
      return {
        label: '결제 실패',
        tone: 'error',
        processLabel,
        processTone: 'error',
        notice: '결제가 승인되지 않았어요. 재고가 남아 있다면 상품 상세에서 새로 주문할 수 있어요.',
        noticeVariant: 'error',
        isUnresolved: false,
        unresolvedKind: null,
      };
    case 'EXPIRED':
      return {
        label: '기한 만료',
        tone: 'neutral',
        processLabel: '결제 기한 초과 종료',
        processTone: 'neutral',
        notice: '결제 기한이 지나 주문이 자동으로 종료되었어요.',
        noticeVariant: 'neutral',
        isUnresolved: false,
        unresolvedKind: null,
      };
  }
}

export function resolveOrderAllowedActions(
  order: OrderDetail,
  serverTime?: string | null,
): OrderAllowedActions {
  const unresolved = isOrderUnresolved(order);
  if (unresolved) {
    return {
      canPay: false,
      canCancel: false,
      canRecheck: true,
    };
  }

  const derivedCanPay =
    order.status === 'PAYMENT_PENDING' &&
    order.payment_status === 'READY' &&
    order.total_amount > 0 &&
    !isOrderExpiredAt(order.expires_at, serverTime);

  const derivedCanCancel = order.status === 'PAID' && order.payment_status === 'SUCCEEDED';

  return {
    canPay: typeof order.can_pay === 'boolean' ? order.can_pay && derivedCanPay : derivedCanPay,
    canCancel:
      typeof order.can_cancel === 'boolean'
        ? order.can_cancel && derivedCanCancel
        : derivedCanCancel,
    canRecheck: false,
  };
}

export function formatKrw(amount: number): string {
  return `${Math.max(0, amount).toLocaleString('ko-KR')}원`;
}

export function formatOrderDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return '-';
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  const formatter = new Intl.DateTimeFormat('ko-KR', {
    timeZone: 'Asia/Seoul',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });
  const parts = formatter.formatToParts(date);
  const get = (type: Intl.DateTimeFormatPartTypes) =>
    parts.find((part) => part.type === type)?.value ?? '';
  return `${get('year')}.${get('month')}.${get('day')} ${get('hour')}:${get('minute')}`;
}
