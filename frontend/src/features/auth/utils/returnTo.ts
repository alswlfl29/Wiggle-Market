import type { AddressSearchResultItem, MemberRole, SelectedRegion } from '../types';

const MAX_RETURN_TO_LENGTH = 512;

export function sanitizeInternalPath(raw: unknown): string | null {
  const candidate = Array.isArray(raw) ? raw[0] : raw;
  if (typeof candidate !== 'string') {
    return null;
  }

  const trimmed = candidate.trim();
  if (!trimmed || trimmed.length > MAX_RETURN_TO_LENGTH) {
    return null;
  }
  if (!trimmed.startsWith('/') || trimmed.startsWith('//')) {
    return null;
  }

  for (let i = 0; i < trimmed.length; i += 1) {
    const code = trimmed.charCodeAt(i);
    if (code <= 0x1f || code === 0x7f || trimmed[i] === '\\') {
      return null;
    }
  }

  const qIndex = trimmed.indexOf('?');
  const hIndex = trimmed.indexOf('#');
  const splitIndex =
    qIndex >= 0 && hIndex >= 0 ? Math.min(qIndex, hIndex) : qIndex >= 0 ? qIndex : hIndex;
  const pathOnly = splitIndex >= 0 ? trimmed.slice(0, splitIndex) : trimmed;

  if (pathOnly.includes('://') || pathOnly.includes(':')) {
    return null;
  }

  return trimmed;
}

function isRolePrefix(path: string, prefix: string): boolean {
  return (
    path === prefix ||
    path.startsWith(`${prefix}/`) ||
    path.startsWith(`${prefix}?`) ||
    path.startsWith(`${prefix}#`)
  );
}

export function resolveReturnToForRole(
  role: MemberRole,
  requestedReturnTo: string | null | undefined,
): string {
  const safe = sanitizeInternalPath(requestedReturnTo);

  switch (role) {
    case 'MEMBER':
      if (!safe || isRolePrefix(safe, '/seller') || isRolePrefix(safe, '/admin')) {
        return '/';
      }
      return safe;
    case 'SELLER':
      if (safe && isRolePrefix(safe, '/seller')) {
        return safe;
      }
      return '/seller';
    case 'ADMIN':
      if (safe && isRolePrefix(safe, '/admin')) {
        return safe;
      }
      return '/admin';
  }
}

export interface ParsedAuthCallback {
  exchangeCode: string | null;
  errorCode: string | null;
}

export function parseAuthCallbackLocation(hash: string, search = ''): ParsedAuthCallback {
  const normalizedHash = hash.startsWith('#') ? hash.slice(1) : hash;
  const normalizedSearch = search.startsWith('?') ? search.slice(1) : search;

  const hashParams = new URLSearchParams(normalizedHash);
  const searchParams = new URLSearchParams(normalizedSearch);

  const exchangeCode =
    hashParams.get('exchange_code')?.trim() || searchParams.get('exchange_code')?.trim() || null;
  const errorCode = hashParams.get('error')?.trim() || searchParams.get('error')?.trim() || null;

  return {
    exchangeCode: exchangeCode && exchangeCode.length > 0 ? exchangeCode : null,
    errorCode: errorCode && errorCode.length > 0 ? errorCode : null,
  };
}

export function normalizePhoneNumber(raw: string): string {
  return raw.replace(/[\s-]/g, '').trim();
}

export function isValidKoreanPhone(raw: string): boolean {
  const normalized = normalizePhoneNumber(raw);
  return /^\d{9,11}$/.test(normalized);
}

export function isValidEmail(raw: string): boolean {
  const trimmed = raw.trim();
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmed);
}

export function extractSelectedRegionFromAddress(
  item: Pick<AddressSearchResultItem, 'sido' | 'sigungu' | 'bname' | 'bcode' | 'sigunguCode'>,
): SelectedRegion | null {
  const sido = item.sido.trim();
  const sigungu = item.sigungu.trim();
  const bname = item.bname.trim();
  const bcode = item.bcode.trim();
  const sigunguCode = item.sigunguCode.trim();

  if (bname && bcode) {
    const displayName = [sido, sigungu, bname].filter(Boolean).join(' ');
    return {
      regionCode: bcode,
      regionLevel: 'DONG',
      displayName: displayName || bname,
      sido: sido || undefined,
      sigungu: sigungu || undefined,
      dong: bname,
    };
  }

  if (sigunguCode) {
    const displayName = [sido, sigungu].filter(Boolean).join(' ');
    return {
      regionCode: sigunguCode,
      regionLevel: 'SIGUNGU',
      displayName: displayName || sigungu || sido,
      sido: sido || undefined,
      sigungu: sigungu || undefined,
    };
  }

  return null;
}

export function resolveAuthErrorMessage(code: string | null | undefined): string | null {
  if (!code) {
    return null;
  }

  switch (code) {
    case 'OAUTH_CANCELLED':
      return '네이버 로그인이 취소되었어요. 다시 시도하거나 로그인 없이 둘러볼 수 있어요.';
    case 'OAUTH_STATE_INVALID':
      return '로그인 요청 정보가 만료되었거나 올바르지 않아요. 다시 로그인해 주세요.';
    case 'OAUTH_PROVIDER_ERROR':
      return '네이버 인증 중 일시적인 문제가 발생했어요. 잠시 후 다시 시도해 주세요.';
    case 'OAUTH_EXCHANGE_EXPIRED':
      return '인증 코드 유효시간이 만료되었어요. 네이버로 다시 로그인해 주세요.';
    case 'OAUTH_CODE_USED':
      return '이미 처리된 인증 코드예요. 네이버로 다시 로그인해 주세요.';
    case 'SIGNUP_TICKET_EXPIRED':
      return '회원가입 유효시간(10분)이 만료되었어요. 네이버로 다시 인증해 주세요.';
    case 'TOKEN_EXPIRED':
    case 'UNAUTHENTICATED':
    case 'UNAUTHORIZED':
      return '로그인 세션이 만료되었어요. 계속하려면 다시 로그인해 주세요.';
    default:
      return '로그인 처리 중 오류가 발생했어요. 다시 시도해 주세요.';
  }
}
