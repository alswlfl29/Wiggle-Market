import {
  AxiosError,
  AxiosHeaders,
  type AxiosAdapter,
  type InternalAxiosRequestConfig,
} from 'axios';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { ApiId, ApiResponse, ApiSeq } from '../../types/api';
import { ApiError, isApiError } from '../../types/apiError';
import {
  CSRF_COOKIE_NAME,
  CSRF_HEADER_NAME,
  createHttpClient,
  setUnauthorizedHandler,
} from './index';

function createJsonResponse<T>(config: InternalAxiosRequestConfig, data: T, status = 200) {
  return {
    data: {
      data,
      meta: {
        request_id: 'req-001',
        server_time: '2026-12-21T05:00:00.123456Z',
      },
    } satisfies ApiResponse<T>,
    status,
    statusText: status === 201 ? 'Created' : 'OK',
    headers: { 'content-type': 'application/json' },
    config,
  };
}

describe('common http client', () => {
  afterEach(() => {
    setUnauthorizedHandler(null);
    document.cookie = `${CSRF_COOKIE_NAME}=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/`;
  });

  it('returns response.data contract for JSON responses and preserves string ID/Seq values', async () => {
    interface SampleItem {
      id: ApiId;
      last_seen_seq: ApiSeq;
      next_seq: ApiSeq;
      amount: number;
    }

    const adapter = vi.fn<AxiosAdapter>(async (config) => {
      expect(config.withCredentials).toBe(true);
      expect(config.headers.get('Accept')).toBe('application/json');
      expect(config.headers.get('Authorization')).toBeUndefined();
      expect(config.headers.get(CSRF_HEADER_NAME)).toBeUndefined();

      return createJsonResponse<SampleItem>(config, {
        id: '9007199254740993',
        last_seen_seq: '0',
        next_seq: '9007199254740999',
        amount: 15000,
      });
    });

    const client = createHttpClient({ adapter });
    const response = await client.get<ApiResponse<SampleItem>>('/orders/9007199254740993');

    expect(response.status).toBe(200);
    expect(response.data.data.id).toBe('9007199254740993');
    expect(typeof response.data.data.id).toBe('string');
    expect(response.data.data.last_seen_seq).toBe('0');
    expect(typeof response.data.data.last_seen_seq).toBe('string');
    expect(response.data.data.next_seq).toBe('9007199254740999');
    expect(response.data.meta.request_id).toBe('req-001');
  });

  it('allows 204 No Content and non-JSON binary responses without JSON envelope', async () => {
    const adapter = vi.fn<AxiosAdapter>(async (config) => {
      if (config.url === '/auth/logout') {
        return {
          data: '',
          status: 204,
          statusText: 'No Content',
          headers: {},
          config,
        };
      }

      return {
        data: new Blob(['image-bytes'], { type: 'image/png' }),
        status: 200,
        statusText: 'OK',
        headers: { 'content-type': 'image/png' },
        config,
      };
    });

    const client = createHttpClient({ adapter });

    const logoutResponse = await client.post('/auth/logout');
    expect(logoutResponse.status).toBe(204);

    const fileResponse = await client.get<Blob>('/files/10', { responseType: 'blob' });
    expect(fileResponse.status).toBe(200);
    expect(fileResponse.data).toBeInstanceOf(Blob);
  });

  it('rejects malformed JSON response with ApiError instead of returning invalid data', async () => {
    const adapter = vi.fn<AxiosAdapter>(async (config) => ({
      data: '<html>gateway</html>',
      status: 200,
      statusText: 'OK',
      headers: { 'content-type': 'text/html' },
      config,
    }));

    const client = createHttpClient({ adapter });

    await expect(client.get('/products')).rejects.toMatchObject({
      name: 'ApiError',
      kind: 'invalid_response',
      status: 200,
      code: 'INVALID_RESPONSE',
      action: 'RELOAD',
    });
  });

  it('reads wm_csrf cookie per mutating request and handles FormData without forcing JSON Content-Type', async () => {
    const seenRequests: Array<{
      method: string;
      csrf: unknown;
      contentType: unknown;
      accept: unknown;
      isFormData: boolean;
    }> = [];

    const adapter = vi.fn<AxiosAdapter>(async (config) => {
      seenRequests.push({
        method: (config.method ?? '').toUpperCase(),
        csrf: config.headers.get(CSRF_HEADER_NAME),
        contentType: config.headers.get('Content-Type'),
        accept: config.headers.get('Accept'),
        isFormData: config.data instanceof FormData,
      });
      return createJsonResponse(config, { ok: true }, 201);
    });

    const client = createHttpClient({ adapter });

    document.cookie = `${CSRF_COOKIE_NAME}=csrf-token-v1; path=/`;
    await client.post('/orders', { quantity: 1 });

    document.cookie = `${CSRF_COOKIE_NAME}=csrf-token-v2; path=/`;
    const formData = new FormData();
    formData.append('purpose', 'PRODUCT_IMAGE');
    formData.append('file', new Blob(['hello'], { type: 'text/plain' }), 'sample.txt');

    await client.post('/files', formData, {
      headers: { 'Content-Type': 'application/json' },
    });

    await client.get('/orders');

    expect(seenRequests).toEqual([
      {
        method: 'POST',
        csrf: 'csrf-token-v1',
        contentType: 'application/json',
        accept: 'application/json',
        isFormData: false,
      },
      {
        method: 'POST',
        csrf: 'csrf-token-v2',
        contentType: false,
        accept: 'application/json',
        isFormData: true,
      },
      {
        method: 'GET',
        csrf: undefined,
        contentType: undefined,
        accept: 'application/json',
        isFormData: false,
      },
    ]);
  });

  it('invokes unauthorized handler on 401 and rejects with ApiError without returning empty success data', async () => {
    const onUnauthorized = vi.fn();
    const adapter = vi.fn<AxiosAdapter>(async (config) => {
      throw new AxiosError(
        'Request failed with status code 401',
        AxiosError.ERR_BAD_REQUEST,
        config,
        {},
        {
          status: 401,
          statusText: 'Unauthorized',
          headers: new AxiosHeaders(),
          config,
          data: {
            error: {
              code: 'TOKEN_EXPIRED',
              message: '인증이 만료되었습니다.',
              fields: [],
              action: 'LOGIN',
              context: null,
            },
            meta: {
              request_id: 'req-401',
              server_time: '2026-12-21T05:01:00.000000Z',
            },
          },
        },
      );
    });

    setUnauthorizedHandler(onUnauthorized);
    const client = createHttpClient({ adapter });

    let caught: unknown;
    try {
      await client.get('/members/me');
    } catch (error) {
      caught = error;
    }

    expect(isApiError(caught)).toBe(true);
    const apiError = caught as ApiError;
    expect(apiError.kind).toBe('api');
    expect(apiError.status).toBe(401);
    expect(apiError.code).toBe('TOKEN_EXPIRED');
    expect(apiError.action).toBe('LOGIN');
    expect(apiError.isUnauthorized).toBe(true);
    expect(apiError.requestId).toBe('req-401');
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
    expect(onUnauthorized).toHaveBeenCalledWith(apiError);

    onUnauthorized.mockClear();
    await expect(client.get('/members/me', { skipAuthHandler: true })).rejects.toMatchObject({
      status: 401,
      code: 'TOKEN_EXPIRED',
    });
    expect(onUnauthorized).not.toHaveBeenCalled();

    const signupTicketAdapter = vi.fn<AxiosAdapter>(async (config) => {
      throw new AxiosError(
        'Request failed with status code 401',
        AxiosError.ERR_BAD_REQUEST,
        config,
        {},
        {
          status: 401,
          statusText: 'Unauthorized',
          headers: new AxiosHeaders(),
          config,
          data: {
            error: {
              code: 'SIGNUP_TICKET_EXPIRED',
              message: '가입 티켓이 만료되었습니다.',
              fields: [],
              action: 'LOGIN',
              context: null,
            },
            meta: {
              request_id: 'req-401-signup',
              server_time: '2026-12-21T05:01:30.000000Z',
            },
          },
        },
      );
    });

    const signupClient = createHttpClient({ adapter: signupTicketAdapter });
    await expect(signupClient.post('/auth/signup/member', {})).rejects.toMatchObject({
      status: 401,
      code: 'SIGNUP_TICKET_EXPIRED',
    });
    expect(onUnauthorized).not.toHaveBeenCalled();
  });

  it('normalizes custom lowercase Accept header option without duplication', async () => {
    const adapter = vi.fn<AxiosAdapter>(async (config) => {
      expect(config.headers.get('Accept')).toBe('text/plain');
      return {
        data: 'ok',
        status: 200,
        statusText: 'OK',
        headers: { 'content-type': 'text/plain' },
        config,
      };
    });

    const client = createHttpClient({
      adapter,
      headers: { accept: 'text/plain' },
    });

    const response = await client.get<string>('/health', { responseType: 'text' });
    expect(response.data).toBe('ok');
  });

  it('distinguishes network failure and request cancellation as ApiError', async () => {
    const networkAdapter = vi.fn<AxiosAdapter>(async (config) => {
      throw new AxiosError('Network Error', AxiosError.ERR_NETWORK, config, {});
    });
    const networkClient = createHttpClient({ adapter: networkAdapter });

    let networkError: unknown;
    try {
      await networkClient.get('/sales');
    } catch (error) {
      networkError = error;
    }

    expect(isApiError(networkError)).toBe(true);
    expect((networkError as ApiError).kind).toBe('network');
    expect((networkError as ApiError).isNetworkError).toBe(true);
    expect((networkError as ApiError).isCanceled).toBe(false);
    expect((networkError as ApiError).status).toBeNull();
    expect((networkError as ApiError).code).toBe('NETWORK_ERROR');

    const cancelAdapter = vi.fn<AxiosAdapter>(
      (config) =>
        new Promise((_resolve, reject) => {
          const signal = config.signal;
          const onAbort = () => {
            reject(new AxiosError('canceled', AxiosError.ERR_CANCELED, config));
          };
          if (signal?.aborted) {
            onAbort();
            return;
          }
          signal?.addEventListener?.('abort', onAbort);
        }),
    );

    const cancelClient = createHttpClient({ adapter: cancelAdapter });
    const controller = new AbortController();
    const pending = cancelClient.get('/sales', { signal: controller.signal });
    controller.abort();

    let canceledError: unknown;
    try {
      await pending;
    } catch (error) {
      canceledError = error;
    }

    expect(isApiError(canceledError)).toBe(true);
    expect((canceledError as ApiError).kind).toBe('canceled');
    expect((canceledError as ApiError).isCanceled).toBe(true);
    expect((canceledError as ApiError).isNetworkError).toBe(false);
    expect((canceledError as ApiError).status).toBeNull();
    expect((canceledError as ApiError).code).toBe('REQUEST_CANCELED');
  });

  it('never automatically retries mutating requests without UUID on server or transport failure', async () => {
    const serverFailAdapter = vi.fn<AxiosAdapter>(async (config) => {
      throw new AxiosError(
        'Internal Server Error',
        AxiosError.ERR_BAD_RESPONSE,
        config,
        {},
        {
          status: 500,
          statusText: 'Internal Server Error',
          headers: new AxiosHeaders(),
          config,
          data: {
            error: {
              code: 'INTERNAL_ERROR',
              message: '서버 오류',
              fields: [],
              action: 'CHECK_ORDER',
              context: null,
            },
            meta: {
              request_id: 'req-500',
              server_time: '2026-12-21T05:02:00.000000Z',
            },
          },
        },
      );
    });

    const serverClient = createHttpClient({ adapter: serverFailAdapter });
    await expect(
      serverClient.post('/order-reservations', { sale_id: '100', quantity: 1 }),
    ).rejects.toMatchObject({
      status: 500,
      code: 'INTERNAL_ERROR',
      action: 'CHECK_ORDER',
    });
    expect(serverFailAdapter).toHaveBeenCalledTimes(1);

    const transportFailAdapter = vi.fn<AxiosAdapter>(async (config) => {
      throw new AxiosError('Network Error', AxiosError.ERR_NETWORK, config, {});
    });

    const transportClient = createHttpClient({ adapter: transportFailAdapter });
    await expect(
      transportClient.patch('/members/me', { nickname: '꼬물맘' }),
    ).rejects.toMatchObject({
      kind: 'network',
      code: 'NETWORK_ERROR',
    });
    expect(transportFailAdapter).toHaveBeenCalledTimes(1);
  });
});
