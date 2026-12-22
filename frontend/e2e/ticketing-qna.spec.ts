import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-qna',
  server_time: '2026-12-14T01:00:00.000000Z',
};

interface MockQuestion {
  id: string;
  sale_id: string;
  author: { id: string; nickname: string };
  title: string;
  body: string;
  answer_status: 'WAITING' | 'ANSWERED';
  current_answer: {
    id: string;
    body: string;
    created_at: string;
    updated_at: string;
  } | null;
  created_at: string;
  updated_at: string;
  can_edit: boolean;
  can_delete: boolean;
}

function createSaleDetail(viewerRole: 'MEMBER' | null) {
  return {
    id: '801',
    product_id: '601',
    title: '아기 블록 기본 세트',
    category_id: '11',
    seller: { id: '20', display_name: '봄봄키즈' },
    unit_price: 24000,
    delivery_fee: 3000,
    starts_at: '2026-12-14T01:00:00.000000Z',
    ends_at: '2026-12-14T09:00:00.000000Z',
    display_status: 'ON_SALE',
    remaining_quantity: 28,
    per_member_limit: 2,
    dispatch_notice: '결제 완료 후 2영업일 이내 출고합니다.',
    product: {
      id: '601',
      category_id: '11',
      name: '아기 블록 기본 세트',
      gallery: [],
    },
    viewer:
      viewerRole === 'MEMBER'
        ? {
            remaining_limit: 2,
            purchasable_quantity: 2,
            pending_order_ids: [],
            action: 'BUY',
            role: 'MEMBER',
          }
        : null,
  };
}

test.describe('ticketing private Q&A flow (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('supports create, edit, answered restriction, delete confirmation, and post-delete 404', async ({
    page,
  }) => {
    const questions = new Map<string, MockQuestion>();
    let nextId = 1201;

    await page.route('**/api/v1/sales/801', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: createSaleDetail('MEMBER'), meta: META }),
      });
    });

    await page.route('**/api/v1/sales/801/my-questions*', async (route) => {
      const url = new URL(route.request().url());
      const filterStatus = url.searchParams.get('answer_status');
      const allItems = Array.from(questions.values());
      const filtered = filterStatus
        ? allItems.filter((item) => item.answer_status === filterStatus)
        : allItems;

      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            items: filtered,
            page: 1,
            size: 20,
            has_next: false,
            counts: {
              all: allItems.length,
              waiting: allItems.filter((i) => i.answer_status === 'WAITING').length,
              answered: allItems.filter((i) => i.answer_status === 'ANSWERED').length,
            },
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/sales/801/questions', async (route) => {
      const payload = route.request().postDataJSON() as { title: string; body: string };
      const id = String(nextId++);
      const created: MockQuestion = {
        id,
        sale_id: '801',
        author: { id: '7', nickname: '육아친구' },
        title: payload.title,
        body: payload.body,
        answer_status: 'WAITING',
        current_answer: null,
        created_at: '2026-12-14T01:00:00.000000Z',
        updated_at: '2026-12-14T01:00:00.000000Z',
        can_edit: true,
        can_delete: true,
      };
      questions.set(id, created);

      await route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({ data: created, meta: META }),
      });
    });

    await page.route('**/api/v1/questions/*', async (route) => {
      const method = route.request().method();
      const id = route.request().url().split('/').pop() ?? '';
      const existing = questions.get(id);

      if (method === 'GET') {
        if (!existing) {
          await route.fulfill({
            status: 404,
            contentType: 'application/json',
            body: JSON.stringify({
              error: {
                code: 'RESOURCE_NOT_FOUND',
                message: '문의를 찾을 수 없습니다.',
                fields: [],
                action: 'NONE',
                context: {},
              },
              meta: META,
            }),
          });
          return;
        }
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ data: existing, meta: META }),
        });
        return;
      }

      if (method === 'PATCH') {
        if (!existing) {
          await route.fulfill({
            status: 404,
            contentType: 'application/json',
            body: JSON.stringify({
              error: { code: 'RESOURCE_NOT_FOUND', message: 'not found', fields: [] },
              meta: META,
            }),
          });
          return;
        }
        const payload = route.request().postDataJSON() as { title?: string; body?: string };
        const updated: MockQuestion = {
          ...existing,
          title: payload.title ?? existing.title,
          body: payload.body ?? existing.body,
          updated_at: '2026-12-14T01:10:00.000000Z',
        };
        questions.set(id, updated);
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ data: updated, meta: META }),
        });
        return;
      }

      if (method === 'DELETE') {
        questions.delete(id);
        await route.fulfill({ status: 204, body: '' });
      }
    });

    // 1. B01Q 탭 진입 -> 빈 상태 확인 -> 작성 화면(B01QW) 이동
    await page.goto('/ticketing/801?tab=qna');
    await expect(page.getByTestId('qna-empty-state')).toBeVisible();
    await page.getByTestId('qna-write-button').click();
    await expect(page).toHaveURL('/ticketing/801/questions/new');

    // 2. 질문 작성 -> B01QP 상세 이동
    await page.locator('input[name="title"]').fill('보관함도 함께 들어 있나요?');
    await page.locator('textarea[name="body"]').fill('기본 구성에 보관함이 포함되는지 궁금합니다.');
    await page.getByTestId('question-submit-button').click();
    await expect(page).toHaveURL('/ticketing/801/questions/1201');
    await expect(page.getByTestId('question-status-badge')).toHaveText('답변 대기');
    await expect(page.getByTestId('question-title')).toHaveText('보관함도 함께 들어 있나요?');

    // 3. 답변 대기 상태에서 질문 수정
    await page.getByTestId('question-edit-button').click();
    await page.locator('input[name="edit-title"]').fill('보관함 크기와 구성이 궁금합니다');
    await page.getByTestId('question-edit-save-button').click();
    await expect(page.getByTestId('question-title')).toHaveText('보관함 크기와 구성이 궁금합니다');

    // 4. 서버에 판매업체 답변 등록 반영 -> B01QA 전환(수정 버튼 제한, 답변 본문 표시)
    const current = questions.get('1201')!;
    questions.set('1201', {
      ...current,
      answer_status: 'ANSWERED',
      can_edit: false,
      can_delete: true,
      current_answer: {
        id: '1251',
        body: '보관함이 함께 포함되며 가로 30cm입니다.',
        created_at: '2026-12-14T02:00:00.000000Z',
        updated_at: '2026-12-14T02:00:00.000000Z',
      },
    });

    await page.reload();
    await expect(page.getByTestId('question-status-badge')).toHaveText('답변 완료');
    await expect(page.getByTestId('question-answer-body')).toContainText(
      '보관함이 함께 포함되며 가로 30cm입니다.',
    );
    await expect(page.getByTestId('question-edit-button')).toHaveCount(0);
    await expect(page.getByTestId('question-edit-restricted-notice')).toBeVisible();

    // 5. 삭제 확인 다이얼로그 -> 삭제 완료 -> B01Q 목록에서 원문 제거 확인
    await page.getByTestId('question-delete-button').click();
    await expect(page.getByText('문의를 삭제할까요?')).toBeVisible();
    await page.getByRole('button', { name: '삭제하기' }).click();

    await expect(page).toHaveURL('/ticketing/801?tab=qna&qnaNotice=deleted');
    await expect(page.getByTestId('qna-status-banner')).toContainText('문의를 삭제했어요.');
    await expect(page.getByTestId('qna-empty-state')).toBeVisible();

    // 6. 삭제된 질문 상세 재접근 시 404 차단 확인
    await page.goto('/ticketing/801/questions/1201');
    await expect(page.getByTestId('question-detail-not_found')).toBeVisible();
  });

  test('preserves draft on session expiry (401) and guides to my-questions on response loss', async ({
    page,
  }) => {
    let attempt = 0;

    await page.route('**/api/v1/sales/801', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: createSaleDetail('MEMBER'), meta: META }),
      });
    });

    await page.route('**/api/v1/sales/801/questions', async (route) => {
      attempt += 1;
      if (attempt === 1) {
        await route.fulfill({
          status: 401,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'TOKEN_EXPIRED',
              message: '로그인이 만료되었습니다.',
              fields: [],
              action: 'LOGIN',
              context: {},
            },
            meta: META,
          }),
        });
        return;
      }
      await route.abort('failed');
    });

    await page.route('**/api/v1/sales/801/my-questions*', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            items: [],
            page: 1,
            size: 20,
            has_next: false,
            counts: { all: 0, waiting: 0, answered: 0 },
          },
          meta: META,
        }),
      });
    });

    await page.goto('/ticketing/801/questions/new');
    await page.locator('input[name="title"]').fill('입력 보존 확인 제목');
    await page.locator('textarea[name="body"]').fill('세션 만료와 네트워크 실패 시 보존 확인');

    // 1차 시도: 401 만료 -> 입력값 유지 + 다시 로그인하기 안내
    await page.getByTestId('question-submit-button').click();
    await expect(page.getByTestId('question-submit-error')).toContainText('로그인이 만료');
    await expect(page.getByTestId('question-relogin-button')).toBeVisible();
    await expect(page.locator('input[name="title"]')).toHaveValue('입력 보존 확인 제목');

    // 새로고침(로그인 복귀 시뮬레이션) 후 draft 자동 복원
    await page.reload();
    await expect(page.getByTestId('question-draft-restored')).toBeVisible();
    await expect(page.locator('input[name="title"]')).toHaveValue('입력 보존 확인 제목');

    // 2차 시도: 네트워크 실패(응답 유실) -> 입력 유지 + 내 문의 목록 확인하기 버튼 이동
    await page.getByTestId('question-submit-button').click();
    await expect(page.getByTestId('question-submit-error')).toContainText(
      '내 문의 목록을 먼저 확인',
    );
    await expect(page.locator('input[name="title"]')).toHaveValue('입력 보존 확인 제목');

    await page.getByTestId('question-check-list-button').click();
    await expect(page).toHaveURL('/ticketing/801?tab=qna');
  });

  test('blocks guests from dummy Q&A rows and blocks access to other users questions', async ({
    page,
  }) => {
    let myQuestionsRequested = false;

    await page.route('**/api/v1/sales/801', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: createSaleDetail(null), meta: META }),
      });
    });

    await page.route('**/api/v1/sales/801/my-questions*', async (route) => {
      myQuestionsRequested = true;
      await route.fulfill({ status: 401, contentType: 'application/json', body: '{}' });
    });

    await page.route('**/api/v1/questions/9999', async (route) => {
      await route.fulfill({
        status: 404,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'RESOURCE_NOT_FOUND',
            message: '문의를 찾을 수 없습니다.',
            fields: [],
            action: 'NONE',
            context: {},
          },
          meta: META,
        }),
      });
    });

    // 비회원 B01QG 확인: my-questions 미호출, 더미 행 없음, 로그인 유도
    await page.goto('/ticketing/801?tab=qna');
    await expect(page.getByTestId('qna-guest-notice')).toBeVisible();
    await expect(page.getByTestId('qna-item')).toHaveCount(0);
    expect(myQuestionsRequested).toBe(false);

    await page.getByTestId('qna-login-button').click();
    await expect(page).toHaveURL('/login?redirect=%2Fticketing%2F801%3Ftab%3Dqna');

    // 타인 질문 ID 직접 접근 -> 404 차단
    await page.goto('/ticketing/801/questions/9999');
    await expect(page.getByTestId('question-detail-not_found')).toBeVisible();
    await expect(page.getByText('문의를 찾을 수 없어요')).toBeVisible();
  });
});
