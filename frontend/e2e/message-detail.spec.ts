import { expect, test, type Page, type Route } from '@playwright/test';

const envelope = (data: unknown) => ({
  data,
  meta: { request_id: 'test-message-detail', server_time: '2026-12-23T10:00:00Z' },
});
const msg = (seq: string, extra = {}) => ({
  id: seq,
  conversation_id: '201',
  sequence_no: seq,
  kind: 'USER',
  sender: { id: '9', nickname: '상대' },
  body: `쪽지 ${seq}`,
  system_event: null,
  created_at: '2026-12-23T10:00:00Z',
  ...extra,
});
const history = (
  items: ReturnType<typeof msg>[],
  hasMore = false,
  cursor = items.at(-1)?.sequence_no ?? '0',
) => ({
  items,
  has_more: hasMore,
  next_after_sequence: cursor,
  next_before_sequence: items[0]?.sequence_no ?? null,
  last_sequence: '999',
});
async function json(route: Route, data: unknown, status = 200) {
  await route.fulfill({ status, json: envelope(data) });
}
async function setup(page: Page, post = {}) {
  await page.route('**/api/v1/me', (route) =>
    json(route, { id: '8', role: 'MEMBER', nickname: '나', name: '테스트', region: '서교동' }),
  );
  await page.route('**/api/v1/conversations/201', (route) =>
    json(route, {
      id: '201',
      other_member: { id: '9', nickname: '상대' },
      post: {
        id: '101',
        title: '원목 교구',
        trade_type: 'USED',
        price: 15000,
        status: 'AVAILABLE',
        deleted: false,
        ...post,
      },
      seen_sequence: '0',
      can_send: true,
    }),
  );
  await page.route('**/api/v1/conversations/201/seen', (route) =>
    json(route, {
      conversation_id: '201',
      seen_sequence: route.request().postDataJSON().seen_sequence,
      new_message_count: 0,
    }),
  );
  await page.route('**/api/v1/conversations/201/stream', (route) =>
    route.fulfill({
      contentType: 'text/event-stream',
      body: 'event: connected\ndata: {"conversation_id":"201"}\n\n',
    }),
  );
}

test.use({ viewport: { width: 390, height: 844 } });

test('renders each recovered page before confirming, deduplicates SSE and shows system and own messages', async ({
  page,
}) => {
  await setup(page);
  let releasePage!: () => void;
  const gate = new Promise<void>((resolve) => {
    releasePage = resolve;
  });
  const seen: string[] = [];
  const cursors: string[] = [];
  await page.route('**/api/v1/conversations/201/seen', async (route) => {
    const seq = route.request().postDataJSON().seen_sequence;
    expect(await page.locator(`[data-sequence="${seq}"]`).count()).toBe(1);
    seen.push(seq);
    await json(route, { seen_sequence: seq, new_message_count: 0 });
  });
  await page.route('**/api/v1/conversations/201/messages*', async (route) => {
    const cursor = new URL(route.request().url()).searchParams.get('after_sequence');
    if (!cursor) return json(route, history([msg('1')]));
    cursors.push(cursor);
    if (cursor === '1')
      return json(
        route,
        history(
          [
            msg('2', {
              kind: 'SYSTEM',
              sender: null,
              system_event: 'RESERVED',
              body: '거래 상대가 확정되었어요.',
            }),
          ],
          true,
        ),
      );
    if (cursor === '2') {
      await gate;
      return json(route, history([msg('3', { sender: { id: '8', nickname: '나' } })]));
    }
    return json(route, history([], false, cursor));
  });
  await page.route('**/api/v1/conversations/201/stream', (route) =>
    route.fulfill({
      contentType: 'text/event-stream',
      body: `event: connected\ndata: {"conversation_id":"201"}\n\nevent: message\ndata: ${JSON.stringify(msg('3', { sender: { id: '8', nickname: '나' } }))}\n\n`,
    }),
  );
  await page.goto('/messages/201');
  await expect(page.locator('[data-sequence="2"]')).toBeVisible();
  expect(seen).not.toContain('3');
  expect(seen).not.toContain('999');
  releasePage();
  await expect(page.locator('[data-sequence="3"]')).toBeVisible();
  await expect.poll(() => seen.includes('3')).toBe(true);
  expect(cursors.slice(0, 2)).toEqual(['1', '2']);
  await expect(page.locator('[data-message-id]')).toHaveCount(3);
  await expect(page.getByTestId('system-message')).toContainText('거래 확정');
  await expect(page.locator('.wm-conversation__bubble--mine')).toHaveCount(1);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
});

test('retries a lost send with identical UUID and body, preserving edits and completed/deleted conversation access', async ({
  page,
}) => {
  await setup(page, { status: 'COMPLETED', deleted: true });
  await page.route('**/api/v1/conversations/201/messages*', async (route) => {
    if (route.request().method() === 'GET') {
      const cursor = new URL(route.request().url()).searchParams.get('after_sequence') ?? '0';
      return json(route, history([], false, cursor));
    }
    throw new Error('Unexpected request');
  });
  const requests: { client_request_id: string; body: string }[] = [];
  await page.route('**/api/v1/conversations/201/messages', async (route) => {
    if (route.request().method() !== 'POST') return route.fallback();
    const payload = route.request().postDataJSON();
    requests.push(payload);
    if (requests.length === 1) return route.abort('failed');
    return json(
      route,
      msg('1', {
        body: payload.body,
        sender: { id: '8', nickname: '나' },
        client_request_id: payload.client_request_id,
      }),
    );
  });
  await page.goto('/messages/201');
  await page.getByRole('textbox', { name: '쪽지 내용' }).fill('원래 쪽지');
  await page.getByRole('button', { name: '전송', exact: true }).click();
  await expect(page.getByRole('button', { name: '같은 쪽지 재시도' })).toBeVisible();
  await page.getByRole('textbox', { name: '쪽지 내용' }).fill('새로 입력한 쪽지');
  await page.getByRole('button', { name: '같은 쪽지 재시도' }).click();
  await expect(page.locator('[data-message-id]')).toHaveCount(1);
  expect(requests[1]).toEqual(requests[0]);
  await expect(page.getByRole('textbox', { name: '쪽지 내용' })).toHaveValue('새로 입력한 쪽지');
  await expect(page.getByText('기존 대화는 계속할 수 있어요.', { exact: false })).toBeVisible();
});

test('recovers on online, preserves draft through reconnect and stops requests on exit', async ({
  page,
}) => {
  await setup(page);
  let latest = '1';
  let calls = 0;
  await page.route('**/api/v1/conversations/201/messages*', (route) => {
    calls++;
    const cursor = new URL(route.request().url()).searchParams.get('after_sequence');
    return json(
      route,
      !cursor
        ? history([msg('1')])
        : cursor === '1' && latest === '2'
          ? history([msg('2')])
          : history([], false, cursor),
    );
  });
  await page.goto('/messages/201');
  await expect(page.getByText('연결이 끊겼어요', { exact: true })).toBeVisible();
  await page.getByRole('textbox', { name: '쪽지 내용' }).fill('입력 유지');
  latest = '2';
  await page.evaluate(() => window.dispatchEvent(new Event('online')));
  await expect(page.locator('[data-sequence="2"]')).toBeVisible();
  await expect(page.getByRole('textbox', { name: '쪽지 내용' })).toHaveValue('입력 유지');
  await page.getByRole('link', { name: /원목 교구/ }).click();
  const afterExit = calls;
  await page.waitForTimeout(1300);
  expect(calls).toBe(afterExit);
});

for (const status of [401, 403, 404]) {
  test(`does not expose conversation or retry after ${status}`, async ({ page }) => {
    await setup(page);
    let calls = 0;
    await page.route('**/api/v1/conversations/201/messages*', (route) => {
      calls++;
      return route.fulfill({
        status,
        json: { error: { code: 'DENIED', message: '접근할 수 없어요' } },
      });
    });
    await page.goto('/messages/201');
    if (status === 401) {
      await expect(page).toHaveURL(/\/login\?redirect=\/messages\/201/);
    } else {
      await expect(
        page.getByText(status === 403 ? '이 화면을 볼 수 없어요' : '대화방을 찾을 수 없어요', {
          exact: true,
        }),
      ).toBeVisible();
    }
    await expect(page.getByRole('textbox', { name: '쪽지 내용' })).toHaveCount(0);
    await page.waitForTimeout(1300);
    expect(calls).toBe(1);
  });
}

test('stops recovery on cross-tab logout and discards a late page', async ({ page }) => {
  await setup(page);
  let release!: () => void;
  let entered = false;
  const gate = new Promise<void>((resolve) => {
    release = resolve;
  });
  await page.route('**/api/v1/conversations/201/messages*', async (route) => {
    if (!new URL(route.request().url()).searchParams.has('after_sequence'))
      return json(route, history([msg('1')]));
    entered = true;
    await gate;
    await json(route, history([msg('2')]));
  });
  await page.goto('/messages/201');
  await expect.poll(() => entered).toBe(true);
  await page.evaluate(() => {
    const channel = new BroadcastChannel('wm-auth-session');
    channel.postMessage({ type: 'LOGOUT' });
    channel.close();
  });
  await expect(page).toHaveURL(/\/login/);
  release();
  await expect(page.locator('[data-message-id]')).toHaveCount(0);
  await expect(page.getByRole('textbox', { name: '쪽지 내용' })).toHaveCount(0);
});
