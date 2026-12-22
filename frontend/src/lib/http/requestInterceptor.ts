import { AxiosHeaders, type InternalAxiosRequestConfig } from 'axios';
import { ApiError } from '../../types/apiError';
import { isOffline } from '../pwa/networkStatus';

export const CSRF_COOKIE_NAME = 'wm_csrf';
export const CSRF_HEADER_NAME = 'X-CSRF-Token';

const MUTATING_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

export interface RequestInterceptorOptions {
  getCsrfToken?: () => string | null;
}

export function readCookie(name: string): string | null {
  if (typeof document === 'undefined' || !document.cookie) {
    return null;
  }

  const target = `${name}=`;
  const entries = document.cookie.split(';');
  for (const entry of entries) {
    const trimmed = entry.trim();
    if (trimmed.startsWith(target)) {
      const rawValue = trimmed.slice(target.length);
      if (!rawValue) {
        return null;
      }
      try {
        return decodeURIComponent(rawValue);
      } catch {
        return rawValue;
      }
    }
  }
  return null;
}

function isFormDataBody(data: unknown): boolean {
  return typeof FormData !== 'undefined' && data instanceof FormData;
}

function isBinaryOrFormUrlEncodedBody(data: unknown): boolean {
  if (typeof URLSearchParams !== 'undefined' && data instanceof URLSearchParams) {
    return true;
  }
  if (typeof Blob !== 'undefined' && data instanceof Blob) {
    return true;
  }
  if (
    typeof ArrayBuffer !== 'undefined' &&
    (data instanceof ArrayBuffer || ArrayBuffer.isView(data))
  ) {
    return true;
  }
  return false;
}

export function createRequestInterceptor(options: RequestInterceptorOptions = {}) {
  const getCsrfToken = options.getCsrfToken ?? (() => readCookie(CSRF_COOKIE_NAME));

  return (config: InternalAxiosRequestConfig): InternalAxiosRequestConfig => {
    const method = (config.method ?? 'GET').toUpperCase();
    if (MUTATING_METHODS.has(method) && isOffline()) {
      // 오프라인에서는 주문·전송 등 변경 요청을 보내지 않고 성공으로 보이지 않게 차단한다.
      throw new ApiError({
        kind: 'network',
        status: null,
        code: 'OFFLINE',
        message: '오프라인 상태에서는 변경할 수 없어요. 인터넷에 연결한 뒤 다시 시도해 주세요.',
        action: 'RETRY_LATER',
      });
    }

    const headers = AxiosHeaders.from(config.headers);

    if (config.withCredentials === undefined) {
      config.withCredentials = true;
    }

    if (!headers.has('Accept')) {
      headers.set('Accept', 'application/json');
    }

    if (isFormDataBody(config.data)) {
      // Axios가 FormData를 JSON이나 x-www-form-urlencoded로 변환하지 않고
      // 브라우저가 multipart/form-data boundary를 자동 설정하도록 Content-Type을 비활성화한다.
      headers.setContentType(false);
    } else if (
      config.data !== undefined &&
      config.data !== null &&
      !isBinaryOrFormUrlEncodedBody(config.data) &&
      !headers.has('Content-Type')
    ) {
      headers.set('Content-Type', 'application/json');
    }

    if (MUTATING_METHODS.has(method) && !headers.has(CSRF_HEADER_NAME)) {
      const csrfToken = getCsrfToken();
      if (csrfToken) {
        headers.set(CSRF_HEADER_NAME, csrfToken);
      }
    }

    config.headers = headers;
    return config;
  };
}
