// Opt-in real Chromium -> Vite proxy -> Spring HTTP -> MySQL check for issue #121.
// MyPageMySqlE2eIT owns fixtures and cleanup. Credentials arrive via stdin, never files/argv/logs.
import assert from 'node:assert/strict';
import console from 'node:console';
import process from 'node:process';
import { URL } from 'node:url';
import { chromium, expect } from '@playwright/test';
import { createServer } from 'vite';

let input = '';
for await (const chunk of process.stdin) input += chunk;
const fixture = JSON.parse(input);
const origin = 'http://127.0.0.1:5187';
let browser;
let server;
let passed = 0;
const runtimeErrors = [];
const requestPaths = [];

try {
  server = await createServer({
    server: {
      host: '127.0.0.1',
      port: 5187,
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
      if (url.pathname.startsWith('/api/')) requestPaths.push(url.pathname);
    });
    return { context, page, identity };
  }

  async function api(sess, method, path, expected = 200, withCsrf = true) {
    const response = await sess.context.request.fetch(`${origin}/api/v1${path}`, {
      method,
      headers: {
        Origin: origin,
        ...(withCsrf && sess.identity ? { 'X-CSRF-Token': sess.identity.csrf } : {}),
      },
    });
    assert.equal(response.status(), expected, `${method} ${path}: unexpected HTTP status`);
    return expected === 204 ? null : response.json();
  }

  const author = await session(fixture.author);
  const partnerB = await session(fixture.partnerB);
  const seller = await session(fixture.seller);
  const admin = await session(fixture.admin);
  const logoutMember = await session(fixture.author);
  const anonymous = await session(null);

  // 1. Role-based /my menus and profile display against real GET /api/v1/me.
  await author.page.goto(`${origin}/my`);
  await expect(author.page.getByTestId('mypage-nickname')).toHaveText(fixture.authorNickname);
  await expect(author.page.getByTestId('mypage-role-badge')).toHaveText('일반 회원');
  await expect(author.page.getByTestId('mypage-subtitle')).toHaveText('테스트구');
  await expect(author.page.locator('a[data-testid^="mypage-menu-"]')).toHaveCount(6);
  await expect(author.page.getByTestId('mypage-menu-seller-products')).toHaveCount(0);
  await expect(author.page.getByTestId('mypage-menu-admin-reports')).toHaveCount(0);

  await seller.page.goto(`${origin}/my`);
  await expect(seller.page.getByTestId('mypage-role-badge')).toHaveText('판매업체');
  await expect(seller.page.locator('a[data-testid^="mypage-menu-"]')).toHaveCount(5);
  await expect(seller.page.getByTestId('mypage-menu-member-posts')).toHaveCount(0);
  await expect(seller.page.getByTestId('mypage-menu-member-trades')).toHaveCount(0);

  await admin.page.goto(`${origin}/my`);
  await expect(admin.page.getByTestId('mypage-role-badge')).toHaveText('관리자');
  await expect(admin.page.getByTestId('mypage-subtitle')).toHaveText('관리자 조회 전용 계정');
  await expect(admin.page.locator('a[data-testid^="mypage-menu-"]')).toHaveCount(2);
  await expect(admin.page.getByTestId('mypage-menu-member-posts')).toHaveCount(0);
  await expect(admin.page.getByTestId('mypage-menu-seller-products')).toHaveCount(0);

  await anonymous.page.goto(`${origin}/my`);
  await expect(anonymous.page).toHaveURL(`${origin}/my`);
  await expect(anonymous.page.getByTestId('mypage-unauthenticated')).toBeVisible();
  await expect(anonymous.page.getByTestId('mypage-menu-list')).toHaveCount(0);
  passed++;

  // 2. Real TRADE-06 (/my/posts): undeleted posts only, filter, detail navigation, and goBack restore.
  await author.page.getByTestId('mypage-menu-member-posts').click();
  await expect(author.page).toHaveURL(`${origin}/my/posts`);
  await expect(author.page.getByTestId('my-post-card')).toHaveCount(2);
  await expect(author.page.getByTestId('my-posts-list')).not.toContainText(
    fixture.deletedPostTitle,
  );
  await expect(author.page.getByTestId('my-post-new-message-badge')).toContainText('새 쪽지 1');

  await author.page.getByTestId('my-posts-status-RESERVED').click();
  await expect(author.page).toHaveURL(/\/my\/posts\?status=RESERVED/);
  await expect(author.page.getByTestId('my-post-card')).toHaveCount(1);
  await expect(author.page.getByTestId('my-post-card').first()).toContainText(
    fixture.reservedPostTitle,
  );

  await author.page.getByTestId('my-post-detail-link').first().click();
  await expect(author.page).toHaveURL(`${origin}/trades/${fixture.reservedPostId}`);
  await expect(author.page.getByRole('heading', { name: fixture.reservedPostTitle })).toBeVisible();

  await author.page.goBack();
  await expect(author.page).toHaveURL(/\/my\/posts\?status=RESERVED/);
  await expect(author.page.getByTestId('my-post-card')).toHaveCount(1);
  await expect(author.page.getByTestId('my-post-card').first()).toContainText(
    fixture.reservedPostTitle,
  );

  // Non-MEMBER roles are blocked on /my/posts and real API returns 403.
  await seller.page.goto(`${origin}/my/posts`);
  await expect(seller.page.getByTestId('my-posts-forbidden')).toBeVisible();
  await admin.page.goto(`${origin}/my/posts`);
  await expect(admin.page.getByTestId('my-posts-forbidden')).toBeVisible();
  await api(seller, 'GET', '/me/trade-posts', 403);
  await api(admin, 'GET', '/me/trade-posts', 403);
  passed++;

  // 3. Real TRADE-07 (/my/trades): cancelled + re-reserved separate rows, deleted post minimal context, PARTNER privacy.
  await author.page.goto(`${origin}/my/trades`);
  await expect(author.page.getByTestId('my-trade-card')).toHaveCount(3);

  const cancelledCard = author.page.locator(
    `[data-reservation-id="${fixture.cancelledReservationId}"]`,
  );
  await expect(cancelledCard.getByTestId('my-trade-reservation-status')).toHaveText('예약 취소');
  await expect(cancelledCard.getByTestId('my-trade-partner-info')).toContainText(
    fixture.partnerANickname,
  );

  const reReservedCard = author.page.locator(
    `[data-reservation-id="${fixture.reReservedReservationId}"]`,
  );
  await expect(reReservedCard.getByTestId('my-trade-reservation-status')).toHaveText('예약 중');
  await expect(reReservedCard.getByTestId('my-trade-partner-info')).toContainText(
    fixture.partnerBNickname,
  );

  const deletedCard = author.page.locator(
    `[data-reservation-id="${fixture.deletedCompletedReservationId}"]`,
  );
  await expect(deletedCard.getByTestId('my-trade-reservation-status')).toHaveText('예약 취소');
  await expect(deletedCard.getByTestId('my-trade-deleted-badge')).toHaveText('삭제된 게시글');
  await expect(deletedCard.getByTestId('my-trade-deleted-notice')).toBeVisible();
  await expect(deletedCard).toContainText(fixture.deletedPostTitle);
  await expect(deletedCard).not.toContainText(fixture.deletedPostBodySecret);
  await expect(deletedCard.getByTestId('my-trade-detail-link')).toHaveCount(0);
  await expect(deletedCard.getByTestId('my-trade-message-link')).toBeVisible();

  // PARTNER perspective shows own confirmed reservation only and never exposes other partner identity.
  await partnerB.page.goto(`${origin}/my/trades?perspective=PARTNER`);
  await expect(partnerB.page.getByTestId('my-trade-card')).toHaveCount(1);
  await expect(partnerB.page.getByTestId('my-trade-partner-info').first()).toHaveText(
    '내가 예약한 거래',
  );
  await expect(partnerB.page.getByTestId('my-trades-list')).not.toContainText(
    fixture.partnerANickname,
  );

  // Non-MEMBER roles are blocked on /my/trades and real API returns 403.
  await seller.page.goto(`${origin}/my/trades`);
  await expect(seller.page.getByTestId('my-trades-forbidden')).toBeVisible();
  await admin.page.goto(`${origin}/my/trades`);
  await expect(admin.page.getByTestId('my-trades-forbidden')).toBeVisible();
  await api(seller, 'GET', '/me/trades?perspective=AUTHOR', 403);
  await api(admin, 'GET', '/me/trades?perspective=AUTHOR', 403);
  passed++;

  // 4. Real POST /api/v1/auth/logout with CSRF clears cookies and invalidates subsequent /api/v1/me.
  await logoutMember.page.goto(`${origin}/my`);
  await expect(logoutMember.page.getByTestId('mypage-logout-button')).toBeVisible();
  const logoutResponse = logoutMember.page.waitForResponse(
    (r) => new URL(r.url()).pathname === '/api/v1/auth/logout' && r.request().method() === 'POST',
  );
  await logoutMember.page.getByTestId('mypage-logout-button').click();
  await logoutMember.page.getByRole('dialog').getByRole('button', { name: '로그아웃' }).click();
  assert.equal((await logoutResponse).status(), 204, 'POST /api/v1/auth/logout must return 204');
  await expect(logoutMember.page).toHaveURL(/\/login(\?redirect=%2Fmy)?/);
  await api(logoutMember, 'GET', '/me', 401, false);
  passed++;

  assert.equal(runtimeErrors.length, 0, `Browser runtime errors: ${runtimeErrors.join('; ')}`);
  assert(requestPaths.includes('/api/v1/me'), 'Expected real /api/v1/me request');
  assert(
    requestPaths.includes('/api/v1/me/trade-posts'),
    'Expected real /api/v1/me/trade-posts request',
  );
  assert(requestPaths.includes('/api/v1/me/trades'), 'Expected real /api/v1/me/trades request');
  assert(requestPaths.includes('/api/v1/auth/logout'), 'Expected real /api/v1/auth/logout request');
  console.log(
    `MYPAGE121_REAL_HTTP_BROWSER: ${passed} scenarios passed; API mocks=0; browser errors=0`,
  );
} catch (error) {
  console.error(`MYPAGE121_REAL_HTTP_BROWSER failed after ${passed} scenarios: ${error.message}`);
  process.exitCode = 1;
} finally {
  await browser?.close();
  await server?.close();
}
