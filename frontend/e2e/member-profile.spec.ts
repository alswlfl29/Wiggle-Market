import { expect, test, type BrowserContext } from '@playwright/test';

const envelope = (data: unknown) => ({
  data,
  meta: { request_id: 'profile-test', server_time: '2026-12-23T00:00:00Z' },
});
const profile = {
  id: '1',
  role: 'MEMBER',
  name: '테스트',
  nickname: '현재닉네임',
  email: 'test@example.com',
  phone: '010****1234',
  region: '역삼동',
  profile_image_url: null,
};
const error = (code: string) => ({
  error: { code, message: '요청 실패', fields: [], action: 'EDIT_INPUT' },
});

async function mockAuth(context: BrowserContext) {
  let authenticated = true;
  await context.route('**/api/v1/me', (route) =>
    route.fulfill(
      authenticated ? { json: envelope(profile) } : { status: 401, json: error('UNAUTHORIZED') },
    ),
  );
  await context.route('**/api/v1/auth/logout', async (route) => {
    authenticated = false;
    await route.fulfill({ status: 204 });
  });
}
async function mockAddress(context: BrowserContext) {
  await context.addInitScript(() => {
    window.daum = {
      Postcode: class {
        constructor(private options: { oncomplete: (data: object) => void }) {}
        open() {}
        embed(host: HTMLElement) {
          const button = document.createElement('button');
          button.textContent = '서교동 선택';
          button.onclick = () =>
            this.options.oncomplete({
              bcode: '1144012000',
              sido: '서울특별시',
              sigungu: '마포구',
              bname: '서교동',
              sigunguCode: '11440',
            });
          host.append(button);
        }
      },
    } as unknown as NonNullable<Window['daum']>;
  });
}

test('profile editing keeps input on failures, cancels address search and sends only changed fields', async ({
  page,
  context,
}) => {
  await mockAuth(context);
  await mockAddress(context);
  const requests: unknown[] = [];
  let attempt = 0;
  await page.route('**/api/v1/me/profile', async (route) => {
    const payload = route.request().postDataJSON();
    requests.push(payload);
    attempt++;
    if (attempt === 1) return route.fulfill({ status: 409, json: error('DUPLICATE_NICKNAME') });
    if (attempt === 2) return route.fulfill({ status: 503, json: error('SERVICE_UNAVAILABLE') });
    return route.fulfill({ json: envelope({ ...profile, ...payload, region: '서교동' }) });
  });
  await page.goto('/my/profile');
  await expect(page.getByLabel('기본 프로필 사진')).toBeVisible();
  await expect(page.getByRole('button', { name: '저장하기' })).toBeDisabled();
  await page.getByRole('button', { name: '활동지역 검색', exact: true }).click();
  await page.getByRole('button', { name: '활동지역 검색 닫기' }).click();
  await expect(page.getByTestId('profile-region')).toHaveText('역삼동');
  await page.getByRole('textbox', { name: '닉네임 (필수)', exact: true }).fill('1234');
  await page.getByRole('button', { name: '저장하기' }).click();
  await expect(page.getByText(/숫자만 사용할 수 없어요/)).toBeVisible();
  expect(requests).toHaveLength(0);
  await page.getByRole('textbox', { name: '닉네임 (필수)', exact: true }).fill('새닉네임');
  await page.getByRole('button', { name: '저장하기' }).click();
  await expect(page.getByText('이미 사용 중인 닉네임이에요.')).toBeVisible();
  await expect(page.getByRole('textbox', { name: '닉네임 (필수)', exact: true })).toHaveValue(
    '새닉네임',
  );
  await page.getByRole('button', { name: '저장하기' }).click();
  await expect(page.getByRole('alert')).toContainText('입력은 유지');
  // Keeping the current nickname must still allow a region-only update.
  await page.getByRole('textbox', { name: '닉네임 (필수)', exact: true }).fill('현재닉네임');
  await page.getByRole('button', { name: '활동지역 검색', exact: true }).click();
  await page.getByRole('button', { name: '서교동 선택' }).click();
  await page.getByRole('button', { name: '저장하기' }).click();
  await expect(page.getByRole('dialog')).toContainText('프로필을 저장했어요');
  await page.getByRole('dialog').getByRole('button', { name: '확인' }).click();
  await expect(page.getByTestId('profile-region')).toHaveText('서교동');
  expect(requests[2]).toEqual({ region_code: '1144012000', region_level: 'DONG' });
  expect(requests.slice(0, 2)).toEqual([{ nickname: '새닉네임' }, { nickname: '새닉네임' }]);
});

test('logout in another tab clears private drafts and stops message reconnects', async ({
  page,
  context,
}) => {
  await mockAuth(context);
  const messages = await context.newPage();
  let streams = 0;
  await context.route('**/api/v1/conversations/2', (route) =>
    route.fulfill({
      json: envelope({
        id: '2',
        other_member: { id: '3', nickname: '상대' },
        post: {
          id: '4',
          title: '거래글',
          trade_type: 'USED',
          price: 100,
          status: 'AVAILABLE',
          deleted: false,
        },
        seen_sequence: '0',
        can_send: true,
      }),
    }),
  );
  await context.route('**/api/v1/conversations/2/messages*', (route) =>
    route.fulfill({
      json: envelope({
        items: [],
        has_more: false,
        next_after_sequence: '0',
        next_before_sequence: null,
        last_sequence: '0',
      }),
    }),
  );
  await context.route('**/api/v1/conversations/2/stream', (route) => {
    streams++;
    return route.fulfill({
      contentType: 'text/event-stream',
      body: 'event: connected\ndata: {"conversation_id":"2"}\n\n',
    });
  });
  await messages.goto('/messages/2');
  await expect.poll(() => streams).toBeGreaterThan(0);
  await messages.evaluate(() => {
    sessionStorage.setItem('wm:qna-draft:create:1', 'private');
    sessionStorage.setItem('wm:payment:expected:1', 'private');
    sessionStorage.setItem('unrelated', 'keep');
  });
  await page.goto('/my');
  await page.getByTestId('mypage-logout-button').click();
  await page.getByRole('dialog').getByRole('button', { name: '로그아웃', exact: true }).click();
  await expect(page).toHaveURL(/\/login/);
  await expect(messages).toHaveURL(/\/login/);
  expect(
    await messages.evaluate(() => ({
      qna: sessionStorage.getItem('wm:qna-draft:create:1'),
      payment: sessionStorage.getItem('wm:payment:expected:1'),
      unrelated: sessionStorage.getItem('unrelated'),
    })),
  ).toEqual({ qna: null, payment: null, unrelated: 'keep' });
  const stopped = streams;
  // Wait past the first retry timer to prove the stream loop was stopped.
  await messages.waitForTimeout(2200);
  expect(streams).toBe(stopped);
  await page.goto('/my/profile');
  await expect(page.getByText('로그인이 필요해요')).toBeVisible();
  await expect(page.locator('input[name="nickname"]')).toHaveCount(0);
});

test('expired profile save propagates logout to another tab through storage fallback', async ({
  page,
  context,
}) => {
  await context.addInitScript(() => {
    Object.defineProperty(window, 'BroadcastChannel', { value: undefined });
  });
  await mockAuth(context);
  const other = await context.newPage();
  await other.goto('/my/profile');
  await expect(other.getByRole('textbox', { name: '닉네임 (필수)', exact: true })).toHaveValue(
    '현재닉네임',
  );
  await page.route('**/api/v1/me/profile', (route) =>
    route.fulfill({ status: 401, json: error('TOKEN_EXPIRED') }),
  );
  await page.goto('/my/profile');
  await page.getByRole('textbox', { name: '닉네임 (필수)', exact: true }).fill('새닉네임');
  await page.getByRole('button', { name: '저장하기' }).click();
  await expect(page).toHaveURL(/\/login/);
  await expect(other).toHaveURL(/\/login/);
  await expect(other.getByTestId('member-profile')).toHaveCount(0);
});

test('a resumed tab revalidates auth when a logout notification was missed', async ({
  page,
  context,
}) => {
  await mockAuth(context);
  await page.goto('/my/profile');
  await expect(page.getByRole('textbox', { name: '닉네임 (필수)', exact: true })).toHaveValue(
    '현재닉네임',
  );
  await page.route('**/api/v1/me', (route) =>
    route.fulfill({ status: 401, json: error('TOKEN_EXPIRED') }),
  );
  await page.evaluate(() => window.dispatchEvent(new Event('pageshow')));
  await expect(page).toHaveURL(/\/login/);
  await expect(page.getByTestId('member-profile')).toHaveCount(0);
});
