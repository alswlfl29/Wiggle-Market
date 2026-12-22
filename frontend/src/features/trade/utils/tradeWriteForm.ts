import type { ExploreCategoryItem } from '../../explore/types';
import { isApiError } from '../../../types/apiError';
import type {
  TradeDetail,
  TradeFormFieldErrors,
  TradeFormFieldName,
  TradeFormImageItem,
  TradePostCreateRequest,
  TradePostUpdateRequest,
  TradeRegion,
  TradeStatus,
  TradeType,
} from '../types';

export const MAX_TRADE_TITLE_LENGTH = 100;
export const MAX_TRADE_BODY_LENGTH = 750;
export const MAX_TRADE_MEETING_PLACE_LENGTH = 100;
export const MAX_TRADE_IMAGES = 10;
export const MAX_TRADE_IMAGE_BYTES = 5 * 1024 * 1024;
export const MAX_TRADE_PRICE = 10_000_000;

export const ALLOWED_TRADE_IMAGE_MIMES = ['image/jpeg', 'image/png'] as const;
const ALLOWED_TRADE_IMAGE_EXT_PATTERN = /\.(jpe?g|png)$/i;
const POSITIVE_ID_PATTERN = /^[1-9][0-9]*$/;
const DIGITS_ONLY_PATTERN = /^[0-9]+$/;

export interface TradeWriteFormValues {
  tradeType: TradeType;
  title: string;
  body: string;
  categoryId: string;
  regionId: string;
  priceInput: string;
  meetingPlace: string;
  images: TradeFormImageItem[];
}

export interface TradeWriteValidationResult {
  valid: boolean;
  errors: TradeFormFieldErrors;
  parsedPrice: number | null;
}

export interface TradeImageFileValidationResult {
  valid: boolean;
  error: string | null;
}

export interface TradeImageBatchValidationResult {
  valid: boolean;
  accepted: File[];
  error: string | null;
}

export type TradeSubmitErrorKind =
  | 'VALIDATION'
  | 'FILE_ACCESS_DENIED'
  | 'CONFLICT'
  | 'NOT_FOUND'
  | 'UNAUTHENTICATED'
  | 'FORBIDDEN'
  | 'RESPONSE_LOST'
  | 'GENERIC';

export interface TradeSubmitErrorResolution {
  kind: TradeSubmitErrorKind;
  title: string;
  description: string;
  fieldErrors: TradeFormFieldErrors;
}

export function countCodePoints(text: string): number {
  return Array.from(text).length;
}

export function isLeafCategoryId(
  categories: readonly ExploreCategoryItem[],
  categoryId: string,
): boolean {
  if (!categoryId || !POSITIVE_ID_PATTERN.test(categoryId)) {
    return false;
  }
  if (categories.length === 0) {
    return true;
  }
  return categories.some((parent) =>
    (parent.children ?? []).some((child) => child.id === categoryId),
  );
}

export function findParentCategoryIdForChild(
  categories: readonly ExploreCategoryItem[],
  childCategoryId: string,
): string {
  if (!childCategoryId) {
    return '';
  }
  const matched = categories.find((parent) =>
    (parent.children ?? []).some((child) => child.id === childCategoryId),
  );
  return matched ? matched.id : '';
}

export function parseTradePriceInput(raw: string): number | null {
  const normalized = raw.replaceAll(',', '').trim();
  if (!normalized || !DIGITS_ONLY_PATTERN.test(normalized)) {
    return null;
  }
  const parsed = Number(normalized);
  if (!Number.isSafeInteger(parsed) || parsed < 0) {
    return null;
  }
  return parsed;
}

export function validateTradeImageFile(file: File): TradeImageFileValidationResult {
  if (!file || file.size <= 0) {
    return {
      valid: false,
      error: '비어 있는 파일은 업로드할 수 없어요. JPEG 또는 PNG 이미지를 선택해 주세요.',
    };
  }
  if (file.size > MAX_TRADE_IMAGE_BYTES) {
    return {
      valid: false,
      error: '사진은 1장당 최대 5MiB까지만 업로드할 수 있어요.',
    };
  }
  const normalizedMime = file.type.trim().toLowerCase();
  const mimeAllowed = (ALLOWED_TRADE_IMAGE_MIMES as readonly string[]).includes(normalizedMime);
  const extAllowed = ALLOWED_TRADE_IMAGE_EXT_PATTERN.test(file.name);
  if (!mimeAllowed && !(normalizedMime === '' && extAllowed)) {
    return {
      valid: false,
      error: 'JPEG 또는 PNG 형식의 이미지 파일만 업로드할 수 있어요.',
    };
  }
  return { valid: true, error: null };
}

export function validateTradeImageSelection(
  existingCount: number,
  selectedFiles: File[],
): TradeImageBatchValidationResult {
  if (selectedFiles.length === 0) {
    return { valid: false, accepted: [], error: null };
  }
  if (
    existingCount >= MAX_TRADE_IMAGES ||
    existingCount + selectedFiles.length > MAX_TRADE_IMAGES
  ) {
    return {
      valid: false,
      accepted: [],
      error: `사진은 최대 ${MAX_TRADE_IMAGES}장까지 첨부할 수 있어요. 현재 ${existingCount}장이 등록되어 있어요.`,
    };
  }

  for (const file of selectedFiles) {
    const check = validateTradeImageFile(file);
    if (!check.valid) {
      return {
        valid: false,
        accepted: [],
        error: check.error,
      };
    }
  }

  return {
    valid: true,
    accepted: selectedFiles,
    error: null,
  };
}

export function formatTradeUploadError(error: unknown): string {
  if (isApiError(error)) {
    if (error.status === 413 || error.code === 'FILE_TOO_LARGE') {
      return '사진은 1장당 최대 5MiB까지만 업로드할 수 있어요. 입력한 내용과 기존 사진은 그대로 유지됩니다.';
    }
    if (error.status === 415 || error.code === 'UNSUPPORTED_MEDIA_TYPE') {
      return 'JPEG 또는 PNG 형식의 실제 이미지 파일만 업로드할 수 있어요. 입력한 내용과 기존 사진은 그대로 유지됩니다.';
    }
    if (error.status === 403 || error.code === 'FILE_ACCESS_DENIED') {
      return '일반 회원 계정으로 업로드한 개인 거래 사진만 첨부할 수 있어요.';
    }
    if (error.status === 503 || error.code === 'FILE_STORAGE_UNAVAILABLE') {
      return '사진 저장소를 일시적으로 사용할 수 없어요. 입력한 내용과 기존 사진은 유지되니 잠시 후 다시 시도해 주세요.';
    }
    if (error.message) {
      return `${error.message} 입력한 내용과 기존 사진은 그대로 유지됩니다.`;
    }
  }
  return '사진 업로드에 실패했어요. 입력한 내용과 기존 사진은 유지되니 네트워크 상태를 확인한 뒤 다시 시도해 주세요.';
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

export function validateTradeWriteForm(
  values: TradeWriteFormValues,
  categories: readonly ExploreCategoryItem[],
): TradeWriteValidationResult {
  const errors: TradeFormFieldErrors = {};

  if (values.tradeType !== 'GIVEAWAY' && values.tradeType !== 'USED') {
    errors.trade_type = '거래 유형을 선택해 주세요.';
  }

  const trimmedTitle = values.title.trim();
  if (!trimmedTitle) {
    errors.title = '제목을 입력해 주세요.';
  } else if (countCodePoints(trimmedTitle) > MAX_TRADE_TITLE_LENGTH) {
    errors.title = `제목은 최대 ${MAX_TRADE_TITLE_LENGTH}자까지 입력할 수 있어요.`;
  }

  const trimmedCategoryId = values.categoryId.trim();
  if (!trimmedCategoryId) {
    errors.category_id = '품목 카테고리를 선택해 주세요.';
  } else if (!isLeafCategoryId(categories, trimmedCategoryId)) {
    errors.category_id = '대분류가 아닌 세부 품목을 선택해 주세요.';
  }

  let parsedPrice: number | null = null;
  if (values.tradeType === 'GIVEAWAY') {
    const rawPrice = values.priceInput.trim();
    if (!rawPrice) {
      parsedPrice = 0;
    } else {
      const candidate = parseTradePriceInput(rawPrice);
      if (candidate !== 0) {
        errors.price = '나눔 거래의 가격은 0원이어야 해요.';
      } else {
        parsedPrice = 0;
      }
    }
  } else {
    const candidate = parseTradePriceInput(values.priceInput);
    if (candidate === null) {
      errors.price = '가격을 0 이상의 숫자로 입력해 주세요.';
    } else if (candidate > MAX_TRADE_PRICE) {
      errors.price = `가격은 최대 ${MAX_TRADE_PRICE.toLocaleString('ko-KR')}원까지 입력할 수 있어요.`;
    } else {
      parsedPrice = candidate;
    }
  }

  const trimmedBody = values.body.trim();
  if (!trimmedBody) {
    errors.body = '물품 설명을 입력해 주세요.';
  } else if (countCodePoints(trimmedBody) > MAX_TRADE_BODY_LENGTH) {
    errors.body = `설명은 최대 ${MAX_TRADE_BODY_LENGTH}자까지 입력할 수 있어요.`;
  }

  const trimmedRegionId = values.regionId.trim();
  if (!trimmedRegionId || !POSITIVE_ID_PATTERN.test(trimmedRegionId)) {
    errors.region_id = '거래 지역(시군구 또는 동)을 선택해 주세요.';
  }

  const trimmedMeetingPlace = values.meetingPlace.trim();
  if (
    trimmedMeetingPlace &&
    countCodePoints(trimmedMeetingPlace) > MAX_TRADE_MEETING_PLACE_LENGTH
  ) {
    errors.meeting_place = `희망 거래 장소는 최대 ${MAX_TRADE_MEETING_PLACE_LENGTH}자까지 입력할 수 있어요.`;
  }

  if (values.images.length > MAX_TRADE_IMAGES) {
    errors.image_ids = `사진은 최대 ${MAX_TRADE_IMAGES}장까지 첨부할 수 있어요.`;
  }

  return {
    valid: Object.keys(errors).length === 0,
    errors,
    parsedPrice,
  };
}

export function buildTradeCreatePayload(
  values: TradeWriteFormValues,
  parsedPrice: number,
): TradePostCreateRequest {
  const trimmedMeetingPlace = values.meetingPlace.trim();
  return {
    trade_type: values.tradeType,
    title: values.title.trim(),
    body: values.body.trim(),
    category_id: values.categoryId.trim(),
    region_id: values.regionId.trim(),
    price: values.tradeType === 'GIVEAWAY' ? 0 : parsedPrice,
    meeting_place: trimmedMeetingPlace ? trimmedMeetingPlace : null,
    image_ids: values.images.map((item) => item.id),
  };
}

export function extractRegionIdFromDetail(region: TradeRegion | string | null | undefined): string {
  if (!region || typeof region === 'string') {
    return '';
  }
  return region.id ?? '';
}

export function buildTradeUpdatePayload(
  original: TradeDetail,
  values: TradeWriteFormValues,
  parsedPrice: number,
): TradePostUpdateRequest {
  const payload: TradePostUpdateRequest = {};

  const nextPrice = values.tradeType === 'GIVEAWAY' ? 0 : parsedPrice;
  const nextTitle = values.title.trim();
  const nextBody = values.body.trim();
  const nextCategoryId = values.categoryId.trim();
  const nextRegionId = values.regionId.trim();
  const nextMeetingPlace = values.meetingPlace.trim() ? values.meetingPlace.trim() : null;
  const nextImageIds = values.images.map((item) => item.id);

  const originalRegionId = extractRegionIdFromDetail(original.region);
  const originalMeetingPlace = original.meeting_place?.trim()
    ? original.meeting_place.trim()
    : null;
  const originalImageIds = (original.images ?? []).map((item) => item.id);

  if (values.tradeType !== original.trade_type) {
    payload.trade_type = values.tradeType;
  }
  if (nextTitle !== original.title) {
    payload.title = nextTitle;
  }
  if (nextBody !== original.body) {
    payload.body = nextBody;
  }
  if (nextCategoryId !== original.category_id) {
    payload.category_id = nextCategoryId;
  }
  if (nextRegionId && nextRegionId !== originalRegionId) {
    payload.region_id = nextRegionId;
  }
  if (nextPrice !== original.price) {
    payload.price = nextPrice;
  }
  if (nextMeetingPlace !== originalMeetingPlace) {
    payload.meeting_place = nextMeetingPlace;
  }
  if (
    nextImageIds.length !== originalImageIds.length ||
    nextImageIds.some((id, index) => id !== originalImageIds[index])
  ) {
    payload.image_ids = nextImageIds;
  }

  return payload;
}

export function isCreateResponseLostError(error: unknown): boolean {
  if (!isApiError(error)) {
    return true;
  }
  if (error.isCanceled) {
    return false;
  }
  if (error.isNetworkError || error.code === 'NETWORK_ERROR' || error.status === 0) {
    return true;
  }
  return error.status === 502 || error.status === 503 || error.status === 504;
}

function mapServerFieldName(field: string): TradeFormFieldName | null {
  if (field.startsWith('image_ids')) {
    return 'image_ids';
  }
  switch (field) {
    case 'trade_type':
    case 'title':
    case 'category_id':
    case 'price':
    case 'body':
    case 'region_id':
    case 'meeting_place':
      return field;
    default:
      return null;
  }
}

export function resolveTradeSubmitError(
  error: unknown,
  mode: 'create' | 'edit' | 'delete',
): TradeSubmitErrorResolution {
  if (mode === 'create' && isCreateResponseLostError(error)) {
    return {
      kind: 'RESPONSE_LOST',
      title: '등록 결과를 확인하지 못했어요',
      description:
        '서버에 이미 등록되었을 수 있어요. 중복 등록을 막기 위해 자동으로 다시 등록하지 않으니 먼저 내 글 확인에서 등록 여부를 확인해 주세요.',
      fieldErrors: {},
    };
  }

  if (isApiError(error)) {
    if (error.status === 401 || error.code === 'UNAUTHENTICATED') {
      return {
        kind: 'UNAUTHENTICATED',
        title: '로그인이 필요해요',
        description:
          '일반 회원으로 로그인한 뒤 다시 진행해 주세요. 입력한 내용은 그대로 유지됩니다.',
        fieldErrors: {},
      };
    }

    if (error.code === 'FILE_ACCESS_DENIED') {
      return {
        kind: 'FILE_ACCESS_DENIED',
        title: '첨부 사진을 확인할 수 없어요',
        description:
          error.message ||
          '본인이 업로드한 개인 거래 사진만 연결할 수 있어요. 문제가 된 사진을 삭제한 뒤 다시 시도해 주세요.',
        fieldErrors: {
          image_ids: error.message || '본인이 업로드한 개인 거래 사진만 연결할 수 있어요.',
        },
      };
    }

    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        kind: 'FORBIDDEN',
        title: '일반 회원만 이용할 수 있어요',
        description: '판매업체나 관리자 계정에서는 나눔·중고 글을 등록·수정·삭제할 수 없어요.',
        fieldErrors: {},
      };
    }

    if (error.status === 409 || error.code === 'TRADE_NOT_EDITABLE') {
      return {
        kind: 'CONFLICT',
        title:
          mode === 'delete'
            ? '현재 상태에서는 게시글을 삭제할 수 없어요'
            : '현재 상태에서는 게시글을 수정할 수 없어요',
        description:
          error.message ||
          '다른 대화에서 예약 중이거나 거래 완료 상태로 변경되었어요. 최신 게시글 상태를 확인해 주세요.',
        fieldErrors: {},
      };
    }

    if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
      return {
        kind: 'NOT_FOUND',
        title: '게시글을 찾을 수 없어요',
        description: '이미 삭제되었거나 본인 게시글이 아니어서 작업을 완료할 수 없어요.',
        fieldErrors: {},
      };
    }

    if (error.status === 422 || error.code === 'CATEGORY_POLICY_INVALID') {
      return {
        kind: 'VALIDATION',
        title: '품목 카테고리를 확인해 주세요',
        description: error.message || '대분류가 아닌 유효한 세부 품목을 선택해 주세요.',
        fieldErrors: {
          category_id: error.message || '대분류가 아닌 유효한 세부 품목을 선택해 주세요.',
        },
      };
    }

    if (error.status === 400 || error.code === 'INVALID_INPUT') {
      const fieldErrors: TradeFormFieldErrors = {};
      for (const item of error.fields) {
        const mapped = mapServerFieldName(item.field);
        if (mapped && !fieldErrors[mapped]) {
          fieldErrors[mapped] = item.message;
        }
      }
      return {
        kind: 'VALIDATION',
        title: '입력 내용을 확인해 주세요',
        description:
          error.message || '입력 형식에 맞지 않는 항목이 있어요. 안내 문구를 확인해 주세요.',
        fieldErrors,
      };
    }

    return {
      kind: 'GENERIC',
      title:
        mode === 'delete'
          ? '게시글을 삭제하지 못했어요'
          : mode === 'edit'
            ? '게시글을 수정하지 못했어요'
            : '게시글을 등록하지 못했어요',
      description:
        (error.message || '잠시 후 다시 시도해 주세요.') +
        ' 입력한 내용과 사진은 그대로 유지됩니다.',
      fieldErrors: {},
    };
  }

  return {
    kind: 'GENERIC',
    title:
      mode === 'delete'
        ? '게시글을 삭제하지 못했어요'
        : mode === 'edit'
          ? '게시글을 수정하지 못했어요'
          : '게시글을 등록하지 못했어요',
    description:
      '네트워크 상태를 확인한 뒤 다시 시도해 주세요. 입력한 내용과 사진은 그대로 유지됩니다.',
    fieldErrors: {},
  };
}

export function describeLockedTradeStatus(status: TradeStatus): {
  title: string;
  description: string;
} {
  if (status === 'RESERVED') {
    return {
      title: '현재 상태: 예약 중',
      description:
        '예약 중인 게시글은 수정하거나 삭제할 수 없어요. 쪽지함에서 예약을 관리하거나 거래 가능 상태일 때 다시 시도해 주세요.',
    };
  }
  if (status === 'COMPLETED') {
    return {
      title: '현재 상태: 거래 완료',
      description:
        '거래가 완료된 게시글은 수정하거나 삭제할 수 없어요. 기존 대화 내역은 쪽지함에서 확인할 수 있어요.',
    };
  }
  return {
    title: '현재 상태: 거래 가능',
    description: '거래 가능 상태의 본인 게시글만 수정하거나 삭제할 수 있어요.',
  };
}
