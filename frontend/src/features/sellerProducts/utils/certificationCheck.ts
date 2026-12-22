import type {
  CertificationTypePolicy,
  CheckMatchStatus,
  CheckResultStatus,
  FieldErrorsMap,
  ProductCertificationCheck,
  ProductCheckAssessment,
  ProductCheckRequest,
  ProductRecallCheck,
  ProductRecallScopeCheck,
  ProductRegistrationDraft,
  RegistrationPolicy,
} from '../types';

export const DEFAULT_CERT_SOURCE_NAME = '국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세';
export const DEFAULT_DOMESTIC_RECALL_SOURCE_NAME =
  '국가기술표준원 제품안전정보센터(SafetyKorea) 국내 리콜';
export const DEFAULT_FOREIGN_RECALL_SOURCE_NAME =
  '국가기술표준원 제품안전정보센터(SafetyKorea) 국외 리콜';

const CERTIFICATION_TYPE_LABELS: Record<string, string> = {
  SAFETY_CERTIFICATION: '어린이제품 안전인증',
  SAFETY_CONFIRMATION: '어린이제품 안전확인',
  SUPPLIER_CONFORMITY: '공급자적합성확인',
  NOT_APPLICABLE: '인증 대상 아님',
};

const CERTIFICATION_NUMBER_MAX_LENGTH = 100;
const MODEL_NAME_MAX_LENGTH = 200;

export function formatCertificationTypeLabel(type: string | null | undefined): string {
  if (!type) {
    return '미선택';
  }
  return CERTIFICATION_TYPE_LABELS[type] ?? type;
}

export function formatCheckResultLabel(
  status: CheckResultStatus | null | undefined,
  kind: 'CERTIFICATION' | 'RECALL',
): string {
  switch (status) {
    case 'SUCCESS':
      return kind === 'CERTIFICATION' ? '공식 조회 확인' : '후보 기록 조회';
    case 'EMPTY':
      return '정상 조회 · 0건';
    case 'UNSUPPORTED':
      return '공식 조회 미지원';
    case 'ERROR':
      return '조회 오류';
    default:
      return '미확인';
  }
}

export function formatMatchStatusLabel(status: CheckMatchStatus | null | undefined): string {
  switch (status) {
    case 'MATCH':
      return '모델명·파생모델 일치';
    case 'MISMATCH':
      return '입력값 불일치';
    case 'INDETERMINATE':
      return '일치 여부 판정 불가';
    case 'NOT_APPLICABLE':
      return '대조 해당 없음';
    default:
      return '미확인';
  }
}

export function formatRecallMatchLabel(status: CheckMatchStatus | null | undefined): string {
  switch (status) {
    case 'MATCH':
      return '리콜 대상 일치';
    case 'MISMATCH':
      return '해당 제품 아님';
    case 'INDETERMINATE':
      return '동일 상품 판정 불가';
    case 'NOT_APPLICABLE':
      return '대조 해당 없음';
    default:
      return '미확인';
  }
}

export function formatRestrictionLabel(restrictionFound: boolean | null | undefined): string {
  if (restrictionFound === true) {
    return '제한 확인';
  }
  if (restrictionFound === false) {
    return '제한 없음';
  }
  return '판정 불가';
}

export function formatCertificationStatusLabel(
  status: string | null | undefined,
  raw?: string | null,
): string {
  if (raw && raw.trim()) {
    if (status === 'VALID') {
      return `${raw.trim()} (적합)`;
    }
    if (status === 'INVALID') {
      return `${raw.trim()} (비적합)`;
    }
    return raw.trim();
  }
  if (status === 'VALID') {
    return '적합';
  }
  if (status === 'INVALID') {
    return '비적합';
  }
  return '상태 미확인';
}

export function formatCheckDate(iso: string | null | undefined): string {
  if (!iso) {
    return '조회 시각 미확인';
  }
  const trimmed = iso.trim();
  if (/^\d{4}-\d{2}-\d{2}$/.test(trimmed)) {
    return trimmed.replaceAll('-', '.');
  }
  const date = new Date(trimmed);
  if (Number.isNaN(date.getTime())) {
    return trimmed;
  }
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  const hours = String(date.getHours()).padStart(2, '0');
  const minutes = String(date.getMinutes()).padStart(2, '0');
  return `${year}.${month}.${day} ${hours}:${minutes}`;
}

export function isSafeHttpUrl(url: string | null | undefined): boolean {
  if (!url) {
    return false;
  }
  const trimmed = url.trim();
  return /^https?:\/\//i.test(trimmed);
}

function normalizeText(value: string | null | undefined): string {
  return (value ?? '').trim();
}

function normalizeNullableText(value: string | null | undefined): string | null {
  const trimmed = normalizeText(value);
  return trimmed ? trimmed : null;
}

export function buildCheckInputFingerprint(draft: ProductRegistrationDraft): string {
  return JSON.stringify({
    category_id: normalizeText(draft.categoryId),
    name: normalizeText(draft.basic.name),
    model_name: normalizeText(draft.productBase.model_name),
    derivative_model: normalizeText(draft.productBase.derivative_model),
    manufacturer: normalizeText(draft.productBase.manufacturer),
    certification_type: normalizeText(draft.certification.certificationType),
    certification_number: normalizeText(draft.certification.certificationNumber),
  });
}

export function buildProductCheckRequest(draft: ProductRegistrationDraft): ProductCheckRequest {
  return {
    category_id: normalizeText(draft.categoryId),
    name: normalizeText(draft.basic.name),
    model_name: normalizeNullableText(draft.productBase.model_name),
    derivative_model: normalizeNullableText(draft.productBase.derivative_model),
    manufacturer: normalizeNullableText(draft.productBase.manufacturer),
    certification_type: normalizeText(draft.certification.certificationType),
    certification_number: normalizeNullableText(draft.certification.certificationNumber),
  };
}

export function findCertificationPolicy(
  policy: RegistrationPolicy | null,
  certificationType: string,
): CertificationTypePolicy | null {
  if (!policy || !certificationType) {
    return null;
  }
  return (
    policy.certification_types.find((item) => item.certification_type === certificationType) ?? null
  );
}

export function validateCertificationInputs(
  draft: ProductRegistrationDraft,
  policy: RegistrationPolicy | null,
): FieldErrorsMap {
  const errors: FieldErrorsMap = {};

  if (!draft.categoryId || !policy || !policy.policy_ready) {
    errors._policy = '품목 등록 정책을 먼저 확인해 주세요.';
    return errors;
  }

  if (!normalizeText(draft.basic.name)) {
    errors.name = '2단계 기본 판매정보에서 상품명을 먼저 입력해 주세요.';
  }

  const certType = normalizeText(draft.certification.certificationType);
  const selectedPolicy = findCertificationPolicy(policy, certType);
  if (!certType) {
    errors.certificationType = '인증·신고 유형을 선택해 주세요.';
  } else if (!selectedPolicy) {
    errors.certificationType = '선택한 품목에서 허용되지 않은 인증 유형이에요.';
  }

  const certNumber = normalizeText(draft.certification.certificationNumber);
  if (selectedPolicy?.number_required && !certNumber) {
    errors.certificationNumber = '인증·신고 번호를 입력해 주세요.';
  } else if ([...certNumber].length > CERTIFICATION_NUMBER_MAX_LENGTH) {
    errors.certificationNumber = `인증·신고 번호는 최대 ${CERTIFICATION_NUMBER_MAX_LENGTH}자까지 입력할 수 있어요.`;
  }

  const modelName = normalizeText(draft.productBase.model_name);
  const modelRequiredByProduct = policy.product_fields.some(
    (field) => field.source_field === 'model_name' && field.required,
  );
  if ((selectedPolicy?.match_required || modelRequiredByProduct) && !modelName) {
    errors.modelName = '제품 모델명을 입력해 주세요.';
  } else if ([...modelName].length > MODEL_NAME_MAX_LENGTH) {
    errors.modelName = `제품 모델명은 최대 ${MODEL_NAME_MAX_LENGTH}자까지 입력할 수 있어요.`;
  }

  const derivativeModel = normalizeText(draft.productBase.derivative_model);
  if ([...derivativeModel].length > MODEL_NAME_MAX_LENGTH) {
    errors.derivativeModel = `파생모델은 최대 ${MODEL_NAME_MAX_LENGTH}자까지 입력할 수 있어요.`;
  }

  return errors;
}

export function findCertificationCheck(
  assessment: ProductCheckAssessment | null,
): ProductCertificationCheck | null {
  if (!assessment) {
    return null;
  }
  const found = assessment.checks.find((item) => item.check_kind === 'CERTIFICATION');
  return found && found.check_kind === 'CERTIFICATION' ? found : null;
}

export function findRecallCheck(
  assessment: ProductCheckAssessment | null,
): ProductRecallCheck | null {
  if (!assessment) {
    return null;
  }
  const found = assessment.checks.find((item) => item.check_kind === 'RECALL');
  return found && found.check_kind === 'RECALL' ? found : null;
}

export type AssessmentOutcomeVariant =
  | 'allowed'
  | 'allowed-empty'
  | 'allowed-unsupported'
  | 'request-error'
  | 'check-error'
  | 'recall-restricted'
  | 'mismatch'
  | 'cert-empty-blocked'
  | 'unsupported-blocked';

export interface AssessmentOutcomeSummary {
  variant: AssessmentOutcomeVariant;
  topTitle: string;
  headline: string;
  subline: string;
  alertTone: 'positive' | 'error' | 'info' | 'neutral';
  alertTitle: string;
  alertDescription: string;
  bottomCtaLabel: string;
  canProceed: boolean;
}

export function classifyAssessmentOutcome(
  assessment: ProductCheckAssessment | null,
  requestError: string | null,
): AssessmentOutcomeSummary | null {
  if (requestError) {
    return {
      variant: 'request-error',
      topTitle: '인증·리콜 조회 안내',
      headline: '조회 정보를 불러오지 못했어요',
      subline: '일시적인 통신 오류 또는 서버 응답 지연이 발생했어요.',
      alertTone: 'error',
      alertTitle: '입력한 내용은 유지돼요',
      alertDescription: `${requestError} 조회 결과가 확인되기 전에는 등록할 수 없어요.`,
      bottomCtaLabel: '조회 결과 확인 필요',
      canProceed: false,
    };
  }

  if (!assessment) {
    return null;
  }

  const cert = findCertificationCheck(assessment);
  const recall = findRecallCheck(assessment);
  const codes = new Set(assessment.blocking_codes);

  const hasCertError = cert?.result_status === 'ERROR' || codes.has('CERTIFICATION_LOOKUP_ERROR');
  const hasRecallError =
    recall?.result_status === 'ERROR' ||
    recall?.domestic?.result_status === 'ERROR' ||
    recall?.foreign?.result_status === 'ERROR' ||
    codes.has('RECALL_LOOKUP_ERROR');

  if (hasCertError || hasRecallError) {
    const detail =
      hasCertError && !hasRecallError
        ? '공식 인증 조회에서 오류가 발생했어요. 리콜 조회가 정상 0건이더라도 인증 오류를 상쇄하지 않아요.'
        : !hasCertError && hasRecallError
          ? '국내 또는 국외 리콜 조회 중 오류가 발생했어요. 한쪽만 정상 0건이어도 전체 리콜 조회가 확인되기 전에는 등록할 수 없어요.'
          : '공식 인증과 리콜 조회 중 오류가 발생했어요. 조회 결과가 확인되기 전에는 등록할 수 없어요.';
    return {
      variant: 'check-error',
      topTitle: '인증·리콜 조회 안내',
      headline: '조회 정보를 불러오지 못했어요',
      subline: '외부 공식 조회 오류가 발생해 등록 가능 여부를 확정할 수 없어요.',
      alertTone: 'error',
      alertTitle: '입력한 내용은 유지돼요',
      alertDescription: detail,
      bottomCtaLabel: '조회 결과 확인 필요',
      canProceed: false,
    };
  }

  const hasRecallRestricted =
    recall?.restriction_found === true ||
    codes.has('RECALL_RESTRICTED') ||
    codes.has('RECALL_INDETERMINATE') ||
    (recall?.result_status === 'SUCCESS' && recall.restriction_found === null);

  if (hasRecallRestricted) {
    const isIndeterminate =
      codes.has('RECALL_INDETERMINATE') &&
      !codes.has('RECALL_RESTRICTED') &&
      recall?.restriction_found !== true;
    return {
      variant: 'recall-restricted',
      topTitle: '인증·리콜 조회 안내',
      headline: isIndeterminate ? '리콜 대상 여부를 확정할 수 없어요' : '리콜 검색 결과가 있어요',
      subline: '국내·국외 공식 리콜 기록을 확인해 주세요.',
      alertTone: 'error',
      alertTitle: '등록할 수 없어요',
      alertDescription: isIndeterminate
        ? '리콜 후보 기록의 동일 상품 여부를 확정할 수 없어요. 모델명·파생모델을 정확히 입력한 뒤 다시 조회해 주세요.'
        : '리콜 대상 근거를 확인해 주세요. 이 상품은 등록과 판매를 진행할 수 없어요.',
      bottomCtaLabel: '등록 불가',
      canProceed: false,
    };
  }

  const hasCertUnsupported =
    cert?.result_status === 'UNSUPPORTED' || codes.has('CERTIFICATION_UNSUPPORTED');
  const hasRecallUnsupported =
    recall?.result_status === 'UNSUPPORTED' || codes.has('RECALL_UNSUPPORTED');

  if ((hasCertUnsupported || hasRecallUnsupported) && !assessment.registration_allowed) {
    return {
      variant: 'unsupported-blocked',
      topTitle: '인증·리콜 조회 안내',
      headline: '공식 조회를 지원하지 않는 유형이에요',
      subline: '선택한 품목과 인증 유형의 공식 조회 지원 여부를 확인해 주세요.',
      alertTone: 'info',
      alertTitle: '등록 조건을 확인해 주세요',
      alertDescription:
        '선택한 품목과 인증 유형을 확인해 주세요. 필요한 조회 결과를 확인하기 전에는 등록할 수 없어요.',
      bottomCtaLabel: '등록 조건 확인 필요',
      canProceed: false,
    };
  }

  const hasBlockingCertMismatch =
    codes.has('CERTIFICATION_STATE_INVALID') ||
    codes.has('CERTIFICATION_DIVISION_MISMATCH') ||
    codes.has('CERTIFICATION_MODEL_MISMATCH') ||
    codes.has('CERTIFICATION_MODEL_INDETERMINATE') ||
    cert?.restriction_found === true ||
    cert?.match_status === 'MISMATCH' ||
    (cert?.result_status === 'SUCCESS' &&
      cert.match_status === 'INDETERMINATE' &&
      !assessment.registration_allowed);

  if (hasBlockingCertMismatch && !assessment.registration_allowed) {
    let headline = '모델 정보가 일치하지 않아요';
    let alertDescription = '입력한 모델명·파생모델·제조사를 공식 조회 결과와 비교해 주세요.';

    if (codes.has('CERTIFICATION_STATE_INVALID') || cert?.restriction_found === true) {
      headline = '공식 인증 상태가 적합이 아니에요';
      alertDescription =
        '취소·만료·효력상실 등 비적합 상태의 인증번호로는 상품을 등록할 수 없어요.';
    } else if (codes.has('CERTIFICATION_DIVISION_MISMATCH')) {
      headline = '인증 유형이 공식 기록과 일치하지 않아요';
      alertDescription =
        '선택한 인증 유형과 공식 인증 구분이 달라요. 인증 유형과 번호를 다시 확인해 주세요.';
    } else if (codes.has('CERTIFICATION_MODEL_INDETERMINATE')) {
      headline = '모델 일치 여부를 판정할 수 없어요';
      alertDescription =
        '공식 인증 기록에서 모델명을 대조할 수 없어 등록이 제한돼요. 모델명과 인증번호를 확인해 주세요.';
    }

    return {
      variant: 'mismatch',
      topTitle: '인증·리콜 조회 안내',
      headline,
      subline: '입력한 정보와 공식 조회 결과에 차단 사유가 있어요.',
      alertTone: 'error',
      alertTitle: '등록할 수 없어요',
      alertDescription,
      bottomCtaLabel: '등록 불가',
      canProceed: false,
    };
  }

  if (cert?.result_status === 'EMPTY' && !assessment.registration_allowed) {
    return {
      variant: 'cert-empty-blocked',
      topTitle: '인증 조회 결과',
      headline: '일치하는 인증정보가 없어요',
      subline: '조회는 정상적으로 완료됐지만 입력한 번호와 일치하는 공식 인증 기록이 없어요.',
      alertTone: 'neutral',
      alertTitle: '인증 조회 완료 · 0건',
      alertDescription:
        '검색 결과가 없다는 이유만으로 인증이 면제되거나 안전한 상품이라고 판단하지 않아요.',
      bottomCtaLabel: '인증정보 확인 필요',
      canProceed: false,
    };
  }

  if (assessment.registration_allowed) {
    if (cert?.result_status === 'EMPTY') {
      return {
        variant: 'allowed-empty',
        topTitle: '인증 조회 결과',
        headline: '조회 정보를 확인해 주세요',
        subline:
          '인증 조회는 정상 완료(0건)되었으며 품목 예외 정책과 리콜 조건을 충족해 다음 단계로 진행할 수 있어요. 공식 인증 완료로 표시하지 않아요.',
        alertTone: 'info',
        alertTitle: '등록 가능 · 인증 조회 0건 (예외 허용)',
        alertDescription:
          '검색 결과가 0건이므로 인증 완료나 안전 보장을 표시하지 않아요. 입력한 인증정보가 정확한지 다시 확인해 주세요.',
        bottomCtaLabel: '다음 · 상품정보제공고시',
        canProceed: true,
      };
    }

    if (cert?.result_status === 'UNSUPPORTED') {
      return {
        variant: 'allowed-unsupported',
        topTitle: '인증 조회 결과',
        headline: '조회 정보를 확인해 주세요',
        subline:
          '공식 자동 조회 미지원 유형이지만 품목 예외 정책과 리콜 조건을 충족해 다음 단계로 진행할 수 있어요. 공식 인증 완료로 표시하지 않아요.',
        alertTone: 'info',
        alertTitle: '등록 가능 · 공식 조회 미지원 (예외 허용)',
        alertDescription: '공식 조회 결과가 없으므로 인증 완료나 안전 보장을 표시하지 않아요.',
        bottomCtaLabel: '다음 · 상품정보제공고시',
        canProceed: true,
      };
    }

    return {
      variant: 'allowed',
      topTitle: '인증 조회 결과',
      headline: '조회 정보를 확인해 주세요',
      subline: '입력한 정보와 공식 조회 결과를 비교해요.',
      alertTone: 'positive',
      alertTitle: '사전 검사 통과 · 등록 가능',
      alertDescription:
        '조회 시점의 공식 기록 기준이며 개별 상품의 안전을 보장하지 않아요. 최종 등록 시 서버가 다시 검사합니다.',
      bottomCtaLabel: '다음 · 상품정보제공고시',
      canProceed: true,
    };
  }

  return {
    variant: 'mismatch',
    topTitle: '인증·리콜 조회 안내',
    headline: '등록 조건을 충족하지 못했어요',
    subline: '아래 검사 결과를 확인한 뒤 입력 정보를 보완해 주세요.',
    alertTone: 'error',
    alertTitle: '등록할 수 없어요',
    alertDescription: '입력한 정보와 공식 조회 결과를 다시 확인해 주세요.',
    bottomCtaLabel: '등록 불가',
    canProceed: false,
  };
}

export function getRecallScopeDescription(
  scope: ProductRecallScopeCheck<unknown>,
  scopeLabel: string,
): string {
  if (scope.result_status === 'ERROR') {
    return `${scopeLabel} 조회 중 오류가 발생했어요. 정상 0건으로 간주하지 않아요.`;
  }
  if (scope.result_status === 'UNSUPPORTED') {
    return `${scopeLabel} 자동 조회를 지원하지 않거나 조회 조건이 부족해요.`;
  }
  if (scope.result_status === 'EMPTY') {
    return scope.restriction_found === false
      ? `확인된 ${scopeLabel} 검색 결과가 없어요(정상 조회 · 0건).`
      : `${scopeLabel} 조회 결과가 0건이에요.`;
  }
  if (scope.restriction_found === true) {
    return `${scopeLabel} 기록에서 제한 대상 상품이 확인되었어요.`;
  }
  if (scope.restriction_found === false) {
    return `${scopeLabel} 후보 기록을 대조한 결과 해당 제품 제한이 확인되지 않았어요.`;
  }
  return `${scopeLabel} 후보 기록이 조회되었으며 동일 상품 여부를 확정할 수 없어요.`;
}
