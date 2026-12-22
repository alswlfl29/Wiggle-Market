import type { SelectedAddress, SellerSelfProfile } from '../../auth/types';
import { isValidKoreanPhone, normalizePhoneNumber } from '../../auth/utils/returnTo';
import { isApiError, type ApiFieldError } from '../../../types/apiError';
import type { SellerProfileUpdateRequest } from '../types';

export type BirthDateEditAction = 'keep' | 'edit' | 'clear';

export interface SellerProfileFormDraft {
  displayName: string;
  introduction: string;
  customerPhone: string;
  storeUrl: string;
  legalName: string;
  birthDateAction: BirthDateEditAction;
  birthDateInput: string;
  selectedAddress: SelectedAddress | null;
  detailAddress: string;
}

export interface SellerProfileFieldErrors {
  displayName: string;
  introduction: string;
  customerPhone: string;
  storeUrl: string;
  legalName: string;
  birthDate: string;
  address: string;
  detailAddress: string;
}

export interface SellerProfileLoadErrorState {
  state: 'forbidden' | 'error';
  title: string;
  description: string;
  actionLabel: string;
  status: number | null;
}

export function createEmptySellerProfileFieldErrors(): SellerProfileFieldErrors {
  return {
    displayName: '',
    introduction: '',
    customerPhone: '',
    storeUrl: '',
    legalName: '',
    birthDate: '',
    address: '',
    detailAddress: '',
  };
}

export function createSellerProfileDraft(profile: SellerSelfProfile): SellerProfileFormDraft {
  return {
    displayName: profile.display_name,
    introduction: profile.introduction,
    customerPhone: profile.customer_phone,
    storeUrl: profile.store_url ?? '',
    legalName: profile.legal_name,
    birthDateAction: 'keep',
    birthDateInput: '',
    selectedAddress: null,
    detailAddress: profile.detail_address ?? '',
  };
}

export function normalizeBirthDateInput(raw: string): string {
  return raw.trim().replace(/\./g, '-');
}

function getTodayKstDateString(now: Date = new Date()): string {
  const kst = new Date(now.getTime() + 9 * 3600 * 1000);
  return kst.toISOString().slice(0, 10);
}

export function isValidBirthDate(raw: string, now: Date = new Date()): boolean {
  const normalized = normalizeBirthDateInput(raw);
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(normalized);
  if (!match) {
    return false;
  }
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  if (year < 1900 || month < 1 || month > 12 || day < 1 || day > 31) {
    return false;
  }
  const date = new Date(Date.UTC(year, month - 1, day));
  if (
    date.getUTCFullYear() !== year ||
    date.getUTCMonth() !== month - 1 ||
    date.getUTCDate() !== day
  ) {
    return false;
  }
  return normalized <= getTodayKstDateString(now);
}

export function isValidHttpsUrl(raw: string): boolean {
  const trimmed = raw.trim();
  if (!trimmed.startsWith('https://') || trimmed.length > 2048) {
    return false;
  }
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === 'https:' && parsed.hostname.length > 0;
  } catch {
    return false;
  }
}

export function validateSellerProfileDraft(
  draft: SellerProfileFormDraft,
  now: Date = new Date(),
): SellerProfileFieldErrors {
  const errors = createEmptySellerProfileFieldErrors();

  const displayName = draft.displayName.trim();
  if (!displayName) {
    errors.displayName = '스토어명을 입력해 주세요.';
  } else if ([...displayName].length < 2 || [...displayName].length > 100) {
    errors.displayName = '스토어명은 2~100자로 입력해 주세요.';
  }

  const introduction = draft.introduction.trim();
  if (!introduction) {
    errors.introduction = '스토어 소개를 입력해 주세요.';
  } else if ([...introduction].length > 50) {
    errors.introduction = '스토어 소개는 1~50자로 입력해 주세요.';
  }

  if (!draft.customerPhone.trim()) {
    errors.customerPhone = '고객센터 연락처를 입력해 주세요.';
  } else if (!isValidKoreanPhone(draft.customerPhone)) {
    errors.customerPhone = '고객센터 연락처는 숫자 9~11자리로 입력해 주세요.';
  }

  if (draft.storeUrl.trim() && !isValidHttpsUrl(draft.storeUrl)) {
    errors.storeUrl = '스토어 URL은 https:// 형식이어야 합니다.';
  }

  const legalName = draft.legalName.trim();
  if (!legalName) {
    errors.legalName = '실명(대표자명)을 입력해 주세요.';
  } else if (legalName.includes('*')) {
    errors.legalName = '마스킹된 이름은 저장할 수 없습니다.';
  } else if ([...legalName].length > 100) {
    errors.legalName = '실명은 1~100자로 입력해 주세요.';
  }

  if (draft.birthDateAction === 'edit') {
    const rawBirthDate = draft.birthDateInput.trim();
    if (!rawBirthDate) {
      errors.birthDate = '새 생년월일을 입력하거나 변경 취소를 선택해 주세요.';
    } else if (rawBirthDate.includes('*')) {
      errors.birthDate = '마스킹된 생년월일은 저장할 수 없습니다.';
    } else if (!isValidBirthDate(rawBirthDate, now)) {
      errors.birthDate = '생년월일은 YYYY-MM-DD 형식의 유효한 날짜여야 합니다.';
    }
  }

  if (draft.selectedAddress) {
    const { postalCode, roadAddress, regionCode, regionLevel } = draft.selectedAddress;
    const trimmedRoad = roadAddress.trim();
    if (!/^\d{5}$/.test(postalCode) || !trimmedRoad) {
      errors.address = '도로명 주소와 우편번호를 다시 선택해 주세요.';
    } else if (trimmedRoad === '***' || trimmedRoad.endsWith(' ***')) {
      errors.address = '마스킹된 주소는 저장할 수 없습니다.';
    } else if ([...trimmedRoad].length > 200) {
      errors.address = '도로명 주소는 200자 이하로 입력해 주세요.';
    } else if (!regionCode.trim() || (regionLevel !== 'DONG' && regionLevel !== 'SIGUNGU')) {
      errors.address = '선택한 주소의 활동지역 정보를 확인할 수 없어요. 다시 선택해 주세요.';
    }
  }

  const detailAddress = draft.detailAddress.trim();
  if (detailAddress) {
    if (detailAddress === '***') {
      errors.detailAddress = '마스킹된 상세 주소는 저장할 수 없습니다.';
    } else if ([...detailAddress].length > 200) {
      errors.detailAddress = '상세 주소는 200자 이하로 입력해 주세요.';
    }
  }

  return errors;
}

export function hasFieldErrors(errors: SellerProfileFieldErrors): boolean {
  return Object.values(errors).some((message) => Boolean(message));
}

export function buildSellerProfilePatchPayload(
  draft: SellerProfileFormDraft,
  original: SellerSelfProfile,
): SellerProfileUpdateRequest {
  const payload: SellerProfileUpdateRequest = {};

  const displayName = draft.displayName.trim();
  if (displayName !== original.display_name) {
    payload.display_name = displayName;
  }

  const introduction = draft.introduction.trim();
  if (introduction !== original.introduction) {
    payload.introduction = introduction;
  }

  const customerPhone = normalizePhoneNumber(draft.customerPhone);
  if (customerPhone !== normalizePhoneNumber(original.customer_phone)) {
    payload.customer_phone = customerPhone;
  }

  const storeUrl = draft.storeUrl.trim() || null;
  if (storeUrl !== (original.store_url ?? null)) {
    payload.store_url = storeUrl;
  }

  const legalName = draft.legalName.trim();
  if (legalName !== original.legal_name) {
    payload.legal_name = legalName;
  }

  if (draft.birthDateAction === 'edit') {
    payload.birth_date = normalizeBirthDateInput(draft.birthDateInput);
  } else if (draft.birthDateAction === 'clear' && original.birth_date_masked !== null) {
    payload.birth_date = null;
  }

  if (draft.selectedAddress) {
    payload.postal_code = draft.selectedAddress.postalCode;
    payload.road_address = draft.selectedAddress.roadAddress.trim();
    payload.region_code = draft.selectedAddress.regionCode;
    payload.region_level = draft.selectedAddress.regionLevel;
  }

  const detailAddress = draft.detailAddress.trim() || null;
  if (detailAddress !== (original.detail_address ?? null)) {
    payload.detail_address = detailAddress;
  }

  return payload;
}

export function hasSellerProfileChanges(
  draft: SellerProfileFormDraft,
  original: SellerSelfProfile,
): boolean {
  return Object.keys(buildSellerProfilePatchPayload(draft, original)).length > 0;
}

export function mapSellerProfileApiFieldErrors(
  fields: readonly ApiFieldError[],
): Partial<SellerProfileFieldErrors> {
  const mapped: Partial<SellerProfileFieldErrors> = {};

  for (const item of fields) {
    const key = item.field.trim();
    if (key === 'display_name') {
      mapped.displayName = item.message;
    } else if (key === 'introduction') {
      mapped.introduction = item.message;
    } else if (key === 'customer_phone') {
      mapped.customerPhone = item.message;
    } else if (key === 'store_url') {
      mapped.storeUrl = item.message;
    } else if (key === 'legal_name') {
      mapped.legalName = item.message;
    } else if (key === 'birth_date') {
      mapped.birthDate = item.message;
    } else if (
      key === 'postal_code' ||
      key === 'road_address' ||
      key === 'region_code' ||
      key === 'region_level'
    ) {
      mapped.address = item.message;
    } else if (key === 'detail_address') {
      mapped.detailAddress = item.message;
    }
  }

  return mapped;
}

export function sellerProfileLoadError(error: unknown): SellerProfileLoadErrorState {
  const status = isApiError(error) ? error.status : null;
  if (status === 401) {
    return {
      state: 'forbidden',
      title: '업체 로그인이 필요해요',
      description: '판매업체 계정으로 로그인한 뒤 업체 정보를 확인할 수 있어요.',
      actionLabel: '업체 로그인',
      status,
    };
  }
  if (status === 403) {
    return {
      state: 'forbidden',
      title: '업체 정보 접근 권한이 없어요',
      description: '판매업체 계정에서만 본인 업체 정보를 조회·수정할 수 있어요.',
      actionLabel: '홈으로 이동',
      status,
    };
  }
  if (status === 404) {
    return {
      state: 'forbidden',
      title: '업체 프로필을 찾을 수 없어요',
      description: '등록된 업체 정보가 확인되지 않았어요. 판매업체 로그인 상태를 확인해 주세요.',
      actionLabel: '홈으로 이동',
      status,
    };
  }
  return {
    state: 'error',
    title: '업체 정보를 불러오지 못했어요',
    description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
    actionLabel: '다시 시도',
    status,
  };
}

export function formatSellerDateTime(iso: string): string {
  const date = new Date(iso);
  if (!Number.isFinite(date.getTime())) {
    return '-';
  }
  const kst = new Date(date.getTime() + 9 * 3600 * 1000);
  const yyyy = kst.getUTCFullYear();
  const mm = String(kst.getUTCMonth() + 1).padStart(2, '0');
  const dd = String(kst.getUTCDate()).padStart(2, '0');
  const hh = String(kst.getUTCHours()).padStart(2, '0');
  const mi = String(kst.getUTCMinutes()).padStart(2, '0');
  return `${yyyy}.${mm}.${dd} ${hh}:${mi}`;
}
