import axios, {
  AxiosHeaders,
  type AxiosInstance,
  type CreateAxiosDefaults,
  type RawAxiosHeaders,
} from 'axios';
import { createRequestInterceptor, type RequestInterceptorOptions } from './requestInterceptor';
import { createResponseInterceptors, type UnauthorizedHandler } from './responseInterceptor';

declare module 'axios' {
  export interface AxiosRequestConfig {
    skipAuthHandler?: boolean;
  }
}

export interface CreateHttpClientOptions extends CreateAxiosDefaults, RequestInterceptorOptions {
  onUnauthorized?: UnauthorizedHandler;
}

let globalUnauthorizedHandler: UnauthorizedHandler | null = null;

export function setUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  globalUnauthorizedHandler = handler;
}

export function createHttpClient(options: CreateHttpClientOptions = {}): AxiosInstance {
  const { getCsrfToken, onUnauthorized, headers, ...axiosConfig } = options;
  const defaultHeaders = AxiosHeaders.from(headers as AxiosHeaders | RawAxiosHeaders | undefined);
  if (!defaultHeaders.has('Accept')) {
    defaultHeaders.set('Accept', 'application/json');
  }

  const instance = axios.create({
    baseURL: import.meta.env.VITE_API_BASE_URL || '/api/v1',
    withCredentials: true,
    ...axiosConfig,
    headers: defaultHeaders,
  });

  instance.interceptors.request.use(createRequestInterceptor({ getCsrfToken }));

  const { onFulfilled, onRejected } = createResponseInterceptors({
    getUnauthorizedHandler: () => onUnauthorized ?? globalUnauthorizedHandler,
  });
  instance.interceptors.response.use(onFulfilled, onRejected);

  return instance;
}

export const http = createHttpClient();

// Rotate the scope after logout so new public/login requests can proceed.
let requestScope = new AbortController();
export function abortHttpRequests(): void {
  requestScope.abort();
  requestScope = new AbortController();
}
http.interceptors.request.use((config) => {
  config.signal = config.signal
    ? AbortSignal.any([config.signal as AbortSignal, requestScope.signal])
    : requestScope.signal;
  return config;
});
