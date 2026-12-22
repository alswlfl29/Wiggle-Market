export interface QuestionDraft {
  title: string;
  body: string;
  updatedAt: number;
}

const DRAFT_KEY_PREFIX = 'wm:qna-draft:';

function getStorage(): Storage | null {
  if (typeof window === 'undefined') {
    return null;
  }
  try {
    return window.sessionStorage;
  } catch {
    return null;
  }
}

export function createQuestionDraftKey(saleId: string): string {
  return `${DRAFT_KEY_PREFIX}create:${saleId}`;
}

export function editQuestionDraftKey(questionId: string): string {
  return `${DRAFT_KEY_PREFIX}edit:${questionId}`;
}

export function loadQuestionDraft(key: string): QuestionDraft | null {
  const storage = getStorage();
  if (!storage) {
    return null;
  }
  try {
    const raw = storage.getItem(key);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<QuestionDraft>;
    if (typeof parsed.title !== 'string' || typeof parsed.body !== 'string') {
      return null;
    }
    return {
      title: parsed.title,
      body: parsed.body,
      updatedAt: typeof parsed.updatedAt === 'number' ? parsed.updatedAt : Date.now(),
    };
  } catch {
    return null;
  }
}

export function saveQuestionDraft(key: string, title: string, body: string): void {
  const storage = getStorage();
  if (!storage) {
    return;
  }
  try {
    const payload: QuestionDraft = {
      title,
      body,
      updatedAt: Date.now(),
    };
    storage.setItem(key, JSON.stringify(payload));
  } catch {
    // 저장소 용량 초과나 프라이빗 모드 제한은 무시하고 현재 화면 입력을 유지한다.
  }
}

export function clearQuestionDraft(key: string): void {
  const storage = getStorage();
  if (!storage) {
    return;
  }
  try {
    storage.removeItem(key);
  } catch {
    // ignore storage errors
  }
}
