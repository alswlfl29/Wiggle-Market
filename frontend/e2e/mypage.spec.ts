import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-mypage',
  server_time: '2026-12-22T01:00:00.000000Z',
};

const MEMBER_PROFILE = {
  id: '101',
  role: 'MEMBER',
  name: '김꼬물',
  email: 'member@example.com',
  phone: '01012345678',
  nickname: '꼬물맘',
  profile_image_url: null,
  region: '서울특별시 강남구 역삼동',
};

const SELLER_PROFILE = {
  id: '201',
  role: 'SELLER',
  name: '박판매',
  email: 'seller@example.com',
  phone: '0212345678',
  nickname: '꼬물상점',
  profile_image_url: null,
  region: null,
};

const ADMIN_PROFILE = {
  id: '301',
  role: 'ADMIN',
  name: '이관리',
  email: 'admin@example.com',
  phone: '0298765432',
  nickname: '운영관리자',
  profile_image_url: null,
  region: null,
};

const MY_POSTS_ALL = [
  {
    id: '501',
    title: '스토케 트립트랩 하이체어',
    trade_type: 'USED',
    price: 180000,
    status: 'RESERVED',
    region: {
      id: '1168010100',
      code: '1168010100',
      name: '역삼동',
      level: 'DONG',
      path: [
        { id: '11', name: '서울특별시', level: 'SIDO' },
        { id: '11680', name: '강남구', level: 'SIGUNGU' },
        { id: '1168010100', name: '역삼동', level: 'DONG' },
      ],
    },
    category_id: '10',
    representative_image: null,
    created_at: '2026-12-20T01:00:00.000000Z',
    conversation_count: 3,
    new_message_count: 1,
  },
  {
    id: '502',
    title: '아기 젖병 소독기 나눔',
    trade_type: 'GIVEAWAY',
    price: 0,
    status: 'AVAILABLE',
    region: {
      id: '1168010100',
      code: '1168010100',
      name: '역삼동',
      level: 'DONG',
    },
    category_id: '11',
    representative_image: null,
    created_at: '2026-12-19T01:00:00.000000Z',
    conversation_count: 1,
    new_message_count: 0,
  },
];

const TRADE_DETAIL_501 = {
  id: '501',
  title: '스토케 트립트랩 하이체어',
  trade_type: 'USED',
  price: 180000,
  status: 'RESERVED',
  region: MY_POSTS_ALL[0].region,
  category_id: '10',
  representative_image: null,
  created_at: '2026-12-20T01:00:00.000000Z',
  body: '깨끗하게 사용한 하이체어입니다.',
  meeting_place: '역삼역 3번 출구',
  images: [],
  author: { id: '101', nickname: '꼬물맘' },
  viewer: {
    is_author: true,
    can_edit: false,
    can_delete: false,
    can_message: true,
  },
};

const MY_TRADES_ITEMS = [
  {
    post: {
      id: '501',
      title: '스토케 트립트랩 하이체어',
      trade_type: 'USED',
      price: 180000,
      status: 'RESERVED',
      deleted: false,
      region: MY_POSTS_ALL[0].region,
      category_id: '10',
      representative_image: null,
      created_at: '2026-12-20T01:00:00.000000Z',
    },
    reservation: {
      id: '9001',
      post_id: '501',
      reserved_member: { id: '102', nickname: '첫번째이웃' },
      status: 'CANCELLED',
      created_at: '2026-12-20T02:00:00.000000Z',
      ended_at: '2026-12-20T03:00:00.000000Z',
    },
    perspective: 'AUTHOR',
  },
  {
    post: {
      id: '501',
      title: '스토케 트립트랩 하이체어',
      trade_type: 'USED',
      price: 180000,
      status: 'RESERVED',
      deleted: false,
      region: MY_POSTS_ALL[0].region,
      category_id: '10',
      representative_image: null,
      created_at: '2026-12-20T01:00:00.000000Z',
    },
    reservation: {
      id: '9002',
      post_id: '501',
      reserved_member: { id: '103', nickname: '두번째이웃' },
      status: 'RESERVED',
      created_at: '2026-12-21T04:00:00.000000Z',
      ended_at: null,
    },
    perspective: 'AUTHOR',
  },
  {
    post: {
      id: '502',
      title: '삭제된 아기 띠',
      trade_type: 'USED',
      price: 35000,
      status: 'COMPLETED',
      deleted: true,
      region: null,
      category_id: '11',
      representative_image: null,
      created_at: '2026-12-18T01:00:00.000000Z',
    },
    reservation: {
      id: '9003',
      post_id: '502',
      reserved_member: { id: '104', nickname: '완료이웃' },
      status: 'COMPLETED',
      created_at: '2026-12-18T05:00:00.000000Z',
      ended_at: '2026-12-19T06:00:00.000000Z',
    },
    perspective: 'AUTHOR',
  },
];

test.describe('role-based mypage and my trade history (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('displays role-specific menus on /my for MEMBER, SELLER, and ADMIN', async ({ page }) => {
    let activeProfile: typeof MEMBER_PROFILE | typeof SELLER_PROFILE = MEMBER_PROFILE;

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: activeProfile, meta: META }),
      });
    });

    await page.goto('/my');
    await expect(page.getByTestId('mypage-role-badge')).toHaveText('일반 회원');
    await expect(page.locator('a[data-testid^="mypage-menu-"]')).toHaveCount(6);
    await expect(page.getByTestId('mypage-menu-member-posts')).toBeVisible();
    await expect(page.getByTestId('mypage-menu-member-trades')).toBeVisible();

    activeProfile = SELLER_PROFILE;
    await page.reload();
    await expect(page.getByTestId('mypage-role-badge')).toHaveText('판매업체');
    await expect(page.locator('a[data-testid^="mypage-menu-"]')).toHaveCount(5);
    await expect(page.getByTestId('mypage-menu-seller-products')).toBeVisible();
    await expect(page.getByTestId('mypage-menu-member-posts')).toHaveCount(0);

    activeProfile = ADMIN_PROFILE;
    await page.reload();
    await expect(page.getByTestId('mypage-role-badge')).toHaveText('관리자');
    await expect(page.getByTestId('mypage-subtitle')).toHaveText('관리자 조회 전용 계정');
    await expect(page.locator('a[data-testid^="mypage-menu-"]')).toHaveCount(2);
    await expect(page.getByTestId('mypage-menu-admin-reports')).toBeVisible();
    await expect(page.getByTestId('mypage-menu-admin-sellers')).toBeVisible();
  });

  test('navigates from /my to /my/posts, filters by RESERVED, and preserves query and list after goBack', async ({
    page,
  }) => {
    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: MEMBER_PROFILE, meta: META }),
      });
    });

    await page.route('**/api/v1/me/trade-posts*', async (route) => {
      const url = new URL(route.request().url());
      const status = url.searchParams.get('status');
      const items = status ? MY_POSTS_ALL.filter((item) => item.status === status) : MY_POSTS_ALL;

      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: { items, page: 1, size: 20, has_next: false },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/trades/501', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: TRADE_DETAIL_501, meta: META }),
      });
    });

    await page.goto('/my');
    await page.getByTestId('mypage-menu-member-posts').click();
    await expect(page).toHaveURL('/my/posts');
    await expect(page.getByTestId('my-post-card')).toHaveCount(2);

    await page.getByTestId('my-posts-status-RESERVED').click();
    await expect(page).toHaveURL(/\/my\/posts\?status=RESERVED/);
    await expect(page.getByTestId('my-post-card')).toHaveCount(1);

    await page.getByTestId('my-post-detail-link').first().click();
    await expect(page).toHaveURL('/trades/501');

    await page.goBack();
    await expect(page).toHaveURL(/\/my\/posts\?status=RESERVED/);
    await expect(page.getByTestId('my-post-card')).toHaveCount(1);
    await expect(page.getByTestId('my-post-card').first()).toContainText(
      '스토케 트립트랩 하이체어',
    );
  });

  test('navigates from /my to /my/trades and renders re-reservation history and minimal context for deleted post', async ({
    page,
  }) => {
    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: MEMBER_PROFILE, meta: META }),
      });
    });

    await page.route('**/api/v1/me/trades*', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: { items: MY_TRADES_ITEMS, page: 1, size: 20, has_next: false },
          meta: META,
        }),
      });
    });

    await page.goto('/my');
    await page.getByTestId('mypage-menu-member-trades').click();
    await expect(page).toHaveURL('/my/trades');

    await expect(page.getByTestId('my-trade-card')).toHaveCount(3);

    const cancelledCard = page.locator('[data-reservation-id="9001"]');
    await expect(cancelledCard.getByTestId('my-trade-reservation-status')).toHaveText('예약 취소');

    const reReservedCard = page.locator('[data-reservation-id="9002"]');
    await expect(reReservedCard.getByTestId('my-trade-reservation-status')).toHaveText('예약 중');

    const deletedCard = page.locator('[data-reservation-id="9003"]');
    await expect(deletedCard.getByTestId('my-trade-deleted-badge')).toHaveText('삭제된 게시글');
    await expect(deletedCard.getByTestId('my-trade-detail-link')).toHaveCount(0);
    await expect(deletedCard.getByTestId('my-trade-message-link')).toBeVisible();
  });

  test('recovers /my/trades from 503 error when clicking retry', async ({ page }) => {
    let attempt = 0;

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: MEMBER_PROFILE, meta: META }),
      });
    });

    await page.route('**/api/v1/me/trades*', async (route) => {
      attempt += 1;
      if (attempt === 1) {
        await route.fulfill({
          status: 503,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'SERVICE_UNAVAILABLE',
              message: '일시적으로 거래 이력을 불러올 수 없습니다.',
            },
            meta: META,
          }),
        });
        return;
      }

      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: { items: MY_TRADES_ITEMS, page: 1, size: 20, has_next: false },
          meta: META,
        }),
      });
    });

    await page.goto('/my/trades');
    await expect(page.getByTestId('my-trades-error')).toBeVisible();

    await page.getByTestId('my-trades-error').getByRole('button', { name: '다시 시도' }).click();
    await expect(page.getByTestId('my-trades-error')).toHaveCount(0);
    await expect(page.getByTestId('my-trade-card')).toHaveCount(3);
  });

  test('confirms logout dialog on /my, calls POST /api/v1/auth/logout, and navigates to /login', async ({
    page,
  }) => {
    let logoutCalled = false;

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: MEMBER_PROFILE, meta: META }),
      });
    });

    await page.route('**/api/v1/auth/logout', async (route) => {
      if (route.request().method() === 'POST') {
        logoutCalled = true;
      }
      await route.fulfill({
        status: 204,
      });
    });

    await page.goto('/my');
    await page.getByTestId('mypage-logout-button').click();

    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await dialog.getByRole('button', { name: '로그아웃' }).click();

    await expect.poll(() => logoutCalled).toBe(true);
    await expect(page).toHaveURL(/\/login(\?redirect=%2Fmy)?/);
  });
});
