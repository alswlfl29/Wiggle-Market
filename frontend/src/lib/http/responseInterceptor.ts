import axios, { type AxiosResponse } from 'axios';
import { isApiResponse } from '../../types/api';
import { ApiError } from '../../types/apiError';
import { normalizeApiError } from './normalizeApiError';

export type UnauthorizedHandler = (error: ApiError) => void;

export interface ResponseInterceptorOptions {
  getUnauthorizedHandler?: () => UnauthorizedHandler | null;
}

const NON_JSON_RESPONSE_TYPES = new Set(['blob', 'arraybuffer', 'stream', 'text', 'document']);

function expectsJsonEnvelope(response: AxiosResponse): boolean {
  if (response.status === 204 || response.status === 205 || response.status === 304) {
    return false;
  }

  const responseType = response.config.responseType;
  if (responseType && NON_JSON_RESPONSE_TYPES.has(responseType)) {
    return false;
  }

  return true;
}

export function createResponseInterceptors(options: ResponseInterceptorOptions = {}) {
  const onFulfilled = (response: AxiosResponse): AxiosResponse => {
    if (!expectsJsonEnvelope(response)) {
      return response;
    }

    if (!isApiResponse(response.data)) {
      throw new ApiError({
        kind: 'invalid_response',
        status: response.status,
        code: 'INVALID_RESPONSE',
        message: '서버 응답 형식이 올바르지 않습니다.',
        action: 'RELOAD',
        cause: response,
      });
    }

    return response;
  };

  const onRejected = (error: unknown): Promise<never> => {
    const apiError = normalizeApiError(error);
    const skipAuthHandler = axios.isAxiosError(error) && Boolean(error.config?.skipAuthHandler);

    if (apiError.isUnauthorized && apiError.code !== 'SIGNUP_TICKET_EXPIRED' && !skipAuthHandler) {
      const handler = options.getUnauthorizedHandler?.();
      if (handler) {
        try {
          handler(apiError);
        } catch {
          // 인증 만료 후속 처리 오류가 원래의 ApiError 전파를 덮지 않도록 보호한다.
        }
      }
    }

    return Promise.reject(apiError);
  };

  return { onFulfilled, onRejected };
}
