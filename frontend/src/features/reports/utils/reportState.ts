import type { UiBadgeTone, UiSelectOption } from '../../../components/ui';
import { isApiError } from '../../../types/apiError';
import type { ReportReasonCode, ReportReceipt, ReportSourceMode } from '../types';

export const REPORT_BODY_MAX_LENGTH = 2000;

export const REPORT_REASON_OPTIONS: ReadonlyArray<UiSelectOption & { value: ReportReasonCode }> = [
  { value: 'ADVANCE_PAYMENT', label: '선입금 유도' },
  { value: 'NO_SHOW', label: '노쇼·약속 불이행' },
  { value: 'CONDITION_MISMATCH', label: '상품 상태 불일치' },
  { value: 'PERSONAL_DATA', label: '개인정보 요구·유출' },
  { value: 'OTHER', label: '기타' },
];

export const REPORT_REASON_LABELS: Readonly<Record<ReportReasonCode, string>> = {
  ADVANCE_PAYMENT: '선입금 유도',
  NO_SHOW: '노쇼·약속 불이행',
  CONDITION_MISMATCH: '상품 상태 불일치',
  PERSONAL_DATA: '개인정보 요구·유출',
  OTHER: '기타',
};

export const REPORT_STATUS_BADGE: Readonly<{
  label: string;
  tone: UiBadgeTone;
  variant: 'soft';
}> = {
  label: '접수 완료',
  tone: 'info',
  variant: 'soft',
};

export const REPORT_DEFAULT_NOTICES: ReadonlyArray<string> = [
  '신고 접수만으로 거래가 자동 취소되거나 상대가 자동 제재되지 않아요.',
  '접수된 내역은 마이페이지 > 내 신고에서 확인할 수 있어요.',
];

export interface ReportLoadErrorState {
  kind: 'unauthenticated' | 'forbidden' | 'not_found' | 'error';
  title: string;
  description: string;
}

export interface ReportSubmitErrorState {
  kind: 'unauthenticated' | 'forbidden' | 'duplicate' | 'validation' | 'not_found' | 'error';
  message: string;
  fieldErrors: Partial<Record<'reason_code' | 'body', string>>;
}

export interface ReportFormValidationResult {
  valid: boolean;
  errors: Partial<Record<'reason_code' | 'body', string>>;
}

const POSITIVE_ID_PATTERN = /^[1-9][0-9]*$/;
const RECEIPT_STORAGE_PREFIX = 'wm:report-receipt:';

export function isValidPositiveReportId(value: string | null | undefined): value is string {
  return typeof value === 'string' && POSITIVE_ID_PATTERN.test(value.trim());
}

export function isReportReasonCode(value: string): value is ReportReasonCode {
  return Object.prototype.hasOwnProperty.call(REPORT_REASON_LABELS, value);
}

export function getReportReasonLabel(code: ReportReasonCode | null | undefined): string {
  if (!code) {
    return '사유 확인 불가';
  }
  return REPORT_REASON_LABELS[code] ?? '기타';
}

export function countCodePoints(value: string): number {
  return Array.from(value).length;
}

export function validateReportForm(reasonCode: string, body: string): ReportFormValidationResult {
  const errors: Partial<Record<'reason_code' | 'body', string>> = {};

  if (!reasonCode || !isReportReasonCode(reasonCode)) {
    errors.reason_code = '신고 사유를 선택해 주세요.';
  }

  const trimmedBody = body.trim();
  const codePointLength = countCodePoints(trimmedBody);
  if (codePointLength < 1) {
    errors.body = '신고 상세 내용을 입력해 주세요.';
  } else if (codePointLength > REPORT_BODY_MAX_LENGTH) {
    errors.body = `신고 상세 내용은 1자 이상 ${REPORT_BODY_MAX_LENGTH.toLocaleString('ko-KR')}자 이하로 입력해 주세요.`;
  }

  return {
    valid: Object.keys(errors).length === 0,
    errors,
  };
}

export function resolveReportContextError(
  error: unknown,
  mode: ReportSourceMode,
): ReportLoadErrorState {
  if (isApiError(error)) {
    if (error.isUnauthorized || error.status === 401) {
      return {
        kind: 'unauthenticated',
        title: '로그인이 필요해요',
        description: '신고를 접수하려면 일반 회원으로 로그인해 주세요.',
      };
    }
    if (error.status === 403 || error.code === 'FORBIDDEN' || error.code === 'OWN_REPORT_TARGET') {
      return {
        kind: 'forbidden',
        title:
          error.code === 'OWN_REPORT_TARGET'
            ? '본인은 신고할 수 없어요'
            : '일반 회원 전용 기능이에요',
        description:
          error.code === 'OWN_REPORT_TARGET'
            ? '본인을 신고 대상으로 접수할 수 없어요.'
            : '판매업체·관리자 계정에서는 개인 거래 신고를 접수할 수 없어요.',
      };
    }
    if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
      return {
        kind: 'not_found',
        title:
          mode === 'conversation'
            ? '신고할 대화를 찾을 수 없어요'
            : '신고할 게시글을 찾을 수 없어요',
        description:
          mode === 'conversation'
            ? '본인이 참여한 대화에서만 상대를 신고할 수 있어요.'
            : '삭제되었거나 존재하지 않는 게시글은 직접 신고할 수 없어요.',
      };
    }
    return {
      kind: 'error',
      title: '신고 대상을 불러오지 못했어요',
      description: error.message || '잠시 후 다시 시도해 주세요.',
    };
  }

  return {
    kind: 'error',
    title: '신고 대상을 불러오지 못했어요',
    description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
  };
}

export function resolveReportSubmitError(error: unknown): ReportSubmitErrorState {
  if (isApiError(error)) {
    if (error.isUnauthorized || error.status === 401) {
      return {
        kind: 'unauthenticated',
        message: '로그인 세션이 만료됐어요. 다시 로그인한 뒤 신고를 접수해 주세요.',
        fieldErrors: {},
      };
    }
    if (error.status === 409 || error.code === 'DUPLICATE_REPORT') {
      return {
        kind: 'duplicate',
        message: '이미 동일한 대상에 대해 접수된 신고가 있어요. 입력한 내용은 그대로 유지돼요.',
        fieldErrors: {},
      };
    }
    if (error.code === 'OWN_REPORT_TARGET') {
      return {
        kind: 'forbidden',
        message: '본인을 신고 대상으로 접수할 수 없어요.',
        fieldErrors: {},
      };
    }
    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        kind: 'forbidden',
        message: '일반 회원 계정에서만 신고를 접수할 수 있어요.',
        fieldErrors: {},
      };
    }
    if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
      return {
        kind: 'not_found',
        message: '신고할 게시글 또는 대화를 찾을 수 없어요.',
        fieldErrors: {},
      };
    }
    if (error.status === 400 || error.code === 'INVALID_INPUT') {
      const fieldErrors: Partial<Record<'reason_code' | 'body', string>> = {};
      for (const item of error.fields ?? []) {
        if (item.field === 'reason_code' && !fieldErrors.reason_code) {
          fieldErrors.reason_code = item.message || '올바른 신고 사유를 선택해 주세요.';
        } else if (item.field === 'body' && !fieldErrors.body) {
          fieldErrors.body = item.message || '신고 상세 내용을 확인해 주세요.';
        }
      }
      return {
        kind: 'validation',
        message: error.message || '입력 내용을 확인한 뒤 다시 시도해 주세요.',
        fieldErrors,
      };
    }
    return {
      kind: 'error',
      message:
        error.message ||
        '일시적인 오류로 신고를 접수하지 못했어요. 입력한 내용은 그대로 유지되어 있으니 다시 시도해 주세요.',
      fieldErrors: {},
    };
  }

  return {
    kind: 'error',
    message:
      '일시적인 오류로 신고를 접수하지 못했어요. 입력한 내용은 그대로 유지되어 있으니 다시 시도해 주세요.',
    fieldErrors: {},
  };
}

export function resolveMyReportError(
  error: unknown,
  scope: 'list' | 'detail',
): ReportLoadErrorState {
  if (isApiError(error)) {
    if (error.isUnauthorized || error.status === 401) {
      return {
        kind: 'unauthenticated',
        title: '로그인이 필요해요',
        description: '내 신고 내역을 확인하려면 일반 회원으로 로그인해 주세요.',
      };
    }
    if (error.status === 403 || error.code === 'FORBIDDEN') {
      return {
        kind: 'forbidden',
        title: '일반 회원 전용 메뉴예요',
        description: '내 신고 내역은 일반 회원 계정에서만 조회할 수 있어요.',
      };
    }
    if (scope === 'detail' && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
      return {
        kind: 'not_found',
        title: '신고 내역을 찾을 수 없어요',
        description: '본인이 접수한 신고만 확인할 수 있어요.',
      };
    }
    return {
      kind: 'error',
      title:
        scope === 'detail' ? '신고 상세를 불러오지 못했어요' : '내 신고 내역을 불러오지 못했어요',
      description: error.message || '잠시 후 다시 시도해 주세요.',
    };
  }

  return {
    kind: 'error',
    title:
      scope === 'detail' ? '신고 상세를 불러오지 못했어요' : '내 신고 내역을 불러오지 못했어요',
    description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
  };
}

export function formatReportDateTime(isoTimestamp: string | null | undefined): string {
  if (!isoTimestamp) {
    return '-';
  }
  const parsedMs = Date.parse(isoTimestamp);
  if (Number.isNaN(parsedMs)) {
    return '-';
  }
  try {
    return new Intl.DateTimeFormat('ko-KR', {
      timeZone: 'Asia/Seoul',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    }).format(new Date(parsedMs));
  } catch {
    return isoTimestamp.slice(0, 16).replace('T', ' ');
  }
}

export function saveReportReceipt(receipt: ReportReceipt): void {
  if (typeof window === 'undefined') {
    return;
  }
  try {
    window.sessionStorage.setItem(
      `${RECEIPT_STORAGE_PREFIX}${receipt.id}`,
      JSON.stringify(receipt),
    );
  } catch {
    // Ignore storage quota / privacy mode errors.
  }
}

export function loadReportReceipt(reportId: string): ReportReceipt | null {
  if (typeof window === 'undefined' || !isValidPositiveReportId(reportId)) {
    return null;
  }
  try {
    const raw = window.sessionStorage.getItem(`${RECEIPT_STORAGE_PREFIX}${reportId}`);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<ReportReceipt>;
    if (!parsed || parsed.id !== reportId || typeof parsed.created_at !== 'string') {
      return null;
    }
    return {
      id: parsed.id,
      created_at: parsed.created_at,
      reason_code:
        parsed.reason_code && isReportReasonCode(parsed.reason_code) ? parsed.reason_code : null,
      source: parsed.source === 'conversation' ? 'conversation' : 'trade',
      trade_post_id: typeof parsed.trade_post_id === 'string' ? parsed.trade_post_id : null,
      conversation_id: typeof parsed.conversation_id === 'string' ? parsed.conversation_id : null,
      target_title: typeof parsed.target_title === 'string' ? parsed.target_title : null,
      counterparty_nickname:
        typeof parsed.counterparty_nickname === 'string' ? parsed.counterparty_nickname : null,
    };
  } catch {
    return null;
  }
}
