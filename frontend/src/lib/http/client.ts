import axios, { type AxiosInstance, type CreateAxiosDefaults } from 'axios';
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

  const instance = axios.create({
    baseURL: import.meta.env.VITE_API_BASE_URL || '/api/v1',
    withCredentials: true,
    ...axiosConfig,
    headers: {
      Accept: 'application/json',
      ...headers,
    },
  });

  instance.interceptors.request.use(createRequestInterceptor({ getCsrfToken }));

  const { onFulfilled, onRejected } = createResponseInterceptors({
    getUnauthorizedHandler: () => onUnauthorized ?? globalUnauthorizedHandler,
  });
  instance.interceptors.response.use(onFulfilled, onRejected);

  return instance;
}

export const http = createHttpClient();
