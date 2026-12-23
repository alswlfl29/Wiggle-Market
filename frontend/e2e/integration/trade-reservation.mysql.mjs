// Opt-in real Chromium -> Vite proxy -> Spring HTTP -> MySQL check for issue #150.
// TradeReservationMySqlE2eIT owns fixtures and cleanup. Credentials arrive via stdin, never files/argv/logs.
import assert from 'node:assert/strict';
import console from 'node:console';
import process from 'node:process';
import { URL } from 'node:url';
import { chromium, expect } from '@playwright/test';
import { createServer } from 'vite';

let input = '';
for await (const chunk of process.stdin) input += chunk;
const fixture = JSON.parse(input);
const origin = 'http://127.0.0.1:5188';
let browser;
let server;
let passed = 0;
const runtimeErrors = [];
const requestPaths = [];

try {
  server = await createServer({
    server: {
      host: '127.0.0.1',
      port: 5188,
      strictPort: true,
      proxy: { '/api': `http://127.0.0.1:${fixture.port}` },
    },
    logLevel: 'error',
  });
  await server.listen();
  browser = await chromium.launch();

  async function session(identity) {
    const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
    if (identity) {
      await context.addCookies([
        { name: 'wm_auth', value: identity.auth, url: origin, httpOnly: true, sameSite: 'Lax' },
        { name: 'wm_csrf', value: identity.csrf, url: origin, httpOnly: false, sameSite: 'Lax' },
      ]);
    }
    const page = await context.newPage();
    page.on('pageerror', (error) => runtimeErrors.push(error.message));
    page.on('request', (request) => {
      const url = new URL(request.url());
      if (url.pathname.startsWith('/api/'))
        requestPaths.push(`${request.method()} ${url.pathname}`);
    });
    return { context, page, identity };
  }

  async function api(sess, method, path, body, expected = 200) {
    const response = await sess.context.request.fetch(`${origin}/api/v1${path}`, {
      method,
      headers: {
        Origin: origin,
        'Content-Type': 'application/json',
        ...(sess.identity ? { 'X-CSRF-Token': sess.identity.csrf } : {}),
      },
      ...(body !== undefined ? { data: body } : {}),
    });
    assert.equal(response.status(), expected, `${method} ${path}: unexpected HTTP status`);
    return expected === 204 ? null : response.json();
  }

  const author = await session(fixture.author);
  const buyerA = await session(fixture.buyerA);

  // 1. Author full lifecycle against real Spring Boot + MySQL:
  //    E02S -> D04 confirm -> D05 -> P03 cancel -> E02S re-confirm (with expected_latest_reservation_id)
  //    -> D05 -> P02 complete -> D06 -> E02SC post-complete messaging -> /trades/{id} COMPLETED badge
  await author.page.goto(`${origin}/messages/${fixture.lifecycleConvAId}`);
  await expect(author.page.getByTestId('e02s-confirm-button')).toBeVisible();
  await author.page.getByTestId('e02s-confirm-button').click();
  await expect(author.page).toHaveURL(`${origin}/messages/${fixture.lifecycleConvAId}/confirm`);

  const firstConfirmResPromise = author.page.waitForResponse(
    (r) =>
      new URL(r.url()).pathname === `/api/v1/trade-posts/${fixture.lifecyclePostId}/reservations` &&
      r.request().method() === 'POST',
  );
  await author.page.getByTestId('trade-confirm-submit-button').click();
  const firstConfirmRes = await firstConfirmResPromise;
  assert.equal(firstConfirmRes.status(), 201, 'First confirm must return 201');
  const firstConfirmBody = await firstConfirmRes.json();
  const firstReservationId = firstConfirmBody.data.reservation.id;
  await expect(author.page).toHaveURL(`${origin}/messages/${fixture.lifecycleConvAId}/reservation`);

  // Cancel via P03
  await author.page.getByTestId('d05-cancel-button').click();
  await expect(author.page).toHaveURL(
    `${origin}/messages/${fixture.lifecycleConvAId}/cancel-confirm`,
  );
  const cancelResPromise = author.page.waitForResponse(
    (r) =>
      new URL(r.url()).pathname === `/api/v1/trade-reservations/${firstReservationId}/cancel` &&
      r.request().method() === 'POST',
  );
  await author.page.getByTestId('p03-confirm-cancel-button').click();
  assert.equal((await cancelResPromise).status(), 200, 'Cancel must return 200');
  await expect(author.page).toHaveURL(`${origin}/messages/${fixture.lifecycleConvAId}`);
  await expect(author.page.getByTestId('trade-summary-status-badge')).toHaveText('거래 가능');
  await expect(
    author.page.locator('[data-testid="system-message"][data-system-event="CANCELLED"]'),
  ).toContainText('예약 취소');

  // Re-confirm via D04 -> verifies real expected_latest_reservation_id === firstReservationId
  await author.page.getByTestId('e02s-confirm-button').click();
  await expect(author.page).toHaveURL(`${origin}/messages/${fixture.lifecycleConvAId}/confirm`);
  const secondConfirmReqPromise = author.page.waitForRequest(
    (req) =>
      new URL(req.url()).pathname ===
        `/api/v1/trade-posts/${fixture.lifecyclePostId}/reservations` && req.method() === 'POST',
  );
  const secondConfirmResPromise = author.page.waitForResponse(
    (r) =>
      new URL(r.url()).pathname === `/api/v1/trade-posts/${fixture.lifecyclePostId}/reservations` &&
      r.request().method() === 'POST',
  );
  await author.page.getByTestId('trade-confirm-submit-button').click();
  const secondConfirmReq = await secondConfirmReqPromise;
  assert.deepEqual(secondConfirmReq.postDataJSON(), {
    conversation_id: fixture.lifecycleConvAId,
    expected_latest_reservation_id: firstReservationId,
  });
  const secondConfirmRes = await secondConfirmResPromise;
  assert.equal(secondConfirmRes.status(), 201, 'Re-confirm must return 201');
  const secondReservationId = (await secondConfirmRes.json()).data.reservation.id;
  assert.notEqual(secondReservationId, firstReservationId, 'Re-confirm must create a new row');
  await expect(author.page).toHaveURL(`${origin}/messages/${fixture.lifecycleConvAId}/reservation`);

  // Complete via P02 -> D06
  await author.page.getByTestId('d05-complete-button').click();
  await expect(author.page).toHaveURL(
    `${origin}/messages/${fixture.lifecycleConvAId}/complete-confirm`,
  );
  const completeResPromise = author.page.waitForResponse(
    (r) =>
      new URL(r.url()).pathname === `/api/v1/trade-reservations/${secondReservationId}/complete` &&
      r.request().method() === 'POST',
  );
  await author.page.getByTestId('p02-confirm-complete-button').click();
  assert.equal((await completeResPromise).status(), 200, 'Complete must return 200');
  await expect(author.page).toHaveURL(`${origin}/messages/${fixture.lifecycleConvAId}/complete`);
  await expect(author.page.getByTestId('d06-complete-summary')).toContainText(
    `${fixture.buyerANickname}님과 거래를 완료했어요.`,
  );

  // D06 -> E02SC conversation kept open + post-complete message send + /trades/{id} COMPLETED badge
  await author.page.getByTestId('d06-view-conversation-button').click();
  await expect(author.page).toHaveURL(`${origin}/messages/${fixture.lifecycleConvAId}`);
  await expect(author.page.getByTestId('e02sc-completed-banner')).toContainText(
    '거래가 완료됐어요',
  );

  const inputBox = author.page.getByLabel('쪽지 내용');
  await expect(inputBox).toBeEnabled();
  await inputBox.fill('실제 DB 완료 후 감사 인사드려요!');
  const sendMsgPromise = author.page.waitForResponse(
    (r) =>
      new URL(r.url()).pathname === `/api/v1/conversations/${fixture.lifecycleConvAId}/messages` &&
      r.request().method() === 'POST',
  );
  await author.page.getByTestId('message-send-button').click();
  assert.equal((await sendMsgPromise).status(), 201, 'Post-complete message send must return 201');
  await expect(author.page.getByTestId('message-user-bubble').last()).toContainText(
    '실제 DB 완료 후 감사 인사드려요!',
  );

  await author.page.getByTestId('message-open-post-detail').click();
  await expect(author.page).toHaveURL(`${origin}/trades/${fixture.lifecyclePostId}`);
  await expect(author.page.getByTestId('trade-status-badge')).toHaveText('거래 완료');
  passed++;

  // 2. Buyer blocking in conversation and on direct routes + real 404 from author-only API
  await buyerA.page.goto(`${origin}/messages/${fixture.conflictConvAId}`);
  await expect(buyerA.page.getByTestId('buyer-action-notice')).toBeVisible();
  await expect(buyerA.page.getByTestId('e02s-confirm-button')).toHaveCount(0);
  await buyerA.page.getByTestId('buyer-request-message-button').click();
  await expect(buyerA.page.getByLabel('쪽지 내용')).toBeFocused();

  await buyerA.page.goto(`${origin}/messages/${fixture.conflictConvAId}/confirm`);
  await expect(buyerA.page.getByTestId('trade-confirm-buyer-blocked')).toBeVisible();
  await expect(buyerA.page.getByTestId('trade-confirm-submit-button')).toHaveCount(0);

  await api(
    buyerA,
    'POST',
    `/trade-posts/${fixture.conflictPostId}/reservations`,
    { conversation_id: fixture.conflictConvAId, expected_latest_reservation_id: null },
    404,
  );
  passed++;

  // 3. Real 409 ALREADY_RESERVED and 409 RESERVATION_ALREADY_COMPLETED conflicts without reverting state
  await author.page.goto(`${origin}/messages/${fixture.conflictConvBId}/confirm`);
  await expect(author.page.getByTestId('trade-confirm-submit-button')).toBeVisible();

  // Concurrently confirm buyerA on the same post via real API
  const concurrentConfirm = await api(
    author,
    'POST',
    `/trade-posts/${fixture.conflictPostId}/reservations`,
    { conversation_id: fixture.conflictConvAId, expected_latest_reservation_id: null },
    201,
  );
  const conflictResId = concurrentConfirm.data.reservation.id;

  const conflict409Promise = author.page.waitForResponse(
    (r) =>
      new URL(r.url()).pathname === `/api/v1/trade-posts/${fixture.conflictPostId}/reservations` &&
      r.request().method() === 'POST',
  );
  await author.page.getByTestId('trade-confirm-submit-button').click();
  assert.equal((await conflict409Promise).status(), 409, 'Concurrent confirm must return 409');
  await expect(author.page.getByTestId('trade-confirm-state-blocked')).toContainText(
    '이미 다른 구매자와 예약 중이에요',
  );

  // Now open P03 cancel-confirm for convA, then complete behind the scenes -> 409 RESERVATION_ALREADY_COMPLETED
  await author.page.goto(`${origin}/messages/${fixture.conflictConvAId}/cancel-confirm`);
  await expect(author.page.getByTestId('p03-confirm-cancel-button')).toBeVisible();

  await api(author, 'POST', `/trade-reservations/${conflictResId}/complete`, undefined, 200);

  const cancel409Promise = author.page.waitForResponse(
    (r) =>
      new URL(r.url()).pathname === `/api/v1/trade-reservations/${conflictResId}/cancel` &&
      r.request().method() === 'POST',
  );
  await author.page.getByTestId('p03-confirm-cancel-button').click();
  assert.equal((await cancel409Promise).status(), 409, 'Cancel after complete must return 409');
  await expect(author.page.getByTestId('p03-state-blocked')).toContainText('이미 완료된 거래예요');

  await author.page.getByTestId('p03-return-chat').click();
  await expect(author.page).toHaveURL(`${origin}/messages/${fixture.conflictConvAId}`);
  await expect(author.page.getByTestId('trade-summary-status-badge')).toHaveText('거래 완료');
  await expect(author.page.getByTestId('e02sc-completed-banner')).toBeVisible();
  passed++;

  assert.equal(runtimeErrors.length, 0, `Browser runtime errors: ${runtimeErrors.join('; ')}`);
  assert(
    requestPaths.includes(`POST /api/v1/trade-posts/${fixture.lifecyclePostId}/reservations`),
    'Expected real TRADE-08 POST',
  );
  assert(
    requestPaths.includes(`POST /api/v1/trade-reservations/${firstReservationId}/cancel`),
    'Expected real TRADE-09 POST',
  );
  assert(
    requestPaths.includes(`POST /api/v1/trade-reservations/${secondReservationId}/complete`),
    'Expected real TRADE-10 POST',
  );
  console.log(
    `TRADE150_REAL_HTTP_BROWSER: ${passed} scenarios passed; API mocks=0; browser errors=0`,
  );
} catch (error) {
  console.error(`TRADE150_REAL_HTTP_BROWSER failed after ${passed} scenarios: ${error.message}`);
  process.exitCode = 1;
} finally {
  await browser?.close();
  await server?.close();
}
