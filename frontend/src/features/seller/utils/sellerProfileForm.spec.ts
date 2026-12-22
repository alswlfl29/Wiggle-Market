import { describe, expect, it } from 'vitest';
import type { SellerSelfProfile } from '../types';
import {
  buildSellerProfilePatchPayload,
  createSellerProfileDraft,
  hasFieldErrors,
  mapSellerProfileApiFieldErrors,
  sellerProfileLoadError,
  validateSellerProfileDraft,
} from './sellerProfileForm';
import { ApiError } from '../../../types/apiError';

const baseProfile: SellerSelfProfile = {
  id: '20',
  display_name: '꼬물 장난감 상점',
  introduction: '안전한 육아용품을 정성껏 판매합니다.',
  customer_phone: '01012345678',
  store_url: 'https://store.example.com',
  legal_name: '김꼬물',
  birth_date_masked: '1990-**-**',
  postal_code: '06134',
  road_address: '서울특별시 강남구 테헤란로 100',
  detail_address: '101동 202호',
  created_at: '2026-12-19T00:00:00Z',
  updated_at: '2026-12-20T03:30:00Z',
};

describe('sellerProfileForm', () => {
  it('builds an empty patch payload when nothing changed and never includes masked birth_date', () => {
    const draft = createSellerProfileDraft(baseProfile);

    expect(draft.birthDateAction).toBe('keep');
    expect(draft.birthDateInput).toBe('');
    expect(buildSellerProfilePatchPayload(draft, baseProfile)).toEqual({});
  });

  it('includes only explicitly changed fields in the patch payload', () => {
    const draft = createSellerProfileDraft(baseProfile);
    draft.displayName = '  새 꼬물 상점  ';
    draft.storeUrl = '';
    draft.customerPhone = '010-1234-5678'; // same digits as original -> omitted

    expect(buildSellerProfilePatchPayload(draft, baseProfile)).toEqual({
      display_name: '새 꼬물 상점',
      store_url: null,
    });
  });

  it('handles birth_date edit, clear, and keep modes cleanly', () => {
    const editDraft = createSellerProfileDraft(baseProfile);
    editDraft.birthDateAction = 'edit';
    editDraft.birthDateInput = '1991.05.01';
    expect(buildSellerProfilePatchPayload(editDraft, baseProfile)).toEqual({
      birth_date: '1991-05-01',
    });

    const clearDraft = createSellerProfileDraft(baseProfile);
    clearDraft.birthDateAction = 'clear';
    expect(buildSellerProfilePatchPayload(clearDraft, baseProfile)).toEqual({
      birth_date: null,
    });

    const clearWhenNullDraft = createSellerProfileDraft({
      ...baseProfile,
      birth_date_masked: null,
    });
    clearWhenNullDraft.birthDateAction = 'clear';
    expect(
      buildSellerProfilePatchPayload(clearWhenNullDraft, {
        ...baseProfile,
        birth_date_masked: null,
      }),
    ).toEqual({});
  });

  it('sends postal_code, road_address, region_code, and region_level together only when address changed', () => {
    const draft = createSellerProfileDraft(baseProfile);
    draft.selectedAddress = {
      postalCode: '13494',
      roadAddress: '경기도 성남시 분당구 판교역로 235',
      regionCode: '4113510900',
      regionLevel: 'DONG',
      displayName: '경기도 성남시 분당구 삼평동',
    };

    expect(buildSellerProfilePatchPayload(draft, baseProfile)).toEqual({
      postal_code: '13494',
      road_address: '경기도 성남시 분당구 판교역로 235',
      region_code: '4113510900',
      region_level: 'DONG',
    });
  });

  it('rejects masked values in legal_name, birth_date, road_address, and detail_address', () => {
    const draft = createSellerProfileDraft(baseProfile);
    draft.legalName = '김*물';
    draft.birthDateAction = 'edit';
    draft.birthDateInput = '1990-**-**';
    draft.detailAddress = '***';
    draft.selectedAddress = {
      postalCode: '06134',
      roadAddress: '서울특별시 강남구 ***',
      regionCode: '1168010100',
      regionLevel: 'DONG',
      displayName: '서울특별시 강남구 역삼동',
    };

    const errors = validateSellerProfileDraft(draft, new Date('2026-12-22T00:00:00Z'));
    expect(hasFieldErrors(errors)).toBe(true);
    expect(errors.legalName).toContain('마스킹');
    expect(errors.birthDate).toContain('마스킹');
    expect(errors.address).toContain('마스킹');
    expect(errors.detailAddress).toContain('마스킹');
  });

  it('validates store_url, introduction length, customer_phone, and future birth_date', () => {
    const draft = createSellerProfileDraft(baseProfile);
    draft.displayName = '가';
    draft.introduction = '가'.repeat(51);
    draft.customerPhone = '1234';
    draft.storeUrl = 'http://insecure.example.com';
    draft.birthDateAction = 'edit';
    draft.birthDateInput = '2026-12-25';

    const errors = validateSellerProfileDraft(draft, new Date('2026-12-22T00:00:00Z'));
    expect(errors.displayName).toBeTruthy();
    expect(errors.introduction).toBeTruthy();
    expect(errors.customerPhone).toBeTruthy();
    expect(errors.storeUrl).toBeTruthy();
    expect(errors.birthDate).toBeTruthy();
  });

  it('maps API field errors and load errors accurately', () => {
    const mapped = mapSellerProfileApiFieldErrors([
      { field: 'display_name', code: 'INVALID_LENGTH', message: '스토어명 길이 오류' },
      { field: 'region_code', code: 'REGION_MAPPING_FAILED', message: '지역 매핑 실패' },
      { field: 'birth_date', code: 'INVALID_FORMAT', message: '생년월일 형식 오류' },
    ]);
    expect(mapped).toEqual({
      displayName: '스토어명 길이 오류',
      address: '지역 매핑 실패',
      birthDate: '생년월일 형식 오류',
    });

    const unauth = sellerProfileLoadError(
      new ApiError({ kind: 'api', status: 401, code: 'UNAUTHENTICATED', message: 'unauth' }),
    );
    expect(unauth.state).toBe('forbidden');
    expect(unauth.status).toBe(401);

    const forbidden = sellerProfileLoadError(
      new ApiError({ kind: 'api', status: 403, code: 'FORBIDDEN', message: 'forbidden' }),
    );
    expect(forbidden.state).toBe('forbidden');
    expect(forbidden.status).toBe(403);
  });
});
