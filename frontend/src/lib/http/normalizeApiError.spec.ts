import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios';
import { describe, expect, it } from 'vitest';
import { ApiError } from '../../types/apiError';
import { normalizeApiError } from './normalizeApiError';

const dummyConfig = {
  headers: new AxiosHeaders(),
} as InternalAxiosRequestConfig;

describe('normalizeApiError', () => {
  it('normalizes structured backend API errors including fields, context, meta, and Retry-After', () => {
    const axiosError = new AxiosError(
      'Too Many Requests',
      AxiosError.ERR_BAD_REQUEST,
      dummyConfig,
      {},
      {
        status: 429,
        statusText: 'Too Many Requests',
        headers: new AxiosHeaders({ 'Retry-After': '30' }),
        config: dummyConfig,
        data: {
          error: {
            code: 'RATE_LIMITED',
            message: '요청이 너무 많습니다.',
            fields: [
              {
                field: 'quantity',
                code: 'OUT_OF_RANGE',
                message: '수량은 1 이상이어야 합니다.',
              },
            ],
            action: 'RETRY_LATER',
            context: { remaining_seconds: 30 },
          },
          meta: {
            request_id: 'req-429',
            server_time: '2026-12-21T05:10:00.000000Z',
          },
        },
      },
    );

    const normalized = normalizeApiError(axiosError);

    expect(normalized).toBeInstanceOf(ApiError);
    expect(normalized.kind).toBe('api');
    expect(normalized.status).toBe(429);
    expect(normalized.code).toBe('RATE_LIMITED');
    expect(normalized.message).toBe('요청이 너무 많습니다.');
    expect(normalized.action).toBe('RETRY_LATER');
    expect(normalized.fields).toEqual([
      {
        field: 'quantity',
        code: 'OUT_OF_RANGE',
        message: '수량은 1 이상이어야 합니다.',
      },
    ]);
    expect(normalized.context).toEqual({ remaining_seconds: 30 });
    expect(normalized.requestId).toBe('req-429');
    expect(normalized.serverTime).toBe('2026-12-21T05:10:00.000000Z');
    expect(normalized.retryAfter).toBe('30');
  });

  it('normalizes timeout errors as network ApiError with REQUEST_TIMEOUT code', () => {
    const timeoutError = new AxiosError(
      'timeout of 5000ms exceeded',
      AxiosError.ECONNABORTED,
      dummyConfig,
      {},
    );

    const normalized = normalizeApiError(timeoutError);

    expect(normalized.kind).toBe('network');
    expect(normalized.isNetworkError).toBe(true);
    expect(normalized.status).toBeNull();
    expect(normalized.code).toBe('REQUEST_TIMEOUT');
    expect(normalized.action).toBe('RETRY_LATER');
  });

  it('falls back safely when error response body is not a JSON error envelope', () => {
    const gatewayError = new AxiosError(
      'Bad Gateway',
      AxiosError.ERR_BAD_RESPONSE,
      dummyConfig,
      {},
      {
        status: 502,
        statusText: 'Bad Gateway',
        headers: new AxiosHeaders(),
        config: dummyConfig,
        data: '<html>502 Bad Gateway</html>',
      },
    );

    const normalized = normalizeApiError(gatewayError);

    expect(normalized.kind).toBe('api');
    expect(normalized.status).toBe(502);
    expect(normalized.code).toBe('EXTERNAL_LOOKUP_UNAVAILABLE');
    expect(normalized.action).toBe('RETRY_LATER');
    expect(normalized.fields).toEqual([]);
  });
});
