/* global window */
// Real HTTP/MySQL/browser checks. Credentials arrive only on stdin; no API interception.
import assert from 'node:assert/strict';
import console from 'node:console';
import process from 'node:process';
import { URL } from 'node:url';
import { chromium, expect } from '@playwright/test';
import { createServer } from 'vite';
let input = '';
for await (const chunk of process.stdin) input += chunk;
const fixture = JSON.parse(input);
const origin = 'http://127.0.0.1:5189';
let browser,
  server,
  step = 'startup',
  passed = 0;
const contexts = [],
  runtimeErrors = [],
  blockers = [];
try {
  server = await createServer({
    server: {
      host: '127.0.0.1',
      port: 5189,
      strictPort: true,
      proxy: { '/api': `http://127.0.0.1:${fixture.port}` },
    },
    logLevel: 'error',
  });
  await server.listen();
  browser = await chromium.launch();
  async function cookies(context, identity) {
    await context.addCookies([
      { name: 'wm_auth', value: identity.auth, url: origin, httpOnly: true, sameSite: 'Lax' },
      { name: 'wm_csrf', value: identity.csrf, url: origin, httpOnly: false, sameSite: 'Lax' },
    ]);
  }
  async function session(identity) {
    const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
    contexts.push(context);
    if (identity) await cookies(context, identity);
    const page = await context.newPage();
    page.on('pageerror', () => runtimeErrors.push('pageerror'));
    return { context, page, identity };
  }
  async function api(session, method, path, data, expected = 200, csrf = true) {
    const response = await session.context.request.fetch(`${origin}/api/v1${path}`, {
      method,
      data,
      headers: {
        Origin: origin,
        ...(csrf && session.identity ? { 'X-CSRF-Token': session.identity.csrf } : {}),
      },
    });
    assert.equal(response.status(), expected, `${method} ${path}: unexpected status`);
    return expected === 204 ? null : response.json();
  }
  function ok(name) {
    passed++;
    console.log(`PROFILE141_REAL: PASS ${name}`);
  }
  const author = await session(fixture.author),
    partner = await session(fixture.partner),
    seller = await session(fixture.seller),
    guest = await session(null);
  step = 'real authorization and request validation';
  await api(guest, 'PATCH', '/me/profile', { nickname: fixture.newNickname }, 401);
  await api(seller, 'PATCH', '/me/profile', { nickname: fixture.newNickname }, 403);
  await api(author, 'PATCH', '/me/profile', { nickname: fixture.newNickname }, 403, false);
  for (const data of [
    { nickname: '1234' },
    { region_code: 'QA141-missing', region_level: 'DONG' },
    { nickname: fixture.newNickname, name: 'forbidden field' },
  ])
    await api(author, 'PATCH', '/me/profile', data, 400);
  assert.equal(
    (await api(author, 'PATCH', '/me/profile', { nickname: fixture.authorNickname })).data.nickname,
    fixture.authorNickname,
  );
  ok('real 401/403/400 and unchanged current nickname');

  step = 'actual browser duplicate nickname and persistence';
  await author.page.goto(`${origin}/my/profile`);
  const nickname = author.page.getByRole('textbox', { name: '닉네임 (필수)', exact: true });
  await expect(nickname).toHaveValue(fixture.authorNickname);
  await expect(author.page.getByLabel('기본 프로필 사진')).toBeVisible();
  await nickname.fill(fixture.partnerNickname);
  await author.page.getByRole('button', { name: '저장하기' }).click();
  await expect(author.page.getByText('이미 사용 중인 닉네임이에요.')).toBeVisible();
  await expect(nickname).toHaveValue(fixture.partnerNickname);
  await nickname.fill(fixture.newNickname);
  await author.page.getByRole('button', { name: '저장하기' }).click();
  await expect(author.page.getByText('프로필을 저장했어요.')).toBeVisible();
  await author.page.reload();
  await expect(nickname).toHaveValue(fixture.newNickname);
  ok('browser duplicate 409/input retained and successful nickname reload');

  step = 'live Kakao postcode address selection';
  await author.page.getByRole('button', { name: '활동지역 검색', exact: true }).click();
  await expect(author.page.getByTestId('region-search-host').locator('iframe')).toBeVisible({
    timeout: 30000,
  });
  let searchFrame;
  await expect
    .poll(
      async () => {
        for (const frame of author.page.frames()) {
          if (frame === author.page.mainFrame()) continue;
          if (await frame.getByRole('textbox').first().isVisible()) {
            searchFrame = frame;
            return true;
          }
        }
        return false;
      },
      { timeout: 30000 },
    )
    .toBe(true);
  await searchFrame.getByRole('textbox').first().fill('서울 강남구 테헤란로 152');
  await searchFrame.getByRole('textbox').first().press('Enter');
  await searchFrame
    .getByText(/서울.*강남구.*테헤란로 152/)
    .first()
    .click({ timeout: 30000 });
  await expect(author.page.getByTestId('region-search-sheet')).toHaveCount(0);
  await expect(author.page.getByTestId('profile-region')).toContainText('역삼동');
  await author.page.getByRole('button', { name: '저장하기' }).click();
  await expect(author.page.getByText('프로필을 저장했어요.')).toBeVisible();
  assert.equal((await api(author, 'GET', '/me')).data.region, '역삼동');
  await author.page.reload();
  await expect(author.page.getByTestId('profile-region')).toHaveText('역삼동');
  ok('live Kakao CDN/widget/search/result -> real region mapping -> MySQL reload');

  step = 'actual Naver-hosted image';
  await partner.page.goto(`${origin}/my/profile`);
  const image = partner.page.getByRole('img', { name: '네이버 프로필 사진' });
  await expect(image).toBeVisible();
  await expect
    .poll(() => image.evaluate((element) => element.complete && element.naturalWidth > 0), {
      timeout: 20000,
    })
    .toBe(true);
  ok('actual pstatic.net profile image decoded');

  step = 'real simultaneous duplicate update';
  const race = await Promise.all(
    [author, partner].map((s) =>
      s.context.request.patch(`${origin}/api/v1/me/profile`, {
        data: { nickname: fixture.raceNickname },
        headers: { Origin: origin, 'X-CSRF-Token': s.identity.csrf },
      }),
    ),
  );
  assert.deepEqual(race.map((r) => r.status()).sort(), [200, 409]);
  await api(author, 'PATCH', '/me/profile', { nickname: fixture.newNickname });
  ok('concurrent nickname updates: exactly one success and one 409');

  step = 'real expired cookie and cross-tab cleanup';
  const expiring = await session(fixture.author),
    second = await expiring.context.newPage();
  await expiring.page.goto(`${origin}/my/profile`);
  await second.goto(`${origin}/my/profile`);
  await expect(second.getByRole('textbox', { name: '닉네임 (필수)' })).toBeVisible();
  await cookies(expiring.context, fixture.expired);
  await expiring.page.getByRole('textbox', { name: '닉네임 (필수)' }).fill('만료검증');
  await expiring.page.getByRole('button', { name: '저장하기' }).click();
  await expect(expiring.page).toHaveURL(/\/login/);
  await expect(second).toHaveURL(/\/login/);
  ok('real expired JWT cookie -> 401 -> both tabs cleared');

  step = 'real SSE and logout cookie expiration';
  const messagePage = await author.context.newPage();
  let streams = 0,
    streamStatus = 0;
  messagePage.on('request', (r) => {
    if (new URL(r.url()).pathname.endsWith('/stream')) streams++;
  });
  messagePage.on('response', (r) => {
    if (new URL(r.url()).pathname.endsWith('/stream')) streamStatus = r.status();
  });
  await messagePage.goto(`${origin}/messages/${fixture.conversationId}`);
  await expect.poll(() => streamStatus).not.toBe(0);
  if (streamStatus !== 200) {
    blockers.push(`SSE HTTP ${streamStatus}`);
    console.log(`PROFILE141_REAL: BLOCKED live SSE establishment: HTTP ${streamStatus}`);
  }
  await messagePage.evaluate(() =>
    window.sessionStorage.setItem('wm:qna-draft:create:141', 'QA141 private draft'),
  );
  await author.page.goto(`${origin}/my`);
  await author.page.getByTestId('mypage-logout-button').click();
  await author.page
    .getByRole('dialog')
    .getByRole('button', { name: '로그아웃', exact: true })
    .click();
  await expect(author.page).toHaveURL(/\/login/);
  await expect(messagePage).toHaveURL(/\/login/);
  assert.equal(
    await messagePage.evaluate(() => window.sessionStorage.getItem('wm:qna-draft:create:141')),
    null,
  );
  assert.equal(
    (await author.context.cookies(origin)).some((c) =>
      ['wm_auth', 'wm_csrf', 'wm_signup'].includes(c.name),
    ),
    false,
  );
  const stopped = streams;
  await messagePage.waitForTimeout(2200);
  assert.equal(streams, stopped);
  await api(author, 'GET', '/me', undefined, 401);
  ok('real logout 204/cookie deletion + cross-tab cache/request cleanup');

  step = 'actual Naver authorize/provider login page';
  const response = await guest.context.request.get(
    `${origin}/api/v1/auth/naver/authorize?flow=MEMBER&return_to=%2Fmy%2Fprofile`,
    { maxRedirects: 0 },
  );
  assert.equal(response.status(), 302);
  const location = response.headers().location,
    target = new URL(location);
  assert.equal(target.hostname, 'nid.naver.com');
  assert.equal(target.searchParams.get('response_type'), 'code');
  assert.ok(target.searchParams.get('client_id'));
  assert.ok(target.searchParams.get('state'));
  const naverPage = await guest.context.newPage();
  try {
    await naverPage.goto(location, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await expect(
      naverPage.locator('input#id, input[name="id"], input[name="username"]').first(),
    ).toBeVisible({ timeout: 15000 });
  } catch {
    throw new Error('Provider login screen unavailable; no credential or authorization URL logged');
  }
  ok('actual Naver authorize redirect and provider login page (no account login/consent)');
  assert.equal(runtimeErrors.length, 0, 'No app runtime errors');
  console.log(
    `PROFILE141_REAL: ${passed} scenario groups passed; blocked=${blockers.length}; API mocking=0; account OAuth exchange not exercised`,
  );
  if (blockers.length) {
    step = 'required live SSE establishment (backend HTTP 404)';
    throw new Error('Required live SSE verification is blocked');
  }
} catch (error) {
  console.error(`PROFILE141_REAL: FAIL at ${step}; ${error.name}`);
  process.exitCode = 1;
} finally {
  for (const context of contexts) await context.close();
  await browser?.close();
  await server?.close();
}
