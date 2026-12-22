import type { PaymentSession } from '../types';

const LAST_ORDER_REQUEST_ID_KEY = 'wm:payment:last-request-id';
const EXPECTED_SESSION_PREFIX = 'wm:payment:expected:';
const RECHECK_HINT_PREFIX = 'wm:payment:recheck-hint:';
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const POSITIVE_ID_PATTERN = /^[1-9][0-9]*$/;

export interface ExpectedPaymentSession {
  order_id: string;
  order_number: string;
  amount: number;
  expires_at: string;
}

export function isValidOrderId(orderId: string | null | undefined): orderId is string {
  return typeof orderId === 'string' && POSITIVE_ID_PATTERN.test(orderId);
}

export function saveLastOrderRequestId(requestId: string): void {
  if (!UUID_PATTERN.test(requestId)) {
    return;
  }
  try {
    sessionStorage.setItem(LAST_ORDER_REQUEST_ID_KEY, requestId);
  } catch {
    // sessionStorage unavailable
  }
}

export function getLastOrderRequestId(): string | null {
  try {
    const saved = sessionStorage.getItem(LAST_ORDER_REQUEST_ID_KEY);
    return saved && UUID_PATTERN.test(saved) ? saved : null;
  } catch {
    return null;
  }
}

export function clearLastOrderRequestId(): void {
  try {
    sessionStorage.removeItem(LAST_ORDER_REQUEST_ID_KEY);
  } catch {
    // sessionStorage unavailable
  }
}

export function saveExpectedPaymentSession(session: PaymentSession): void {
  if (!isValidOrderId(session.order_id)) {
    return;
  }
  const payload: ExpectedPaymentSession = {
    order_id: session.order_id,
    order_number: session.order_number,
    amount: session.amount,
    expires_at: session.expires_at,
  };
  try {
    sessionStorage.setItem(
      `${EXPECTED_SESSION_PREFIX}${session.order_id}`,
      JSON.stringify(payload),
    );
  } catch {
    // sessionStorage unavailable
  }
}

export function getExpectedPaymentSession(orderId: string): ExpectedPaymentSession | null {
  if (!isValidOrderId(orderId)) {
    return null;
  }
  try {
    const raw = sessionStorage.getItem(`${EXPECTED_SESSION_PREFIX}${orderId}`);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<ExpectedPaymentSession>;
    if (
      typeof parsed.order_id === 'string' &&
      typeof parsed.order_number === 'string' &&
      typeof parsed.amount === 'number' &&
      Number.isSafeInteger(parsed.amount) &&
      parsed.amount > 0 &&
      typeof parsed.expires_at === 'string'
    ) {
      return {
        order_id: parsed.order_id,
        order_number: parsed.order_number,
        amount: parsed.amount,
        expires_at: parsed.expires_at,
      };
    }
    return null;
  } catch {
    return null;
  }
}

export function savePendingRecheckHint(orderId: string, seconds: number | null | undefined): void {
  if (!isValidOrderId(orderId) || typeof seconds !== 'number' || !Number.isFinite(seconds)) {
    return;
  }
  const clamped = Math.min(60, Math.max(1, Math.round(seconds)));
  try {
    sessionStorage.setItem(`${RECHECK_HINT_PREFIX}${orderId}`, String(clamped));
  } catch {
    // sessionStorage unavailable
  }
}

export function consumePendingRecheckHint(orderId: string): number | null {
  if (!isValidOrderId(orderId)) {
    return null;
  }
  try {
    const key = `${RECHECK_HINT_PREFIX}${orderId}`;
    const raw = sessionStorage.getItem(key);
    sessionStorage.removeItem(key);
    if (!raw) {
      return null;
    }
    const parsed = Number(raw);
    if (!Number.isFinite(parsed) || parsed <= 0) {
      return null;
    }
    return Math.min(60, Math.max(1, Math.round(parsed)));
  } catch {
    return null;
  }
}

export function clearPaymentContext(orderId?: string | null): void {
  if (orderId && isValidOrderId(orderId)) {
    try {
      sessionStorage.removeItem(`${EXPECTED_SESSION_PREFIX}${orderId}`);
      sessionStorage.removeItem(`${RECHECK_HINT_PREFIX}${orderId}`);
    } catch {
      // sessionStorage unavailable
    }
  }
  clearLastOrderRequestId();
}
