import type { UiBadgeTone, UiBadgeVariant } from '../../../components/ui';
import type { ApiFieldError } from '../../../types/apiError';
import type { QuestionAnswerStatus } from '../types';

export const QUESTION_TITLE_MAX_LENGTH = 100;
export const QUESTION_BODY_MAX_LENGTH = 1000;

export interface QuestionFormErrors {
  title?: string;
  body?: string;
}

export interface QuestionValidationResult {
  valid: boolean;
  trimmedTitle: string;
  trimmedBody: string;
  errors: QuestionFormErrors;
}

export function validateQuestionInput(title: string, body: string): QuestionValidationResult {
  const trimmedTitle = title.trim();
  const trimmedBody = body.trim();
  const errors: QuestionFormErrors = {};

  if (!trimmedTitle) {
    errors.title = '문의 제목을 입력해 주세요.';
  } else if (trimmedTitle.length > QUESTION_TITLE_MAX_LENGTH) {
    errors.title = `문의 제목은 ${QUESTION_TITLE_MAX_LENGTH}자 이하로 입력해 주세요.`;
  }

  if (!trimmedBody) {
    errors.body = '문의 내용을 입력해 주세요.';
  } else if (trimmedBody.length > QUESTION_BODY_MAX_LENGTH) {
    errors.body = `문의 내용은 ${QUESTION_BODY_MAX_LENGTH}자 이하로 입력해 주세요.`;
  }

  return {
    valid: !errors.title && !errors.body,
    trimmedTitle,
    trimmedBody,
    errors,
  };
}

export function mapQuestionFieldErrors(fields: readonly ApiFieldError[]): QuestionFormErrors {
  const errors: QuestionFormErrors = {};
  for (const fieldError of fields) {
    if (fieldError.field === 'title' && !errors.title) {
      errors.title = fieldError.message || '문의 제목을 다시 확인해 주세요.';
    } else if (fieldError.field === 'body' && !errors.body) {
      errors.body = fieldError.message || '문의 내용을 다시 확인해 주세요.';
    }
  }
  return errors;
}

export function getQuestionAnswerStatusBadge(status: QuestionAnswerStatus): {
  label: string;
  tone: UiBadgeTone;
  variant: UiBadgeVariant;
} {
  if (status === 'ANSWERED') {
    return {
      label: '답변 완료',
      tone: 'positive',
      variant: 'soft',
    };
  }
  return {
    label: '답변 대기',
    tone: 'brand',
    variant: 'solid',
  };
}

export function isUncertainSubmitError(error: {
  isNetworkError?: boolean;
  status?: number | null;
  kind?: string;
}): boolean {
  if (error.isNetworkError || error.kind === 'network' || error.kind === 'invalid_response') {
    return true;
  }
  return typeof error.status === 'number' && error.status >= 500;
}
