import { beforeEach, describe, expect, it } from 'vitest';
import { ApiError } from '../../../types/apiError';
import type { ReportReceipt } from '../types';
import {
  REPORT_BODY_MAX_LENGTH,
  loadReportReceipt,
  resolveMyReportError,
  resolveReportContextError,
  resolveReportSubmitError,
  saveReportReceipt,
  validateReportForm,
} from './reportState';

function createApiError(
  status: number | null,
  code: string,
  message = '요청을 처리하지 못했어요.',
  options: {
    kind?: 'api' | 'network';
    fields?: Array<{ field: string; code: string; message: string }>;
  } = {},
): ApiError {
  return new ApiError({
    kind: options.kind ?? 'api',
    status,
    code,
    message,
    fields: options.fields,
  });
}

describe('validateReportForm', () => {
  it('requires a valid reason code', () => {
    const emptyReason = validateReportForm('', '선입금을 요구했어요.');
    expect(emptyReason.valid).toBe(false);
    expect(emptyReason.errors.reason_code).toBe('신고 사유를 선택해 주세요.');
    expect(emptyReason.errors.body).toBeUndefined();

    const invalidReason = validateReportForm('UNKNOWN_REASON', '선입금을 요구했어요.');
    expect(invalidReason.valid).toBe(false);
    expect(invalidReason.errors.reason_code).toBe('신고 사유를 선택해 주세요.');
  });

  it('rejects whitespace-only body', () => {
    const result = validateReportForm('NO_SHOW', '   \n\t  ');
    expect(result.valid).toBe(false);
    expect(result.errors.reason_code).toBeUndefined();
    expect(result.errors.body).toBe('신고 상세 내용을 입력해 주세요.');
  });

  it('counts Unicode code points including emojis and rejects over 2000 code points', () => {
    const atLimit = '😀'.repeat(REPORT_BODY_MAX_LENGTH);
    expect(validateReportForm('OTHER', atLimit)).toEqual({
      valid: true,
      errors: {},
    });

    const overLimit = '😀'.repeat(REPORT_BODY_MAX_LENGTH + 1);
    const result = validateReportForm('OTHER', overLimit);
    expect(result.valid).toBe(false);
    expect(result.errors.body).toBe('신고 상세 내용은 1자 이상 2,000자 이하로 입력해 주세요.');
  });

  it('passes valid reason code and trimmed body within limit', () => {
    const result = validateReportForm('ADVANCE_PAYMENT', '  계좌 이체 선입금을 요구했습니다.  ');
    expect(result).toEqual({
      valid: true,
      errors: {},
    });
  });
});

describe('resolveReportSubmitError', () => {
  it('maps 409 DUPLICATE_REPORT to duplicate kind', () => {
    const error = createApiError(409, 'DUPLICATE_REPORT', '이미 접수된 신고입니다.');
    expect(resolveReportSubmitError(error)).toEqual({
      kind: 'duplicate',
      message: '이미 동일한 대상에 대해 접수된 신고가 있어요. 입력한 내용은 그대로 유지돼요.',
      fieldErrors: {},
    });
  });

  it('maps 403 OWN_REPORT_TARGET and 403 FORBIDDEN to forbidden kind', () => {
    const ownTarget = createApiError(403, 'OWN_REPORT_TARGET');
    expect(resolveReportSubmitError(ownTarget)).toEqual({
      kind: 'forbidden',
      message: '본인을 신고 대상으로 접수할 수 없어요.',
      fieldErrors: {},
    });

    const forbidden = createApiError(403, 'FORBIDDEN');
    expect(resolveReportSubmitError(forbidden)).toEqual({
      kind: 'forbidden',
      message: '일반 회원 계정에서만 신고를 접수할 수 있어요.',
      fieldErrors: {},
    });
  });

  it('maps 401 UNAUTHENTICATED and 404 RESOURCE_NOT_FOUND', () => {
    const unauthorized = createApiError(401, 'UNAUTHENTICATED');
    expect(resolveReportSubmitError(unauthorized)).toEqual({
      kind: 'unauthenticated',
      message: '로그인 세션이 만료됐어요. 다시 로그인한 뒤 신고를 접수해 주세요.',
      fieldErrors: {},
    });

    const notFound = createApiError(404, 'RESOURCE_NOT_FOUND');
    expect(resolveReportSubmitError(notFound)).toEqual({
      kind: 'not_found',
      message: '신고할 게시글 또는 대화를 찾을 수 없어요.',
      fieldErrors: {},
    });
  });

  it('maps 400 INVALID_INPUT and field errors for reason_code and body', () => {
    const invalidInput = createApiError(400, 'INVALID_INPUT', '입력값을 확인해 주세요.', {
      fields: [
        { field: 'reason_code', code: 'INVALID', message: '유효하지 않은 사유입니다.' },
        { field: 'body', code: 'TOO_LONG', message: '2000자 이하로 입력해 주세요.' },
        { field: 'body', code: 'IGNORED_SECOND', message: '두 번째 메시지 무시' },
      ],
    });

    expect(resolveReportSubmitError(invalidInput)).toEqual({
      kind: 'validation',
      message: '입력값을 확인해 주세요.',
      fieldErrors: {
        reason_code: '유효하지 않은 사유입니다.',
        body: '2000자 이하로 입력해 주세요.',
      },
    });
  });

  it('maps generic ApiError and unknown network error to error kind', () => {
    const serverError = createApiError(503, 'SERVICE_UNAVAILABLE', '서버 점검 중입니다.');
    expect(resolveReportSubmitError(serverError)).toEqual({
      kind: 'error',
      message: '서버 점검 중입니다.',
      fieldErrors: {},
    });

    const networkError = createApiError(null, 'NETWORK_ERROR', 'Network Error', {
      kind: 'network',
    });
    expect(resolveReportSubmitError(networkError)).toEqual({
      kind: 'error',
      message: 'Network Error',
      fieldErrors: {},
    });

    expect(resolveReportSubmitError(new Error('unexpected'))).toEqual({
      kind: 'error',
      message:
        '일시적인 오류로 신고를 접수하지 못했어요. 입력한 내용은 그대로 유지되어 있으니 다시 시도해 주세요.',
      fieldErrors: {},
    });
  });
});

describe('resolveReportContextError', () => {
  it('maps 401, 403, 404, and generic errors according to mode', () => {
    expect(resolveReportContextError(createApiError(401, 'UNAUTHENTICATED'), 'trade')).toEqual({
      kind: 'unauthenticated',
      title: '로그인이 필요해요',
      description: '신고를 접수하려면 일반 회원으로 로그인해 주세요.',
    });

    expect(resolveReportContextError(createApiError(403, 'OWN_REPORT_TARGET'), 'trade')).toEqual({
      kind: 'forbidden',
      title: '본인은 신고할 수 없어요',
      description: '본인을 신고 대상으로 접수할 수 없어요.',
    });

    expect(resolveReportContextError(createApiError(403, 'FORBIDDEN'), 'conversation')).toEqual({
      kind: 'forbidden',
      title: '일반 회원 전용 기능이에요',
      description: '판매업체·관리자 계정에서는 개인 거래 신고를 접수할 수 없어요.',
    });

    expect(resolveReportContextError(createApiError(404, 'RESOURCE_NOT_FOUND'), 'trade')).toEqual({
      kind: 'not_found',
      title: '신고할 게시글을 찾을 수 없어요',
      description: '삭제되었거나 존재하지 않는 게시글은 직접 신고할 수 없어요.',
    });

    expect(
      resolveReportContextError(createApiError(404, 'RESOURCE_NOT_FOUND'), 'conversation'),
    ).toEqual({
      kind: 'not_found',
      title: '신고할 대화를 찾을 수 없어요',
      description: '본인이 참여한 대화에서만 상대를 신고할 수 있어요.',
    });

    expect(
      resolveReportContextError(createApiError(500, 'INTERNAL_ERROR', '일시적 오류'), 'trade'),
    ).toEqual({
      kind: 'error',
      title: '신고 대상을 불러오지 못했어요',
      description: '일시적 오류',
    });

    expect(resolveReportContextError(new Error('network'), 'conversation')).toEqual({
      kind: 'error',
      title: '신고 대상을 불러오지 못했어요',
      description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
    });
  });
});

describe('resolveMyReportError', () => {
  it('maps 401, 403, 404, and generic errors according to scope', () => {
    expect(resolveMyReportError(createApiError(401, 'UNAUTHENTICATED'), 'list')).toEqual({
      kind: 'unauthenticated',
      title: '로그인이 필요해요',
      description: '내 신고 내역을 확인하려면 일반 회원으로 로그인해 주세요.',
    });

    expect(resolveMyReportError(createApiError(403, 'FORBIDDEN'), 'list')).toEqual({
      kind: 'forbidden',
      title: '일반 회원 전용 메뉴예요',
      description: '내 신고 내역은 일반 회원 계정에서만 조회할 수 있어요.',
    });

    expect(resolveMyReportError(createApiError(404, 'RESOURCE_NOT_FOUND'), 'detail')).toEqual({
      kind: 'not_found',
      title: '신고 내역을 찾을 수 없어요',
      description: '본인이 접수한 신고만 확인할 수 있어요.',
    });

    expect(resolveMyReportError(createApiError(404, 'RESOURCE_NOT_FOUND', '없음'), 'list')).toEqual(
      {
        kind: 'error',
        title: '내 신고 내역을 불러오지 못했어요',
        description: '없음',
      },
    );

    expect(resolveMyReportError(new Error('network'), 'detail')).toEqual({
      kind: 'error',
      title: '신고 상세를 불러오지 못했어요',
      description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
    });
  });
});

describe('saveReportReceipt and loadReportReceipt', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
  });

  it('saves and restores a valid report receipt', () => {
    const receipt: ReportReceipt = {
      id: '1301',
      created_at: '2026-12-23T01:00:00.000000Z',
      reason_code: 'ADVANCE_PAYMENT',
      source: 'trade',
      trade_post_id: '101',
      conversation_id: null,
      target_title: '스토케 트립트랩 하이체어',
      counterparty_nickname: '판매이웃',
    };

    saveReportReceipt(receipt);
    expect(loadReportReceipt('1301')).toEqual(receipt);
  });

  it('returns null for invalid report IDs or missing/corrupted storage entries', () => {
    expect(loadReportReceipt('')).toBeNull();
    expect(loadReportReceipt('0')).toBeNull();
    expect(loadReportReceipt('-1')).toBeNull();
    expect(loadReportReceipt('abc')).toBeNull();
    expect(loadReportReceipt('9999')).toBeNull();

    window.sessionStorage.setItem('wm:report-receipt:1302', '{invalid-json');
    expect(loadReportReceipt('1302')).toBeNull();

    window.sessionStorage.setItem(
      'wm:report-receipt:1303',
      JSON.stringify({ id: '9999', created_at: '2026-12-23T01:00:00Z' }),
    );
    expect(loadReportReceipt('1303')).toBeNull();
  });
});
