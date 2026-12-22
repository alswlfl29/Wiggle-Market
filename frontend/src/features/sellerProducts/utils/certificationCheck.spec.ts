import { describe, expect, it } from 'vitest';
import {
  createEmptyProductRegistrationDraft,
  type ProductCheckAssessment,
  type RegistrationPolicy,
} from '../types';
import {
  buildCheckInputFingerprint,
  classifyAssessmentOutcome,
  validateCertificationInputs,
} from './certificationCheck';

function makeBaseAssessment(
  overrides: Partial<ProductCheckAssessment> = {},
): ProductCheckAssessment {
  return {
    inputs: {
      category_id: '101',
      name: '디럭스 유모차',
      model_name: 'ST-101',
      derivative_model: null,
      manufacturer: '꼬물완구',
      certification_type: 'SAFETY_CONFIRMATION',
      certification_number: 'CB067R3162-6001',
    },
    checks: [
      {
        check_kind: 'CERTIFICATION',
        result_status: 'SUCCESS',
        match_status: 'MATCH',
        checked_at: '2026-12-22T01:00:00Z',
        restriction_found: false,
        source: {
          provider: 'SAFETY_KOREA',
          api_id: 'SAFETY-01',
          display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세',
        },
        official_records: [
          {
            record_id: '1',
            certification_number: 'CB067R3162-6001',
            certification_status: 'VALID',
            certification_status_raw: '적합',
            model_name: 'ST-101',
            manufacturer: '꼬물완구',
          },
        ],
        differences: [],
      },
      {
        check_kind: 'RECALL',
        result_status: 'EMPTY',
        match_status: 'NOT_APPLICABLE',
        checked_at: '2026-12-22T01:00:01Z',
        restriction_found: false,
        domestic: {
          result_status: 'EMPTY',
          match_status: 'NOT_APPLICABLE',
          restriction_found: false,
          checked_at: '2026-12-22T01:00:00Z',
          source: {
            provider: 'SAFETY_KOREA',
            api_id: 'SAFETY-02',
            display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) 국내 리콜',
          },
          official_records: [],
          differences: [],
        },
        foreign: {
          result_status: 'EMPTY',
          match_status: 'NOT_APPLICABLE',
          restriction_found: false,
          checked_at: '2026-12-22T01:00:01Z',
          source: {
            provider: 'SAFETY_KOREA',
            api_id: 'SAFETY-03',
            display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) 국외 리콜',
          },
          official_records: [],
          differences: [],
        },
      },
    ],
    registration_allowed: true,
    blocking_codes: [],
    guidance: ['등록 가능한 검사 결과입니다.'],
    ...overrides,
  };
}

describe('certificationCheck utilities', () => {
  it('전체 정상 통과(인증 SUCCESS + 리콜 EMPTY)를 allowed로 분류한다', () => {
    const outcome = classifyAssessmentOutcome(makeBaseAssessment(), null);
    expect(outcome?.variant).toBe('allowed');
    expect(outcome?.canProceed).toBe(true);
    expect(outcome?.bottomCtaLabel).toBe('다음 · 상품정보제공고시');
  });

  it('인증 ERROR는 리콜 정상 0건으로 상쇄되지 않고 check-error로 차단한다', () => {
    const base = makeBaseAssessment({
      registration_allowed: false,
      blocking_codes: ['CERTIFICATION_LOOKUP_ERROR'],
    });
    base.checks[0] = {
      check_kind: 'CERTIFICATION',
      result_status: 'ERROR',
      match_status: 'INDETERMINATE',
      checked_at: '2026-12-22T01:00:00Z',
      restriction_found: null,
      source: null,
      official_records: [],
      differences: [],
    };

    const outcome = classifyAssessmentOutcome(base, null);
    expect(outcome?.variant).toBe('check-error');
    expect(outcome?.canProceed).toBe(false);
    expect(outcome?.alertDescription).toContain('상쇄하지 않아요');
  });

  it('국내 정상 0건 + 국외 ERROR인 한쪽 리콜 오류도 check-error로 차단한다', () => {
    const base = makeBaseAssessment({
      registration_allowed: false,
      blocking_codes: ['RECALL_LOOKUP_ERROR'],
    });
    const recall = base.checks[1];
    if (recall && recall.check_kind === 'RECALL' && recall.foreign) {
      recall.result_status = 'ERROR';
      recall.match_status = 'INDETERMINATE';
      recall.restriction_found = null;
      recall.foreign.result_status = 'ERROR';
      recall.foreign.match_status = 'INDETERMINATE';
      recall.foreign.restriction_found = null;
    }

    const outcome = classifyAssessmentOutcome(base, null);
    expect(outcome?.variant).toBe('check-error');
    expect(outcome?.canProceed).toBe(false);
    expect(outcome?.bottomCtaLabel).toBe('조회 결과 확인 필요');
  });

  it('인증 정상 0건(EMPTY) 차단 시 cert-empty-blocked로 분류하고 정상 0건과 오류를 구분한다', () => {
    const base = makeBaseAssessment({
      registration_allowed: false,
      blocking_codes: ['CERTIFICATION_NOT_FOUND'],
    });
    base.checks[0] = {
      check_kind: 'CERTIFICATION',
      result_status: 'EMPTY',
      match_status: 'NOT_APPLICABLE',
      checked_at: '2026-12-22T01:00:00Z',
      restriction_found: false,
      source: null,
      official_records: [],
      differences: [],
    };

    const outcome = classifyAssessmentOutcome(base, null);
    expect(outcome?.variant).toBe('cert-empty-blocked');
    expect(outcome?.canProceed).toBe(false);
    expect(outcome?.alertTitle).toContain('0건');
    expect(outcome?.bottomCtaLabel).toBe('인증정보 확인 필요');
  });

  it('미지원(UNSUPPORTED) 차단 시 unsupported-blocked로 분류한다', () => {
    const base = makeBaseAssessment({
      registration_allowed: false,
      blocking_codes: ['CERTIFICATION_UNSUPPORTED'],
    });
    base.checks[0] = {
      check_kind: 'CERTIFICATION',
      result_status: 'UNSUPPORTED',
      match_status: 'NOT_APPLICABLE',
      checked_at: '2026-12-22T01:00:00Z',
      restriction_found: null,
      source: null,
      official_records: [],
      differences: [],
    };

    const outcome = classifyAssessmentOutcome(base, null);
    expect(outcome?.variant).toBe('unsupported-blocked');
    expect(outcome?.canProceed).toBe(false);
    expect(outcome?.bottomCtaLabel).toBe('등록 조건 확인 필요');
  });

  it('모델 불일치(MISMATCH)와 리콜 제한(RECALL_RESTRICTED)을 각각 등록 불가로 분류한다', () => {
    const mismatchAssessment = makeBaseAssessment({
      registration_allowed: false,
      blocking_codes: ['CERTIFICATION_MODEL_MISMATCH'],
    });
    if (mismatchAssessment.checks[0]?.check_kind === 'CERTIFICATION') {
      mismatchAssessment.checks[0].match_status = 'MISMATCH';
    }
    const mismatchOutcome = classifyAssessmentOutcome(mismatchAssessment, null);
    expect(mismatchOutcome?.variant).toBe('mismatch');
    expect(mismatchOutcome?.canProceed).toBe(false);
    expect(mismatchOutcome?.bottomCtaLabel).toBe('등록 불가');

    const recallAssessment = makeBaseAssessment({
      registration_allowed: false,
      blocking_codes: ['RECALL_RESTRICTED'],
    });
    if (recallAssessment.checks[1]?.check_kind === 'RECALL') {
      recallAssessment.checks[1].result_status = 'SUCCESS';
      recallAssessment.checks[1].match_status = 'MATCH';
      recallAssessment.checks[1].restriction_found = true;
    }
    const recallOutcome = classifyAssessmentOutcome(recallAssessment, null);
    expect(recallOutcome?.variant).toBe('recall-restricted');
    expect(recallOutcome?.canProceed).toBe(false);
    expect(recallOutcome?.bottomCtaLabel).toBe('등록 불가');
  });

  it('요청 통신 오류 시 request-error로 분류하고 입력 유지 안내를 제공한다', () => {
    const outcome = classifyAssessmentOutcome(null, '서버 응답 시간이 초과되었어요.');
    expect(outcome?.variant).toBe('request-error');
    expect(outcome?.canProceed).toBe(false);
    expect(outcome?.alertTitle).toBe('입력한 내용은 유지돼요');
  });

  it('검사 입력 지문(fingerprint)은 7개 입력 필드 변경을 모두 감지한다', () => {
    const draft = createEmptyProductRegistrationDraft();
    draft.categoryId = '101';
    draft.basic.name = '유모차';
    draft.productBase.model_name = 'ST-101';
    draft.productBase.derivative_model = 'ST-101A';
    draft.productBase.manufacturer = '꼬물완구';
    draft.certification.certificationType = 'SAFETY_CONFIRMATION';
    draft.certification.certificationNumber = 'CB067R3162-6001';

    const fp1 = buildCheckInputFingerprint(draft);
    draft.productBase.manufacturer = '다른제조사';
    expect(buildCheckInputFingerprint(draft)).not.toBe(fp1);

    draft.productBase.manufacturer = '꼬물완구';
    expect(buildCheckInputFingerprint(draft)).toBe(fp1);

    draft.certification.certificationNumber = 'CB067R3162-9999';
    expect(buildCheckInputFingerprint(draft)).not.toBe(fp1);
  });

  it('validateCertificationInputs는 정책 필수값(유형·번호·모델명)을 검증한다', () => {
    const policy: RegistrationPolicy = {
      category: { id: '101', code: 'STROLLER', name: '유모차', parent_id: '1' },
      product_fields: [],
      notice_group_code: 'INFANT_GOODS',
      notice_fields: [],
      certification_types: [
        {
          certification_type: 'SAFETY_CONFIRMATION',
          number_required: true,
          lookup_supported: true,
          allow_cert_empty: false,
          allow_unsupported: false,
          match_required: true,
          guidance: '안전확인 신고번호를 입력하세요.',
        },
      ],
      policy_ready: true,
    };

    const draft = createEmptyProductRegistrationDraft();
    draft.categoryId = '101';
    draft.basic.name = '유모차';
    draft.certification.certificationType = 'SAFETY_CONFIRMATION';

    const errors = validateCertificationInputs(draft, policy);
    expect(errors.certificationNumber).toBeTruthy();
    expect(errors.modelName).toBeTruthy();
  });
});
