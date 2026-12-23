import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type {
  AuthExchangeData,
  AuthFlow,
  MemberProfile,
  MemberProfileUpdateRequest,
  MemberSignupRequest,
  MemberSignupResponse,
  SellerSignupRequest,
  SellerSignupResponse,
} from '../types';
import { sanitizeInternalPath } from '../utils/returnTo';

const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/$/, '');

export function buildNaverAuthorizeUrl(flow: AuthFlow, returnTo?: string | null): string {
  const params = new URLSearchParams({ flow });
  const safeReturnTo = sanitizeInternalPath(returnTo);
  if (safeReturnTo) {
    params.set('return_to', safeReturnTo);
  }
  return `${API_BASE_URL}/auth/naver/authorize?${params.toString()}`;
}

export async function exchangeAuthCode(
  exchangeCode: string,
  signal?: AbortSignal,
): Promise<AuthExchangeData> {
  const response = await http.post<ApiResponse<AuthExchangeData>>(
    '/auth/exchange',
    { exchange_code: exchangeCode },
    { signal, skipAuthHandler: true },
  );
  return response.data.data;
}

export async function signupMember(
  payload: MemberSignupRequest,
  signal?: AbortSignal,
): Promise<MemberSignupResponse> {
  const response = await http.post<ApiResponse<MemberSignupResponse>>(
    '/auth/signups/member',
    payload,
    { signal, skipAuthHandler: true },
  );
  return response.data.data;
}

export async function signupSeller(
  payload: SellerSignupRequest,
  signal?: AbortSignal,
): Promise<SellerSignupResponse> {
  const response = await http.post<ApiResponse<SellerSignupResponse>>(
    '/auth/signups/seller',
    payload,
    { signal, skipAuthHandler: true },
  );
  return response.data.data;
}

export async function fetchMyProfile(signal?: AbortSignal): Promise<MemberProfile> {
  const response = await http.get<ApiResponse<MemberProfile>>('/me', {
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function logoutAuth(): Promise<void> {
  await http.post('/auth/logout', undefined, { skipAuthHandler: true });
}

export async function updateMyProfile(
  payload: MemberProfileUpdateRequest,
  signal?: AbortSignal,
): Promise<MemberProfile> {
  const response = await http.patch<ApiResponse<MemberProfile>>('/me/profile', payload, {
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}
