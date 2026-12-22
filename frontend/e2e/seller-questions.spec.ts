import { expect, test, type Page } from '@playwright/test';
const META = { request_id: 'req-146', server_time: '2026-12-22T01:00:00Z' };
const sale = (id = '801') => ({
  id,
  title: '아기 블록 기본 세트',
  product_id: '601',
  category_id: '11',
  seller: { id: '20', display_name: '시연 업체' },
  representative_image: null,
  unit_price: 24000,
  delivery_fee: 3000,
  starts_at: '2026-12-23T00:00:00Z',
  ends_at: '2026-12-24T00:00:00Z',
  display_status: 'ON_SALE',
  remaining_quantity: 4,
});
const stamp = '2026-12-22T01:00:00Z';
const question = (id: string) => ({
  id,
  sale_id: '801',
  author: { id: '7', nickname: '시연 질문자' },
  title: `구성품 문의 ${id}`,
  body: '보관함도 포함인가요?',
  created_at: stamp,
  updated_at: stamp,
  can_edit: false,
  can_delete: false,
});
async function mock(page: Page) {
  const state = {
    answer: null as null | { id: string; body: string; created_at: string; updated_at: string },
    deleted: false,
    failure: '',
    nextId: 21,
    writes: [] as string[],
    queries: [] as URLSearchParams[],
    deny: 0,
  };
  await page.route('**/api/v1/seller/**', async (route) => {
    const url = new URL(route.request().url());
    const path = url.pathname;
    const method = route.request().method();
    const respond = (data: unknown) => route.fulfill({ json: { data, meta: META } });
    const fail = (status: number, code: string) =>
      route.fulfill({
        status,
        json: { error: { code, message: '요청 실패', fields: [] }, meta: META },
      });
    if (method !== 'GET') {
      state.writes.push(path);
      if (state.failure) {
        const code = state.failure;
        state.failure = '';
        if (code === 'QUESTION_DELETED') state.deleted = true;
        if (code === 'ANSWER_EXISTS')
          state.answer = {
            id: '30',
            body: '다른 창에서 등록한 답변',
            created_at: stamp,
            updated_at: stamp,
          };
        return fail(code === 'NETWORK' ? 503 : code === 'UNAUTHENTICATED' ? 401 : 409, code);
      }
      if (method === 'DELETE') {
        state.answer = null;
        return route.fulfill({ status: 204 });
      }
      const body = route.request().postDataJSON().body;
      state.answer = {
        id: method === 'POST' ? String(state.nextId++) : state.answer!.id,
        body,
        created_at: stamp,
        updated_at: stamp,
      };
      return respond(
        method === 'POST'
          ? { question_id: '1', current_answer: state.answer, answer_status: 'ANSWERED' }
          : { ...state.answer, question_id: '1' },
      );
    }
    const match = path.match(/\/sales\/(\d+)\/questions(?:\/(\d+))?$/);
    if (!match) return route.fallback();
    const [, saleId, questionId] = match;
    if (state.deny)
      return fail(state.deny, state.deny === 401 ? 'UNAUTHENTICATED' : 'RESOURCE_NOT_FOUND');
    if (saleId === '999' || questionId === '999') return fail(404, 'RESOURCE_NOT_FOUND');
    if (questionId)
      return respond(
        state.deleted
          ? { id: questionId, author_id: '7', created_at: stamp, deleted_at: stamp }
          : {
              ...question(questionId),
              current_answer: state.answer,
              answer_status: state.answer ? 'ANSWERED' : 'WAITING',
            },
      );
    state.queries.push(url.searchParams);
    const pageNo = Number(url.searchParams.get('page'));
    const status = url.searchParams.get('answer_status');
    const empty =
      saleId === '802' ||
      url.searchParams.get('q') === '없음' ||
      state.deleted ||
      (status === 'ANSWERED' && !state.answer) ||
      (status === 'WAITING' && state.answer);
    const items = empty
      ? []
      : Array.from({ length: 12 }, (_, i) => ({
          ...question(String((pageNo - 1) * 12 + i + 1)),
          current_answer: state.answer,
          answer_status: state.answer ? 'ANSWERED' : 'WAITING',
        }));
    return respond({
      items,
      page: pageNo,
      size: 20,
      has_next: !empty && pageNo === 1,
      sale: sale(saleId),
      counts: {
        all: empty ? 0 : 24,
        waiting: state.answer ? 0 : 24,
        answered: state.answer ? 24 : 0,
      },
    });
  });
  return state;
}
const detail = '/seller/sales/801/questions/1';
test('wait → create → edit → confirm delete → reanswer uses a new answer', async ({ page }) => {
  const state = await mock(page);
  await page.goto(detail);
  await page.getByLabel('업체 답변').fill('보관함 포함입니다.');
  await page.getByRole('button', { name: '답변 등록', exact: true }).click();
  await expect(page.getByRole('region', { name: '현재 업체 답변' })).toContainText(
    '보관함 포함입니다.',
  );
  await page.getByRole('button', { name: '내 답변 수정', exact: true }).click();
  await page.getByLabel('업체 답변').fill('블록 30개와 보관함입니다.');
  await page.getByRole('button', { name: '내 답변 수정 저장' }).click();
  await expect(page.getByRole('region', { name: '현재 업체 답변' })).toContainText(
    '블록 30개와 보관함입니다.',
  );
  await page.getByRole('button', { name: '내 답변 삭제' }).click();
  await page.getByRole('button', { name: '취소', exact: true }).click();
  expect(state.writes.filter((p) => p.endsWith('/21'))).toHaveLength(1);
  await page.getByRole('button', { name: '내 답변 삭제' }).click();
  await page.getByRole('button', { name: '삭제하기', exact: true }).click();
  await expect(page.getByLabel('업체 답변')).toBeEmpty();
  await page.getByLabel('업체 답변').fill('재답변입니다.');
  await page.getByRole('button', { name: '답변 등록', exact: true }).click();
  await expect.poll(() => state.answer?.id).toBe('22');
  await expect(page.getByRole('region', { name: '현재 업체 답변' })).toContainText('재답변입니다.');
});
test('failed writes retain input, duplicate answer refreshes current state', async ({ page }) => {
  const state = await mock(page);
  await page.goto(detail);
  await page.getByLabel('업체 답변').fill('입력 유지 답변');
  state.failure = 'NETWORK';
  await page.getByRole('button', { name: '답변 등록', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('입력 내용은 유지');
  await expect(page.getByLabel('업체 답변')).toHaveValue('입력 유지 답변');
  state.failure = 'ANSWER_EXISTS';
  await page.getByRole('button', { name: '답변 등록', exact: true }).click();
  await expect(page.getByRole('region', { name: '현재 업체 답변' })).toContainText(
    '다른 창에서 등록한 답변',
  );
  await expect(page.getByLabel('저장하지 못한 답변')).toHaveValue('입력 유지 답변');
});
test('question deletion race immediately hides question and answer originals', async ({ page }) => {
  const state = await mock(page);
  await page.goto(detail);
  await page.getByLabel('업체 답변').fill('작성중');
  state.failure = 'QUESTION_DELETED';
  await page.getByRole('button', { name: '답변 등록', exact: true }).click();
  await expect(page.getByText('삭제된 문의예요', { exact: true })).toBeVisible();
  await expect(page.getByText('보관함도 포함인가요?', { exact: true })).toHaveCount(0);
  await expect(page.getByRole('textbox')).toHaveCount(0);
});
test('filters, loaded pages, draft search and scroll survive question detail return', async ({
  page,
}) => {
  const state = await mock(page);
  await page.goto('/seller/sales/801/questions?return_to=%2Fseller%2Fquestions%3Fq%3D블록');
  await page.getByRole('searchbox').fill('구성품');
  await page.getByRole('searchbox').press('Enter');
  await page.locator('[data-status="WAITING"]').click();
  await expect(page.locator('[data-question-id]')).toHaveCount(12);
  await page.getByRole('button', { name: '더 보기' }).click();
  await expect(page.locator('[data-question-id]')).toHaveCount(24);
  await page.getByRole('searchbox').fill('미제출 검색어');
  await page.locator('[data-question-id="20"] button').click();
  await expect(page.getByRole('heading', { name: '구성품 문의 20' })).toBeVisible();
  await page.getByRole('button', { name: '이 상품의 Q&A 목록' }).click();
  await expect(page.locator('[data-question-id]')).toHaveCount(24);
  await expect(page.getByRole('searchbox')).toHaveValue('미제출 검색어');
  await expect(page).toHaveURL(/answer_status=WAITING/);
  await expect.poll(() => page.evaluate(() => window.scrollY)).toBeGreaterThan(0);
  expect(
    state.queries.some(
      (q) =>
        q.get('q') === '구성품' && q.get('answer_status') === 'WAITING' && q.get('page') === '2',
    ),
  ).toBe(true);
  expect(state.queries.every((q) => !q.has('seller_id'))).toBe(true);
});
test('empty, missing and forbidden questions do not expose private originals', async ({ page }) => {
  const state = await mock(page);
  await page.goto('/seller/sales/802/questions');
  await expect(page.getByText('판매글 번호 802', { exact: true })).toBeVisible();
  await expect(page.getByText('아직 문의가 없어요', { exact: true })).toBeVisible();
  await page.goto('/seller/sales/801/questions/999');
  await expect(page.getByText('판매글을 확인할 수 없어요', { exact: true })).toBeVisible();
  await expect(page.getByText('보관함도 포함인가요?', { exact: true })).toHaveCount(0);
  state.deny = 403;
  await page.goto(detail);
  await expect(page.getByText('업체 관리 권한이 없어요', { exact: true })).toBeVisible();
  await expect(page.getByRole('textbox')).toHaveCount(0);
  state.deny = 401;
  await page.goto(detail);
  await expect(page.getByText('업체 로그인이 필요해요', { exact: true })).toBeVisible();
});

test('2000-character boundary and authentication failure retain the entered answer', async ({
  page,
}) => {
  const state = await mock(page);
  await page.goto(detail);
  await page.getByLabel('업체 답변').fill('   ');
  await page.getByRole('button', { name: '답변 등록', exact: true }).click();
  await expect(page.getByText('답변은 1~2000자로 입력해 주세요.', { exact: true })).toBeVisible();
  expect(state.writes).toHaveLength(0);
  const body = '답'.repeat(2000);
  await page.getByLabel('업체 답변').fill(body);
  state.failure = 'UNAUTHENTICATED';
  await page.getByRole('button', { name: '답변 등록', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('로그인이 만료');
  await expect(page.getByLabel('업체 답변')).toHaveValue(body);
  await page.getByRole('button', { name: '답변 등록', exact: true }).click();
  await expect.poll(() => state.answer?.body.length).toBe(2000);
});

test('editing a concurrently deleted answer refreshes to waiting and retains draft for reanswer', async ({
  page,
}) => {
  const state = await mock(page);
  state.answer = { id: '21', body: '기존 답변', created_at: stamp, updated_at: stamp };
  await page.goto(detail);
  await page.getByRole('button', { name: '내 답변 수정', exact: true }).click();
  await page.getByLabel('업체 답변').fill('수정 중 답변');
  state.answer = null;
  state.failure = 'STATE_CONFLICT';
  await page.getByRole('button', { name: '내 답변 수정 저장' }).click();
  await expect(page.getByLabel('업체 답변')).toHaveValue('수정 중 답변');
  await expect(page.getByText('기존 답변', { exact: true })).toHaveCount(0);
  await page.getByRole('button', { name: '답변 등록', exact: true }).click();
  await expect(page.getByRole('region', { name: '현재 업체 답변' })).toContainText('수정 중 답변');
});

test('320px Q&A list and detail stay within viewport', async ({ page }, testInfo) => {
  await mock(page);
  await page.setViewportSize({ width: 320, height: 740 });
  await page.goto('/seller/sales/801/questions');
  await expect(page.locator('[data-question-id]')).toHaveCount(12);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.screenshot({ path: testInfo.outputPath('seller-questions-320.png') });
  await page.locator('[data-question-id="1"] button').click();
  await expect(page.getByLabel('업체 답변')).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.screenshot({ path: testInfo.outputPath('seller-answer-320.png'), fullPage: true });
});
