import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type { SellerProfileUpdateRequest, SellerSelfProfile } from '../types';

export async function fetchMySellerProfile(signal?: AbortSignal): Promise<SellerSelfProfile> {
  const response = await http.get<ApiResponse<SellerSelfProfile>>('/seller/profile', {
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function updateMySellerProfile(
  payload: SellerProfileUpdateRequest,
  signal?: AbortSignal,
): Promise<SellerSelfProfile> {
  const response = await http.patch<ApiResponse<SellerSelfProfile>>('/seller/profile', payload, {
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}
