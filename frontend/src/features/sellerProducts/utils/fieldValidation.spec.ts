import { describe, expect, it } from 'vitest';
import { createEmptyProductRegistrationDraft, type RegistrationPolicy } from '../types';
import {
  getPolicyFieldValue,
  getPolicyReadiness,
  reconcileDraftForPolicy,
  setPolicyFieldValue,
  validateBasicSale,
  validatePolicySection,
} from './fieldValidation';

const STROLLER_POLICY: RegistrationPolicy = {
  category: { id: '101', code: 'STROLLER', name: '유모차', parent_id: '1' },
  product_fields: [
    {
      field_key: 'model_name',
      label: '모델명',
      value_type: 'TEXT',
      required: true,
      source_field: 'model_name',
      validation: { max_length: 200 },
      display_order: 1,
    },
    {
      field_key: 'manufacturer',
      label: '제조사',
      value_type: 'TEXT',
      required: false,
      source_field: 'manufacturer',
      validation: { max_length: 200 },
      display_order: 2,
    },
    {
      field_key: 'manufactured_on',
      label: '제조년월',
      value_type: 'MONTH',
      required: false,
      source_field: 'manufactured_on',
      validation: { date_precision: 'MONTH' },
      display_order: 3,
    },
    {
      field_key: 'folding_type',
      label: '접이 방식',
      value_type: 'SELECT',
      required: false,
      source_field: null,
      validation: { options: ['원터치', '양손', '기타'] },
      display_order: 4,
    },
    {
      field_key: 'max_load_kg',
      label: '권장 최대 하중(kg)',
      value_type: 'NUMBER',
      required: false,
      source_field: null,
      validation: { min: 1, max: 50 },
      display_order: 5,
    },
  ],
  notice_group_code: 'INFANT_GOODS',
  notice_fields: [
    {
      field_key: 'name',
      label: '품명',
      value_type: 'TEXT',
      required: true,
      source_field: 'name',
      validation: { max_length: 100 },
      display_order: 1,
    },
    {
      field_key: 'model_name',
      label: '모델명',
      value_type: 'TEXT',
      required: true,
      source_field: 'model_name',
      validation: { max_length: 200 },
      display_order: 2,
    },
    {
      field_key: 'certification_type',
      label: '인증 유형',
      value_type: 'TEXT',
      required: true,
      source_field: 'certification_type',
      validation: { max_length: 80 },
      display_order: 3,
    },
    {
      field_key: 'quality_assurance',
      label: '품질보증·A/S 안내',
      value_type: 'TEXT',
      required: true,
      source_field: 'quality_assurance',
      validation: { max_length: 2000 },
      display_order: 4,
    },
    {
      field_key: 'country_of_origin',
      label: '제조국',
      value_type: 'TEXT',
      required: true,
      source_field: null,
      validation: { max_length: 100 },
      display_order: 5,
    },
  ],
  certification_types: [
    {
      certification_type: 'SAFETY_CONFIRMATION',
      number_required: true,
      lookup_supported: true,
      allow_cert_empty: false,
      allow_unsupported: false,
      match_required: true,
      guidance: '안전확인 신고번호와 공식 모델명을 입력하세요.',
    },
  ],
  policy_ready: true,
};

const CAR_SEAT_POLICY: RegistrationPolicy = {
  category: { id: '102', code: 'CAR_SEAT', name: '카시트', parent_id: '1' },
  product_fields: [
    {
      field_key: 'model_name',
      label: '모델명',
      value_type: 'TEXT',
      required: true,
      source_field: 'model_name',
      validation: { max_length: 200 },
      display_order: 1,
    },
    {
      field_key: 'manufactured_on',
      label: '제조일자',
      value_type: 'DATE',
      required: true,
      source_field: 'manufactured_on',
      validation: { date_precision: 'DAY' },
      display_order: 2,
    },
    {
      field_key: 'installation_type',
      label: '설치 방식',
      value_type: 'SELECT',
      required: true,
      source_field: null,
      validation: { options: ['ISOFIX', '안전벨트'] },
      display_order: 3,
    },
  ],
  notice_group_code: 'INFANT_GOODS',
  notice_fields: [
    {
      field_key: 'name',
      label: '품명',
      value_type: 'TEXT',
      required: true,
      source_field: 'name',
      validation: { max_length: 100 },
      display_order: 1,
    },
    {
      field_key: 'country_of_origin',
      label: '제조국',
      value_type: 'TEXT',
      required: true,
      source_field: null,
      validation: { max_length: 100 },
      display_order: 2,
    },
  ],
  certification_types: [
    {
      certification_type: 'SAFETY_CERTIFICATION',
      number_required: true,
      lookup_supported: true,
      allow_cert_empty: false,
      allow_unsupported: false,
      match_required: true,
      guidance: '안전인증번호와 공식 모델명을 입력하세요.',
    },
  ],
  policy_ready: true,
};

describe('fieldValidation', () => {
  const fixedNow = new Date('2026-12-22T10:00:00');

  describe('validateBasicSale', () => {
    it('판매가 0원(무료 티켓팅)과 유효한 기간·재고·한도를 허용한다', () => {
      const errors = validateBasicSale(
        {
          name: '무료 나눔 체험 유모차',
          unitPrice: '0',
          startsAt: '2026-12-23T10:00',
          endsAt: '2026-12-23T18:00',
          supplyQuantity: '10',
          perMemberLimit: '2',
        },
        fixedNow,
      );

      expect(errors).toEqual({});
    });

    it('재고 0, 한도 0, 한도>재고, 음수 금액, 과거 시작일시, 종료일시<=시작일시를 모두 위치별로 차단한다', () => {
      const errors = validateBasicSale(
        {
          name: '   ',
          unitPrice: '-100',
          startsAt: '2026-12-22T09:00',
          endsAt: '2026-12-22T09:00',
          supplyQuantity: '0',
          perMemberLimit: '0',
        },
        fixedNow,
      );

      expect(errors.name).toBeTruthy();
      expect(errors.unitPrice).toContain('0원 이상');
      expect(errors.startsAt).toContain('현재 시각 이후');
      expect(errors.endsAt).toContain('판매 시작일시보다 이후');
      expect(errors.supplyQuantity).toContain('1개 이상');
      expect(errors.perMemberLimit).toContain('1개 이상');
    });

    it('회원별 누적 구매 한도가 재고수량을 초과하면 오류를 반환한다', () => {
      const errors = validateBasicSale(
        {
          name: '아기 블록 기본 세트',
          unitPrice: '24000',
          startsAt: '2026-12-23T10:00',
          endsAt: '2026-12-23T18:00',
          supplyQuantity: '3',
          perMemberLimit: '5',
        },
        fixedNow,
      );

      expect(errors.perMemberLimit).toContain('재고수량 이하');
      expect(errors.supplyQuantity).toBeUndefined();
    });
  });

  describe('getPolicyReadiness', () => {
    it('policy_ready=false 또는 필수 정의 누락 품목을 차단한다', () => {
      expect(getPolicyReadiness(null).ready).toBe(false);
      expect(getPolicyReadiness({ ...STROLLER_POLICY, policy_ready: false }).ready).toBe(false);
      expect(getPolicyReadiness({ ...STROLLER_POLICY, product_fields: [] }).ready).toBe(false);
      expect(getPolicyReadiness({ ...STROLLER_POLICY, notice_fields: [] }).ready).toBe(false);
      expect(getPolicyReadiness({ ...STROLLER_POLICY, notice_group_code: null }).ready).toBe(false);
      expect(getPolicyReadiness({ ...STROLLER_POLICY, certification_types: [] }).ready).toBe(false);
      expect(getPolicyReadiness(STROLLER_POLICY).ready).toBe(true);
    });
  });

  describe('동적 필드 검증 및 날짜 단위(DAY/MONTH)', () => {
    it('MONTH 단위 제조년월은 YYYY-MM만 허용하고 YYYY-MM-DD를 거부한다', () => {
      const draft = createEmptyProductRegistrationDraft();
      draft.productBase.model_name = 'ST-100';
      draft.productBase.manufactured_on = '2026-10-01';
      draft.attributeValues.folding_type = '없는방식';
      draft.attributeValues.max_load_kg = '99';

      const errors = validatePolicySection(draft, STROLLER_POLICY, 'product');
      expect(errors.manufactured_on).toContain('YYYY-MM');
      expect(errors.folding_type).toContain('허용된 선택지');
      expect(errors.max_load_kg).toContain('50 이하');
    });

    it('DATE 단위 제조일자는 존재하지 않는 달력 날짜와 YYYY-MM 형식을 거부한다', () => {
      const draft = createEmptyProductRegistrationDraft();
      draft.productBase.model_name = 'CS-200';
      draft.productBase.manufactured_on = '2026-02-30';
      draft.attributeValues.installation_type = 'ISOFIX';

      const invalidDayErrors = validatePolicySection(draft, CAR_SEAT_POLICY, 'product');
      expect(invalidDayErrors.manufactured_on).toContain('YYYY-MM-DD');

      draft.productBase.manufactured_on = '2026-10';
      const monthFormatErrors = validatePolicySection(draft, CAR_SEAT_POLICY, 'product');
      expect(monthFormatErrors.manufactured_on).toContain('YYYY-MM-DD');

      draft.productBase.manufactured_on = '2026-10-15';
      const validErrors = validatePolicySection(draft, CAR_SEAT_POLICY, 'product');
      expect(validErrors).toEqual({});
    });
  });

  describe('고시 source_field 재사용 및 품목 변경 정합성', () => {
    it('고시 단계에서 앞 단계 기본 컬럼(source_field)을 재사용하고 noticeValues에 중복 저장하지 않는다', () => {
      const draft = createEmptyProductRegistrationDraft();
      draft.basic.name = '프리미엄 유모차';
      draft.productBase.model_name = 'ST-PRO';
      draft.certification.certificationType = 'SAFETY_CONFIRMATION';

      const nameField = STROLLER_POLICY.notice_fields[0]!;
      const modelField = STROLLER_POLICY.notice_fields[1]!;
      const qaField = STROLLER_POLICY.notice_fields[3]!;
      const originField = STROLLER_POLICY.notice_fields[4]!;

      expect(getPolicyFieldValue(draft, nameField, 'notice')).toBe('프리미엄 유모차');
      expect(getPolicyFieldValue(draft, modelField, 'notice')).toBe('ST-PRO');

      setPolicyFieldValue(draft, qaField, 'notice', '1년 무상 A/S');
      setPolicyFieldValue(draft, originField, 'notice', '대한민국');

      expect(draft.productBase.quality_assurance).toBe('1년 무상 A/S');
      expect(draft.noticeValues.quality_assurance).toBeUndefined();
      expect(draft.noticeValues.country_of_origin).toBe('대한민국');

      expect(validatePolicySection(draft, STROLLER_POLICY, 'notice')).toEqual({});
    });

    it('품목 전환 시 이전 품목 전용 속성과 불일치하는 제조일자 단위·인증정보를 정리하고 공통 기본값은 유지한다', () => {
      const draft = createEmptyProductRegistrationDraft();
      draft.basic.name = '안전 카시트';
      draft.productBase.model_name = 'COMMON-01';
      draft.productBase.manufactured_on = '2026-10';
      draft.manufactureDatePrecision = 'MONTH';
      draft.attributeValues.folding_type = '원터치';
      draft.noticeValues.country_of_origin = '대한민국';
      draft.certification.certificationType = 'SAFETY_CONFIRMATION';
      draft.certification.certificationNumber = 'CB061R0000-6001';

      const summary = reconcileDraftForPolicy(draft, CAR_SEAT_POLICY);

      expect(summary.removedAttributeKeys).toEqual(['folding_type']);
      expect(summary.resetManufacturedOn).toBe(true);
      expect(summary.resetCertification).toBe(true);
      expect(draft.attributeValues.folding_type).toBeUndefined();
      expect(draft.productBase.manufactured_on).toBe('');
      expect(draft.manufactureDatePrecision).toBeNull();
      expect(draft.productBase.model_name).toBe('COMMON-01');
      expect(draft.noticeValues.country_of_origin).toBe('대한민국');
      expect(draft.certification.certificationType).toBe('');
    });
  });
});
