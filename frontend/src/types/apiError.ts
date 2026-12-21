import type { ApiMeta } from './api';

export type ApiErrorAction =
  'EDIT_INPUT' | 'LOGIN' | 'RELOAD' | 'CHECK_ORDER' | 'RETRY_LATER' | 'NONE';

export type ApiErrorKind = 'api' | 'network' | 'canceled' | 'invalid_response' | 'unknown';

export interface ApiFieldError {
  field: string;
  code: string;
  message: string;
}

export interface ApiErrorPayload {
  code: string;
  message: string;
  fields?: ApiFieldError[];
  action?: ApiErrorAction;
  context?: Record<string, unknown> | null;
}

export interface ApiErrorResponse {
  error: ApiErrorPayload;
  meta?: ApiMeta;
}

export interface ApiErrorInit {
  kind: ApiErrorKind;
  status: number | null;
  code: string;
  message: string;
  fields?: ApiFieldError[];
  action?: ApiErrorAction;
  context?: Record<string, unknown> | null;
  requestId?: string | null;
  serverTime?: string | null;
  retryAfter?: string | null;
  cause?: unknown;
}

export class ApiError extends Error {
  readonly kind: ApiErrorKind;
  readonly status: number | null;
  readonly code: string;
  readonly fields: readonly ApiFieldError[];
  readonly action: ApiErrorAction;
  readonly context: Record<string, unknown> | null;
  readonly requestId: string | null;
  readonly serverTime: string | null;
  readonly retryAfter: string | null;
  readonly cause?: unknown;

  constructor(init: ApiErrorInit) {
    super(init.message);
    this.name = 'ApiError';
    this.kind = init.kind;
    this.status = init.status;
    this.code = init.code;
    this.fields = init.fields ? [...init.fields] : [];
    this.action = init.action ?? 'NONE';
    this.context = init.context ?? null;
    this.requestId = init.requestId ?? null;
    this.serverTime = init.serverTime ?? null;
    this.retryAfter = init.retryAfter ?? null;
    this.cause = init.cause;

    Object.setPrototypeOf(this, new.target.prototype);
  }

  get isCanceled(): boolean {
    return this.kind === 'canceled';
  }

  get isNetworkError(): boolean {
    return this.kind === 'network';
  }

  get isUnauthorized(): boolean {
    return this.status === 401;
  }
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError;
}
