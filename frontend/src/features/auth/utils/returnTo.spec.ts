import { describe, expect, it } from 'vitest';
import {
  extractSelectedRegionFromAddress,
  isValidEmail,
  isValidKoreanPhone,
  normalizePhoneNumber,
  parseAuthCallbackLocation,
  resolveReturnToForRole,
  sanitizeInternalPath,
} from './returnTo';

describe('returnTo and auth utilities', () => {
  it('sanitizes internal paths and rejects external or malformed URLs', () => {
    expect(sanitizeInternalPath('/trades/new')).toBe('/trades/new');
    expect(sanitizeInternalPath('/ticketing/801?tab=qna#top')).toBe('/ticketing/801?tab=qna#top');
    expect(sanitizeInternalPath('https://evil.example/phish')).toBeNull();
    expect(sanitizeInternalPath('//evil.example/path')).toBeNull();
    expect(sanitizeInternalPath('/\\evil')).toBeNull();
    expect(sanitizeInternalPath('/foo:bar/baz')).toBeNull();
    expect(sanitizeInternalPath('   ')).toBeNull();
    expect(sanitizeInternalPath(`/${'a'.repeat(520)}`)).toBeNull();
  });

  it('resolves return_to strictly within role boundaries without switching role', () => {
    expect(resolveReturnToForRole('MEMBER', '/trades/new')).toBe('/trades/new');
    expect(resolveReturnToForRole('MEMBER', '/seller/products')).toBe('/');
    expect(resolveReturnToForRole('MEMBER', '/admin/reports')).toBe('/');
    expect(resolveReturnToForRole('MEMBER', 'https://evil.example')).toBe('/');

    expect(resolveReturnToForRole('SELLER', '/seller/products')).toBe('/seller/products');
    expect(resolveReturnToForRole('SELLER', '/trades/new')).toBe('/seller');
    expect(resolveReturnToForRole('SELLER', '/admin')).toBe('/seller');

    expect(resolveReturnToForRole('ADMIN', '/admin/reports')).toBe('/admin/reports');
    expect(resolveReturnToForRole('ADMIN', '/')).toBe('/admin');
  });

  it('parses exchange_code and error from hash fragment with query fallback', () => {
    expect(parseAuthCallbackLocation('#exchange_code=code-123')).toEqual({
      exchangeCode: 'code-123',
      errorCode: null,
    });
    expect(parseAuthCallbackLocation('#error=OAUTH_CANCELLED')).toEqual({
      exchangeCode: null,
      errorCode: 'OAUTH_CANCELLED',
    });
    expect(parseAuthCallbackLocation('', '?exchange_code=query-code')).toEqual({
      exchangeCode: 'query-code',
      errorCode: null,
    });
    expect(parseAuthCallbackLocation('', '')).toEqual({
      exchangeCode: null,
      errorCode: null,
    });
  });

  it('extracts DONG when bname/bcode exist and falls back to SIGUNGU otherwise', () => {
    expect(
      extractSelectedRegionFromAddress({
        sido: '서울특별시',
        sigungu: '강남구',
        bname: '역삼동',
        bcode: '1168010100',
        sigunguCode: '11680',
      }),
    ).toEqual({
      regionCode: '1168010100',
      regionLevel: 'DONG',
      displayName: '서울특별시 강남구 역삼동',
      sido: '서울특별시',
      sigungu: '강남구',
      dong: '역삼동',
    });

    expect(
      extractSelectedRegionFromAddress({
        sido: '세종특별자치시',
        sigungu: '세종특별자치시',
        bname: '',
        bcode: '',
        sigunguCode: '36110',
      }),
    ).toEqual({
      regionCode: '36110',
      regionLevel: 'SIGUNGU',
      displayName: '세종특별자치시 세종특별자치시',
      sido: '세종특별자치시',
      sigungu: '세종특별자치시',
    });
  });

  it('normalizes and validates phone numbers and emails', () => {
    expect(normalizePhoneNumber('010-1234-5678')).toBe('01012345678');
    expect(isValidKoreanPhone('010-1234-5678')).toBe(true);
    expect(isValidKoreanPhone('010123')).toBe(false);
    expect(isValidEmail('member@example.com')).toBe(true);
    expect(isValidEmail('invalid-email')).toBe(false);
  });
});
