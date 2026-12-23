import { expect, test } from '@playwright/test';

const MEMBER_PROFILE_BODY = JSON.stringify({
  data: {
    id: '8',
    role: 'MEMBER',
    name: '김꼬물',
    nickname: '블록사랑',
    email: 'member@example.com',
    phone: '01012345678',
    region: '서교동',
    profile_image_url: null,
  },
  meta: {
    request_id: 'req-e2e-msg-profile',
    server_time: '2026-12-22T09:00:00.000000Z',
  },
});

test.describe('messages inbox and post conversations (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('supports E01 -> E01L flow, reservation priority/masking, detail back refresh, and return to E01', async ({
    page,
  }) => {
    let postConversationsCallCount = 0;

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: MEMBER_PROFILE_BODY,
      });
    });

    await page.route('**/api/v1/me/trade-posts*', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            items: [
              {
                id: '101',
                title: '아이 원목 교구 세트',
                trade_type: 'USED',
                price: 15000,
                status: 'RESERVED',
                representative_image: null,
                created_at: '2026-12-22T06:00:00.000000Z',
                conversation_count: 2,
                new_message_count: 3,
              },
            ],
            page: 1,
            size: 20,
            has_next: false,
          },
          meta: {
            request_id: 'req-e2e-msg-posts',
            server_time: '2026-12-22T09:00:00.000000Z',
          },
        }),
      });
    });

    await page.route('**/api/v1/me/conversations*', async (route) => {
      postConversationsCallCount += 1;
      const unreadCount = postConversationsCallCount === 1 ? 3 : 0;

      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            items: [
              {
                id: '202',
                post: {
                  id: '101',
                  title: '아이 원목 교구 세트',
                  trade_type: 'USED',
                  price: 15000,
                  status: 'RESERVED',
                  deleted: false,
                  representative_image: null,
                },
                other_member: { id: '32', nickname: '하늘맘' },
                last_message: {
                  id: '502',
                  sequence: '2',
                  sender_id: '32',
                  kind: 'TEXT',
                  body: '혹시 거래 가능할까요?',
                  system_event: null,
                  created_at: '2026-12-22T10:00:00.000000Z',
                },
                last_message_at: '2026-12-22T10:00:00.000000Z',
                new_message_count: 0,
              },
              {
                id: '201',
                post: {
                  id: '101',
                  title: '아이 원목 교구 세트',
                  trade_type: 'USED',
                  price: 15000,
                  status: 'RESERVED',
                  deleted: false,
                  representative_image: null,
                },
                other_member: { id: '31', nickname: '봄이네' },
                last_message: {
                  id: '501',
                  sequence: '1',
                  sender_id: '31',
                  kind: 'TEXT',
                  body: '오늘 저녁에 뵐게요!',
                  system_event: null,
                  created_at: '2026-12-22T08:00:00.000000Z',
                },
                last_message_at: '2026-12-22T08:00:00.000000Z',
                new_message_count: unreadCount,
              },
            ],
            page: 1,
            size: 20,
            has_next: false,
          },
          meta: {
            request_id: 'req-e2e-msg-convs',
            server_time: '2026-12-22T09:00:00.000000Z',
          },
        }),
      });
    });

    await page.route('**/api/v1/conversations/*', async (route) => {
      const url = route.request().url();
      const isTarget = url.endsWith('/201');
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            id: isTarget ? '201' : '202',
            post: {
              id: '101',
              title: '아이 원목 교구 세트',
              trade_type: 'USED',
              price: 15000,
              status: 'RESERVED',
              representative_image: null,
            },
            other_member: isTarget
              ? { id: '31', nickname: '봄이네' }
              : { id: '32', nickname: '하늘맘' },
            last_message: null,
            last_message_at: null,
            new_message_count: 0,
            seen_sequence: '0',
            last_sequence: '0',
            can_send: true,
            can_confirm: false,
            can_cancel: false,
            can_complete: false,
            reservation: {
              id: isTarget ? '901' : null,
              post_id: '101',
              scope: isTarget ? 'THIS_CONVERSATION' : 'OTHER',
              reserved_member: isTarget ? { id: '31', nickname: '봄이네' } : null,
              status: 'RESERVED',
              created_at: null,
              ended_at: null,
            },
          },
          meta: {
            request_id: 'req-e2e-msg-detail',
            server_time: '2026-12-22T09:00:00.000000Z',
          },
        }),
      });
    });

    await page.goto('/messages');

    const postCard = page.getByTestId('message-post-card-101');
    await expect(postCard).toBeVisible();
    await expect(postCard).toContainText('대화 2개');
    await expect(postCard).toContainText('새 쪽지 3');

    await postCard.click();
    await expect(page).toHaveURL(/\/messages\?perspective=AUTHOR&post_id=101/);
    await expect(page.getByTestId('selected-post-summary')).toContainText('아이 원목 교구 세트');

    const cards = page.locator('[data-testid^="conversation-card-"]');
    await expect(cards).toHaveCount(2);
    await expect(cards.nth(0)).toHaveAttribute('data-testid', 'conversation-card-201');
    await expect(page.getByTestId('conversation-reservation-badge-201')).toHaveText('예약 상대');
    await expect(page.getByTestId('conversation-reservation-badge-202')).toHaveText(
      '다른 상대와 예약 중',
    );
    await expect(page.getByTestId('conversation-card-202')).not.toContainText('봄이네');
    await expect(page.getByTestId('conversation-unread-201')).toHaveText('3');

    await page.getByTestId('conversation-card-201').click();
    await expect(page).toHaveURL('/messages/201');

    await page.goBack();
    await expect(page).toHaveURL(/\/messages\?perspective=AUTHOR&post_id=101/);
    await expect(page.getByTestId('conversation-unread-201')).toHaveCount(0);

    await page.getByRole('button', { name: '뒤로 가기' }).click();
    await expect(page.getByTestId('author-posts-list')).toBeVisible();
  });

  test('switches to E01B, handles empty search and 500 error recovery with retry', async ({
    page,
  }) => {
    let failRequester = false;

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: MEMBER_PROFILE_BODY,
      });
    });

    await page.route('**/api/v1/me/trade-posts*', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: { items: [], page: 1, size: 20, has_next: false },
          meta: {
            request_id: 'req-e2e-msg-posts-empty',
            server_time: '2026-12-22T09:00:00.000000Z',
          },
        }),
      });
    });

    await page.route('**/api/v1/me/conversations*', async (route) => {
      const url = new URL(route.request().url());
      const query = url.searchParams.get('q');

      if (failRequester) {
        await route.fulfill({
          status: 500,
          contentType: 'application/json',
          body: JSON.stringify({
            error: { code: 'INTERNAL_SERVER_ERROR', message: '서버 오류' },
            meta: {
              request_id: 'req-e2e-msg-500',
              server_time: '2026-12-22T09:00:00.000000Z',
            },
          }),
        });
        return;
      }

      const items =
        query === '없는검색어'
          ? []
          : [
              {
                id: '301',
                post: {
                  id: '105',
                  title: '아기띠 새상품',
                  trade_type: 'USED',
                  price: 30000,
                  status: 'AVAILABLE',
                  deleted: false,
                  representative_image: null,
                },
                other_member: { id: '41', nickname: '판매자A' },
                last_message: {
                  id: '601',
                  sequence: '1',
                  sender_id: '41',
                  kind: 'TEXT',
                  body: '네, 구매 가능해요!',
                  system_event: null,
                  created_at: '2026-12-22T09:00:00.000000Z',
                },
                last_message_at: '2026-12-22T09:00:00.000000Z',
                new_message_count: 1,
              },
            ];

      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: { items, page: 1, size: 20, has_next: false },
          meta: {
            request_id: 'req-e2e-msg-requester',
            server_time: '2026-12-22T09:00:00.000000Z',
          },
        }),
      });
    });

    await page.goto('/messages');

    await page.getByTestId('tab-requester').click();
    await expect(page).toHaveURL(/\/messages\?perspective=REQUESTER/);
    await expect(page.getByTestId('conversation-card-301')).toBeVisible();

    const searchInput = page.getByTestId('messages-search-field').locator('input');
    await searchInput.fill('없는검색어');
    await searchInput.press('Enter');

    await expect(page.getByTestId('messages-empty-state')).toContainText('검색 결과가 없어요');

    failRequester = true;
    await searchInput.fill('아기띠');
    await searchInput.press('Enter');

    await expect(page.getByTestId('messages-error-state')).toContainText('연결을 확인해 주세요');
    await expect(page.getByTestId('messages-empty-state')).toHaveCount(0);

    failRequester = false;
    await page
      .getByTestId('messages-error-state')
      .getByRole('button', { name: '다시 시도' })
      .click();
    await expect(page.getByTestId('conversation-card-301')).toBeVisible();
  });

  test('shows not found error instead of empty list when post_id=999 returns 404', async ({
    page,
  }) => {
    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: MEMBER_PROFILE_BODY,
      });
    });

    await page.route('**/api/v1/me/conversations*', async (route) => {
      await route.fulfill({
        status: 404,
        contentType: 'application/json',
        body: JSON.stringify({
          error: { code: 'RESOURCE_NOT_FOUND', message: '게시글을 찾을 수 없습니다.' },
          meta: {
            request_id: 'req-e2e-msg-404',
            server_time: '2026-12-22T09:00:00.000000Z',
          },
        }),
      });
    });

    await page.goto('/messages?perspective=AUTHOR&post_id=999');

    await expect(page.getByTestId('messages-error-state')).toContainText('게시글을 찾을 수 없어요');
    await expect(page.getByTestId('messages-empty-state')).toHaveCount(0);
  });
});
