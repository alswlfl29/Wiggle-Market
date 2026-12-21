import axios, { AxiosError, AxiosHeaders } from 'axios';
import {
  ApiError,
  isApiError,
  type ApiErrorAction,
  type ApiFieldError,
} from '../../types/apiError';

const VALID_ACTIONS = new Set<ApiErrorAction>([
  'EDIT_INPUT',
  'LOGIN',
  'RELOAD',
  'CHECK_ORDER',
  'RETRY_LATER',
  'NONE',
]);

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function parseAction(value: unknown, fallback: ApiErrorAction): ApiErrorAction {
  if (typeof value === 'string' && VALID_ACTIONS.has(value as ApiErrorAction)) {
    return value as ApiErrorAction;
  }
  return fallback;
}

function parseFields(value: unknown): ApiFieldError[] {
  if (!Array.isArray(value)) {
    return [];
  }

  const parsed: ApiFieldError[] = [];
  for (const item of value) {
    if (
      isRecord(item) &&
      typeof item.field === 'string' &&
      typeof item.code === 'string' &&
      typeof item.message === 'string'
    ) {
      parsed.push({
        field: item.field,
        code: item.code,
        message: item.message,
      });
    }
  }
  return parsed;
}

function readRetryAfter(headers: unknown): string | null {
  if (!headers) {
    return null;
  }
  if (headers instanceof AxiosHeaders) {
    const value = headers.get('retry-after');
    return value == null ? null : String(value);
  }
  if (isRecord(headers)) {
    const value = headers['retry-after'] ?? headers['Retry-After'];
    return value == null ? null : String(value);
  }
  return null;
}

function isCanceledError(error: unknown): boolean {
  if (axios.isCancel(error)) {
    return true;
  }
  if (error instanceof AxiosError && error.code === AxiosError.ERR_CANCELED) {
    return true;
  }
  if (error instanceof Error && (error.name === 'CanceledError' || error.name === 'AbortError')) {
    return true;
  }
  return false;
}

function defaultCodeForStatus(status: number): string {
  switch (status) {
    case 400:
      return 'INVALID_INPUT';
    case 401:
      return 'UNAUTHENTICATED';
    case 403:
      return 'FORBIDDEN';
    case 404:
      return 'RESOURCE_NOT_FOUND';
    case 409:
      return 'STATE_CONFLICT';
    case 413:
      return 'FILE_TOO_LARGE';
    case 415:
      return 'UNSUPPORTED_MEDIA_TYPE';
    case 429:
      return 'RATE_LIMITED';
    case 502:
      return 'EXTERNAL_LOOKUP_UNAVAILABLE';
    case 503:
      return 'SERVICE_UNAVAILABLE';
    default:
      return status >= 500 ? 'INTERNAL_ERROR' : `HTTP_${status}`;
  }
}

function defaultActionForStatus(status: number): ApiErrorAction {
  if (status === 401) {
    return 'LOGIN';
  }
  if (status === 429 || status === 502 || status === 503) {
    return 'RETRY_LATER';
  }
  return 'NONE';
}

function defaultMessageForStatus(status: number): string {
  if (status === 401) {
    return '로그인이 필요하거나 인증이 만료되었습니다.';
  }
  if (status === 403) {
    return '요청을 수행할 권한이 없습니다.';
  }
  if (status === 404) {
    return '요청한 정보를 찾을 수 없습니다.';
  }
  if (status >= 500) {
    return '일시적인 서버 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.';
  }
  return '요청을 처리하지 못했습니다.';
}

export function normalizeApiError(error: unknown): ApiError {
  if (isApiError(error)) {
    return error;
  }

  if (isCanceledError(error)) {
    return new ApiError({
      kind: 'canceled',
      status: null,
      code: 'REQUEST_CANCELED',
      message: '요청이 취소되었습니다.',
      action: 'NONE',
      cause: error,
    });
  }

  if (axios.isAxiosError(error)) {
    const response = error.response;

    if (!response) {
      const isTimeout =
        error.code === AxiosError.ECONNABORTED || error.code === AxiosError.ETIMEDOUT;
      return new ApiError({
        kind: 'network',
        status: null,
        code: isTimeout ? 'REQUEST_TIMEOUT' : 'NETWORK_ERROR',
        message: isTimeout
          ? '응답 시간이 초과되었습니다. 네트워크 상태를 확인한 뒤 다시 시도해 주세요.'
          : '네트워크 연결을 확인한 뒤 다시 시도해 주세요.',
        action: 'RETRY_LATER',
        cause: error,
      });
    }

    const status = response.status;
    const body = response.data;
    const rawError = isRecord(body) && isRecord(body.error) ? body.error : null;
    const rawMeta = isRecord(body) && isRecord(body.meta) ? body.meta : null;

    const code =
      rawError && typeof rawError.code === 'string' && rawError.code.trim().length > 0
        ? rawError.code
        : defaultCodeForStatus(status);
    const message =
      rawError && typeof rawError.message === 'string' && rawError.message.trim().length > 0
        ? rawError.message
        : defaultMessageForStatus(status);
    const fields = rawError ? parseFields(rawError.fields) : [];
    const action = parseAction(rawError?.action, defaultActionForStatus(status));
    const context = rawError && isRecord(rawError.context) ? rawError.context : null;
    const requestId = rawMeta && typeof rawMeta.request_id === 'string' ? rawMeta.request_id : null;
    const serverTime =
      rawMeta && typeof rawMeta.server_time === 'string' ? rawMeta.server_time : null;
    const retryAfter = readRetryAfter(response.headers);

    return new ApiError({
      kind: 'api',
      status,
      code,
      message,
      fields,
      action,
      context,
      requestId,
      serverTime,
      retryAfter,
      cause: error,
    });
  }

  return new ApiError({
    kind: 'unknown',
    status: null,
    code: 'UNKNOWN_ERROR',
    message:
      error instanceof Error && error.message ? error.message : '알 수 없는 오류가 발생했습니다.',
    action: 'NONE',
    cause: error,
  });
}
