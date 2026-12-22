// Opt-in real Chromium -> Vite proxy -> Spring HTTP -> MySQL check.
// QuestionMySqlIT owns fixtures and cleanup. Credentials arrive via stdin, never files/argv/logs.
/* global window */
import assert from 'node:assert/strict';
import process from 'node:process';
import console from 'node:console';
import { URL } from 'node:url';
import { chromium, expect } from '@playwright/test';
import { createServer } from 'vite';

let input = '';
for await (const chunk of process.stdin) input += chunk;
const fixture = JSON.parse(input);
const origin = 'http://127.0.0.1:5186';
let browser;
let server;
let passed = 0;
const pages = [];
const runtimeErrors = [];
const requestPaths = [];
try {
  server = await createServer({
    server: {
      host: '127.0.0.1',
      port: 5186,
      strictPort: true,
      proxy: { '/api': `http://127.0.0.1:${fixture.port}` },
    },
    logLevel: 'error',
  });
  await server.listen();
  browser = await chromium.launch();
  async function session(identity) {
    const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
    if (identity)
      await context.addCookies([
        { name: 'wm_auth', value: identity.auth, url: origin, httpOnly: true, sameSite: 'Lax' },
        { name: 'wm_csrf', value: identity.csrf, url: origin, httpOnly: false, sameSite: 'Lax' },
      ]);
    const page = await context.newPage();
    page.on('pageerror', (error) => runtimeErrors.push(error.message));
    page.on('request', (request) => {
      const url = new URL(request.url());
      if (url.pathname.startsWith('/api/')) requestPaths.push(url.pathname);
    });
    pages.push(page);
    return { context, page, identity };
  }
  async function api(session, method, path, body, expected = 200, withCsrf = true) {
    const response = await session.context.request.fetch(`${origin}/api/v1${path}`, {
      method,
      data: body,
      headers: {
        Origin: origin,
        ...(withCsrf && session.identity ? { 'X-CSRF-Token': session.identity.csrf } : {}),
      },
    });
    assert.equal(response.status(), expected, `${method} ${path}: unexpected HTTP status`);
    return expected === 204 ? null : response.json();
  }
  const seller = await session(fixture.seller);
  const buyer = await session(fixture.buyer);
  const other = await session(fixture.otherSeller);
  const anonymous = await session(null);
  const saleId = fixture.saleId;
  const salePath = `/seller/sales/${saleId}`;
  const createQuestion = async (title) =>
    (
      await api(
        buyer,
        'POST',
        `/sales/${saleId}/questions`,
        { title, body: 'QA146 테스트 문의 내용' },
        201,
      )
    ).data;
  const waiting = await createQuestion('QA146 lifecycle');
  const conflict = await createQuestion('QA146 duplicate');
  const erased = await createQuestion('QA146 deletion');
  const editRace = await createQuestion('QA146 edit race');
  const listPath = `${salePath}/questions`;
  const detailPath = (id) => `${listPath}/${id}`;
  const answerPath = (id) => `/seller/questions/${id}/answers`;
  const postAnswer = async (id, body = 'QA146 API 답변') =>
    (await api(seller, 'POST', answerPath(id), { body }, 201)).data.current_answer;
  async function submit(page, label, responsePath, status) {
    const response = page.waitForResponse(
      (r) =>
        new URL(r.url()).pathname === `/api/v1${responsePath}` && r.request().method() !== 'GET',
    );
    await page.getByRole('button', { name: label, exact: true }).click();
    assert.equal((await response).status(), status, `${label}: unexpected status`);
  }
  // 1. Actual cookies + CSRF, title/body search, status counts and browser mutation lifecycle.
  await seller.page.goto(`${origin}${listPath}`);
  await expect(seller.page.locator('[data-question-id]')).toHaveCount(4);
  await seller.page.getByRole('searchbox').fill('QA146 lifecycle');
  await seller.page.getByRole('searchbox').press('Enter');
  await seller.page.locator('[data-status="WAITING"]').click();
  await expect(seller.page.locator('[data-question-id]')).toHaveCount(1);
  await seller.page.locator(`[data-question-id="${waiting.id}"] button`).click();
  await expect(seller.page.getByLabel('업체 답변')).toBeVisible();
  await seller.page.getByLabel('업체 답변').fill('QA146 브라우저 등록 답변');
  await submit(seller.page, '답변 등록', answerPath(waiting.id), 201);
  await expect(seller.page.getByRole('region', { name: '현재 업체 답변' })).toContainText(
    'QA146 브라우저 등록 답변',
  );
  const saved = (await api(seller, 'GET', detailPath(waiting.id))).data;
  assert.equal(saved.current_answer.body, 'QA146 브라우저 등록 답변');
  assert.equal(saved.updated_at, waiting.updated_at);
  const oldId = saved.current_answer.id;
  await seller.page.getByRole('button', { name: '내 답변 수정', exact: true }).click();
  const longAnswer = '답'.repeat(2000);
  await seller.page.getByLabel('업체 답변').fill(longAnswer);
  await submit(seller.page, '내 답변 수정 저장', `/seller/answers/${oldId}`, 200);
  await expect(seller.page.getByRole('region', { name: '현재 업체 답변' })).toContainText(
    longAnswer,
  );
  await seller.page.getByRole('button', { name: '내 답변 삭제', exact: true }).click();
  await seller.page.getByRole('button', { name: '취소', exact: true }).click();
  assert.equal((await api(seller, 'GET', detailPath(waiting.id))).data.current_answer.id, oldId);
  await seller.page.getByRole('button', { name: '내 답변 삭제', exact: true }).click();
  await submit(seller.page, '삭제하기', `/seller/answers/${oldId}`, 204);
  await expect(seller.page.getByLabel('업체 답변')).toBeEmpty();
  const afterDelete = (await api(seller, 'GET', detailPath(waiting.id))).data;
  assert.equal(afterDelete.answer_status, 'WAITING');
  assert.equal(afterDelete.current_answer, null);
  await seller.page.getByLabel('업체 답변').fill('QA146 브라우저 재답변');
  await submit(seller.page, '답변 등록', answerPath(waiting.id), 201);
  await expect(seller.page.getByRole('region', { name: '현재 업체 답변' })).toContainText(
    'QA146 브라우저 재답변',
  );
  const reanswer = (await api(seller, 'GET', detailPath(waiting.id))).data;
  assert.notEqual(reanswer.current_answer.id, oldId);
  await api(seller, 'DELETE', `/seller/answers/${oldId}`, undefined, 204);
  assert.equal(
    (await api(seller, 'GET', detailPath(waiting.id))).data.current_answer.id,
    reanswer.current_answer.id,
  );
  await seller.page.getByRole('button', { name: '이 상품의 Q&A 목록', exact: true }).click();
  await expect(seller.page).toHaveURL(/answer_status=WAITING/);
  await expect(seller.page.getByText('조건에 맞는 문의가 없어요', { exact: true })).toBeVisible();
  await seller.page.locator('[data-status="ANSWERED"]').click();
  await expect(seller.page.locator('[data-question-id]')).toHaveCount(1);
  passed++;
  // 2. Another real request answers while the browser still holds WAITING.
  await seller.page.goto(`${origin}${detailPath(conflict.id)}`);
  await seller.page.getByLabel('업체 답변').fill('QA146 보존할 작성중 답변');
  const current = await postAnswer(conflict.id, 'QA146 다른 창 답변');
  await submit(seller.page, '답변 등록', answerPath(conflict.id), 409);
  await expect(seller.page.getByRole('region', { name: '현재 업체 답변' })).toContainText(
    'QA146 다른 창 답변',
  );
  await expect(seller.page.getByLabel('저장하지 못한 답변')).toHaveValue(
    'QA146 보존할 작성중 답변',
  );
  await seller.page.getByRole('button', { name: '내 답변 수정', exact: true }).click();
  await expect(seller.page.getByLabel('업체 답변')).toHaveValue('QA146 보존할 작성중 답변');
  await submit(seller.page, '내 답변 수정 저장', `/seller/answers/${current.id}`, 200);
  await expect(seller.page.getByRole('region', { name: '현재 업체 답변' })).toContainText(
    'QA146 보존할 작성중 답변',
  );
  passed++;
  // 3. Real question deletion between read and submit must hide all originals.
  await seller.page.goto(`${origin}${detailPath(erased.id)}`);
  await seller.page.getByLabel('업체 답변').fill('QA146 삭제 경합 답변');
  await api(buyer, 'DELETE', `/questions/${erased.id}`, undefined, 204);
  await submit(seller.page, '답변 등록', answerPath(erased.id), 409);
  await expect(seller.page.getByText('삭제된 문의예요', { exact: true })).toBeVisible();
  await expect(seller.page.getByText('QA146 테스트 문의 내용', { exact: true })).toHaveCount(0);
  const deleted = (await api(seller, 'GET', detailPath(erased.id))).data;
  assert.deepEqual(Object.keys(deleted).sort(), ['author_id', 'created_at', 'deleted_at', 'id']);
  passed++;
  // 4. Real current answer deletion while editing; preserve draft and reanswer.
  const editing = await postAnswer(editRace.id);
  await seller.page.goto(`${origin}${detailPath(editRace.id)}`);
  await seller.page.getByRole('button', { name: '내 답변 수정', exact: true }).click();
  await seller.page.getByLabel('업체 답변').fill('QA146 경합 후 재답변');
  await api(seller, 'DELETE', `/seller/answers/${editing.id}`, undefined, 204);
  await submit(seller.page, '내 답변 수정 저장', `/seller/answers/${editing.id}`, 409);
  await expect(seller.page.getByLabel('업체 답변')).toHaveValue('QA146 경합 후 재답변');
  await submit(seller.page, '답변 등록', answerPath(editRace.id), 201);
  await expect(seller.page.getByRole('region', { name: '현재 업체 답변' })).toContainText(
    'QA146 경합 후 재답변',
  );
  passed++;
  // 5. Authentication, role, cross-seller ownership and CSRF are enforced by the real server.
  await api(anonymous, 'GET', detailPath(waiting.id), undefined, 401);
  await api(buyer, 'GET', detailPath(waiting.id), undefined, 403);
  await api(other, 'GET', detailPath(waiting.id), undefined, 404);
  await api(other, 'POST', answerPath(waiting.id), { body: 'QA146 거부되어야 함' }, 404);
  await api(
    seller,
    'PATCH',
    `/seller/answers/${reanswer.current_answer.id}`,
    { body: 'QA146 거부되어야 함' },
    403,
    false,
  );
  await other.page.goto(`${origin}${detailPath(waiting.id)}`);
  await expect(other.page.getByText('판매글을 확인할 수 없어요', { exact: true })).toBeVisible();
  await expect(other.page.getByText('QA146 테스트 문의 내용', { exact: true })).toHaveCount(0);
  passed++;
  // 6. Real pagination and browser restoration, including unsubmitted search and scroll.
  for (let i = 0; i < 21; i++) await createQuestion(`QA146 paging ${String(i).padStart(2, '0')}`);
  await seller.page.goto(`${origin}${listPath}?q=QA146%20paging&answer_status=WAITING`);
  await expect(seller.page.locator('[data-question-id]')).toHaveCount(20);
  await seller.page.getByRole('button', { name: '더 보기', exact: true }).click();
  await expect(seller.page.locator('[data-question-id]')).toHaveCount(21);
  await seller.page.getByRole('searchbox').fill('QA146 미제출 검색');
  const last = seller.page.locator('[data-question-id] button').last();
  await last.scrollIntoViewIfNeeded();
  const scroll = await seller.page.evaluate(() => window.scrollY);
  await last.click();
  await expect(seller.page.getByLabel('업체 답변')).toBeVisible();
  await seller.page.getByRole('button', { name: '이 상품의 Q&A 목록', exact: true }).click();
  await expect(seller.page.locator('[data-question-id]')).toHaveCount(21);
  await expect(seller.page.getByRole('searchbox')).toHaveValue('QA146 미제출 검색');
  await expect.poll(() => seller.page.evaluate(() => window.scrollY)).toBeGreaterThan(scroll - 60);
  passed++;
  assert.equal(runtimeErrors.length, 0, 'No browser runtime errors');
  assert(requestPaths.some((p) => p === `/api/v1${listPath}`));
  console.log(`QA146_REAL_HTTP_BROWSER: ${passed} scenarios passed; API mocks=0; browser errors=0`);
} catch (error) {
  // Print only the failure message, without credentials or request headers.
  console.error(`QA146_REAL_HTTP_BROWSER failed after ${passed} scenarios: ${error.message}`);
  process.exitCode = 1;
} finally {
  await browser?.close();
  await server?.close();
}
