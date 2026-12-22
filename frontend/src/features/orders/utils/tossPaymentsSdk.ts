import type { PaymentSession } from '../types';

export const TOSS_PAYMENTS_SDK_URL = 'https://js.tosspayments.com/v2/standard';

export interface TossPaymentRequestPayload {
  method: 'CARD';
  amount: {
    currency: string;
    value: number;
  };
  orderId: string;
  orderName: string;
  successUrl: string;
  failUrl: string;
}

export interface TossPaymentInstance {
  requestPayment(payload: TossPaymentRequestPayload): Promise<void>;
}

export interface TossPaymentsInstance {
  ANONYMOUS?: string;
  payment(options: { customerKey: string }): TossPaymentInstance;
}

export interface TossPaymentsFactory {
  (clientKey: string): TossPaymentsInstance;
  ANONYMOUS?: string;
}

declare global {
  interface Window {
    TossPayments?: TossPaymentsFactory;
    __WM_TOSS_CLIENT_KEY__?: string;
  }
}

export class TossSdkClientError extends Error {
  readonly code: string;

  constructor(code: string, message: string) {
    super(message);
    this.name = 'TossSdkClientError';
    this.code = code;
  }
}

let sdkLoadPromise: Promise<TossPaymentsFactory> | null = null;

export function resetTossPaymentsSdkLoader(): void {
  sdkLoadPromise = null;
}

export function loadTossPaymentsSdk(): Promise<TossPaymentsFactory> {
  if (typeof window === 'undefined') {
    return Promise.reject(
      new TossSdkClientError('UNSUPPORTED_ENV', '브라우저 환경에서만 결제를 진행할 수 있어요.'),
    );
  }
  if (typeof window.TossPayments === 'function') {
    return Promise.resolve(window.TossPayments);
  }
  if (sdkLoadPromise) {
    return sdkLoadPromise;
  }

  sdkLoadPromise = new Promise<TossPaymentsFactory>((resolve, reject) => {
    const existing = document.querySelector<HTMLScriptElement>(
      `script[src="${TOSS_PAYMENTS_SDK_URL}"]`,
    );
    if (existing) {
      existing.addEventListener('load', () => {
        if (typeof window.TossPayments === 'function') {
          resolve(window.TossPayments);
        } else {
          sdkLoadPromise = null;
          reject(
            new TossSdkClientError('SDK_INIT_FAILED', '토스 테스트 결제창을 초기화하지 못했어요.'),
          );
        }
      });
      existing.addEventListener('error', () => {
        sdkLoadPromise = null;
        reject(
          new TossSdkClientError(
            'SDK_LOAD_FAILED',
            '토스 테스트 결제 스크립트를 불러오지 못했어요.',
          ),
        );
      });
      return;
    }

    const script = document.createElement('script');
    script.src = TOSS_PAYMENTS_SDK_URL;
    script.async = true;
    script.onload = () => {
      if (typeof window.TossPayments === 'function') {
        resolve(window.TossPayments);
      } else {
        sdkLoadPromise = null;
        reject(
          new TossSdkClientError('SDK_INIT_FAILED', '토스 테스트 결제창을 초기화하지 못했어요.'),
        );
      }
    };
    script.onerror = () => {
      sdkLoadPromise = null;
      script.remove();
      reject(
        new TossSdkClientError('SDK_LOAD_FAILED', '토스 테스트 결제 스크립트를 불러오지 못했어요.'),
      );
    };
    document.head.appendChild(script);
  });

  return sdkLoadPromise;
}

export function buildAbsoluteReturnUrl(path: string, origin: string): string {
  const normalized = path.startsWith('/') ? path : `/${path}`;
  return new URL(normalized, origin).toString();
}

export function extractTossSdkErrorCode(error: unknown): string | null {
  if (error && typeof error === 'object' && 'code' in error) {
    const raw = (error as { code?: unknown }).code;
    if (typeof raw === 'string' && raw.trim()) {
      return raw.trim().slice(0, 100);
    }
  }
  return null;
}

export function resolveTossClientKey(): string {
  const fromEnv = (import.meta.env.VITE_TOSS_CLIENT_KEY as string | undefined)?.trim();
  if (fromEnv) {
    return fromEnv;
  }
  if (typeof window !== 'undefined' && typeof window.__WM_TOSS_CLIENT_KEY__ === 'string') {
    return window.__WM_TOSS_CLIENT_KEY__.trim();
  }
  return '';
}

export async function requestTossTestCardPayment(
  session: PaymentSession,
  clientKey = resolveTossClientKey(),
): Promise<void> {
  if (!clientKey) {
    throw new TossSdkClientError(
      'CLIENT_KEY_MISSING',
      '토스 테스트 결제 키(VITE_TOSS_CLIENT_KEY)가 설정되지 않았어요.',
    );
  }
  if (!Number.isSafeInteger(session.amount) || session.amount <= 0) {
    throw new TossSdkClientError(
      'INVALID_PAYMENT_AMOUNT',
      '결제 금액이 올바르지 않아 테스트 결제창을 열 수 없어요.',
    );
  }

  const TossPayments = await loadTossPaymentsSdk();
  const tossPayments = TossPayments(clientKey);
  const customerKey = TossPayments.ANONYMOUS ?? tossPayments.ANONYMOUS ?? '@@ANONYMOUS';
  const payment = tossPayments.payment({ customerKey });
  const origin = window.location.origin;

  await payment.requestPayment({
    method: 'CARD',
    amount: {
      currency: session.currency || 'KRW',
      value: session.amount,
    },
    orderId: session.order_number,
    orderName: session.order_name,
    successUrl: buildAbsoluteReturnUrl(session.success_path, origin),
    failUrl: buildAbsoluteReturnUrl(session.fail_path, origin),
  });
}
