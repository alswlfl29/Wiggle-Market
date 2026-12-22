import { isApiError } from '../../../types/apiError';

export const MAX_IMAGE_FILE_BYTES = 5 * 1024 * 1024;
export const ALLOWED_IMAGE_MIME_TYPES = ['image/jpeg', 'image/png'] as const;

const ALLOWED_IMAGE_EXTENSION_PATTERN = /\.(jpe?g|png)$/i;

export interface ImageFileValidationResult {
  valid: boolean;
  error: string | null;
}

export function validateImageFileBeforeUpload(file: File): ImageFileValidationResult {
  if (!file || file.size <= 0) {
    return {
      valid: false,
      error: '비어 있는 파일은 업로드할 수 없어요. JPEG 또는 PNG 이미지를 선택해 주세요.',
    };
  }

  if (file.size > MAX_IMAGE_FILE_BYTES) {
    return {
      valid: false,
      error: '이미지 파일은 1장당 최대 5MiB까지만 업로드할 수 있어요.',
    };
  }

  const normalizedMime = file.type.trim().toLowerCase();
  const mimeAllowed = (ALLOWED_IMAGE_MIME_TYPES as readonly string[]).includes(normalizedMime);
  const extensionAllowed = ALLOWED_IMAGE_EXTENSION_PATTERN.test(file.name);

  if (!mimeAllowed && !(normalizedMime === '' && extensionAllowed)) {
    return {
      valid: false,
      error: 'JPEG 또는 PNG 형식의 이미지 파일만 업로드할 수 있어요.',
    };
  }

  return { valid: true, error: null };
}

export function formatFileUploadErrorMessage(error: unknown): string {
  if (isApiError(error)) {
    if (error.status === 413 || error.code === 'FILE_TOO_LARGE') {
      return '이미지 파일은 1장당 최대 5MiB까지만 업로드할 수 있어요. 기존 입력은 그대로 유지됩니다.';
    }
    if (error.status === 415 || error.code === 'UNSUPPORTED_MEDIA_TYPE') {
      return 'JPEG 또는 PNG 형식의 실제 이미지 파일만 업로드할 수 있어요. 기존 입력은 그대로 유지됩니다.';
    }
    if (error.status === 403 || error.code === 'FILE_ACCESS_DENIED') {
      return '현재 계정 역할과 용도에 맞는 소유 파일만 업로드·연결할 수 있어요.';
    }
    if (error.status === 503 || error.code === 'FILE_STORAGE_UNAVAILABLE') {
      return '파일 저장소를 일시적으로 사용할 수 없어요. 입력한 내용은 유지되니 잠시 후 다시 시도해 주세요.';
    }
    if (error.message) {
      return `${error.message} 입력한 내용은 그대로 유지됩니다.`;
    }
  }
  return '이미지 업로드에 실패했어요. 입력한 내용은 유지되니 네트워크 상태를 확인한 뒤 다시 시도해 주세요.';
}

export function formatByteSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) {
    return '0B';
  }
  if (bytes < 1024) {
    return `${bytes}B`;
  }
  if (bytes < 1024 * 1024) {
    return `${(bytes / 1024).toFixed(1)}KiB`;
  }
  return `${(bytes / (1024 * 1024)).toFixed(2)}MiB`;
}
