import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type { SellerFilePurpose, UploadedSellerFile } from '../types';

export async function uploadSellerImage(
  file: File,
  purpose: SellerFilePurpose,
  signal?: AbortSignal,
): Promise<UploadedSellerFile> {
  const formData = new FormData();
  formData.append('file', file);
  formData.append('purpose', purpose);

  const response = await http.post<ApiResponse<UploadedSellerFile>>('/files', formData, {
    signal,
  });
  return response.data.data;
}
