import { describe, expect, it } from 'vitest';
import {
  getQuestionAnswerStatusBadge,
  isUncertainSubmitError,
  mapQuestionFieldErrors,
  QUESTION_BODY_MAX_LENGTH,
  QUESTION_TITLE_MAX_LENGTH,
  validateQuestionInput,
} from './qnaValidation';

describe('qnaValidation', () => {
  it('rejects blank title and body after trimming', () => {
    const result = validateQuestionInput('   ', '\n\t ');

    expect(result.valid).toBe(false);
    expect(result.errors.title).toContain('문의 제목');
    expect(result.errors.body).toContain('문의 내용');
  });

  it('rejects title and body exceeding max length', () => {
    const result = validateQuestionInput(
      '가'.repeat(QUESTION_TITLE_MAX_LENGTH + 1),
      '나'.repeat(QUESTION_BODY_MAX_LENGTH + 1),
    );

    expect(result.valid).toBe(false);
    expect(result.errors.title).toContain('100자 이하');
    expect(result.errors.body).toContain('1000자 이하');
  });

  it('accepts valid trimmed input', () => {
    const result = validateQuestionInput('  보관함 크기 문의  ', '  가로 세로 길이가 궁금해요.  ');

    expect(result.valid).toBe(true);
    expect(result.trimmedTitle).toBe('보관함 크기 문의');
    expect(result.trimmedBody).toBe('가로 세로 길이가 궁금해요.');
    expect(result.errors).toEqual({});
  });

  it('maps server field errors to title and body', () => {
    const mapped = mapQuestionFieldErrors([
      { field: 'title', code: 'INVALID_INPUT', message: '제목은 100자 이하입니다.' },
      { field: 'body', code: 'INVALID_INPUT', message: '내용은 비워둘 수 없습니다.' },
    ]);

    expect(mapped).toEqual({
      title: '제목은 100자 이하입니다.',
      body: '내용은 비워둘 수 없습니다.',
    });
  });

  it('returns status badge definitions for WAITING and ANSWERED', () => {
    expect(getQuestionAnswerStatusBadge('WAITING').label).toBe('답변 대기');
    expect(getQuestionAnswerStatusBadge('ANSWERED').label).toBe('답변 완료');
  });

  it('identifies network and 5xx errors as uncertain submit outcomes', () => {
    expect(isUncertainSubmitError({ isNetworkError: true, status: null })).toBe(true);
    expect(isUncertainSubmitError({ kind: 'invalid_response', status: 200 })).toBe(true);
    expect(isUncertainSubmitError({ status: 503 })).toBe(true);
    expect(isUncertainSubmitError({ status: 400 })).toBe(false);
  });
});
