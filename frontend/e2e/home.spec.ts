import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-home-001',
  server_time: '2026-12-14T01:00:00.000000Z',
};

const CATEGORIES = [
  { id: '1', code: 'OUTDOOR', name: '외출·이동', display_order: 1, children: [] },
  { id: '2', code: 'FURNITURE', name: '가구·생활', display_order: 2, children: [] },
  { id: '3', code: 'TOY', name: '장난감·놀이', display_order: 3, children: [] },
];

const HOME_DATA = {
  today_sales: [
    {
      id: '801',
      product_id: '601',
      title: '아기 블록 기본 세트',
      category_id: '3',
      seller: { id: '20', display_name: '꼬물 장난감 상점' },
      representative_image: null,
      unit_price: 24000,
      delivery_fee: 3000,
      starts_at: '2026-12-14T00:00:00.000000Z',
      ends_at: '2026-12-14T09:00:00.000000Z',
      display_status: 'ON_SALE',
      remaining_quantity: 28,
    },
    {
      id: '803',
      product_id: '603',
      title: '아이와 함께 자라는 하이체어',
      category_id: '2',
      seller: { id: '21', display_name: '우드베이비' },
      representative_image: null,
      unit_price: 128000,
      delivery_fee: 0,
      starts_at: '2026-12-14T00:00:00.000000Z',
      ends_at: '2026-12-16T09:00:00.000000Z',
      display_status: 'ON_SALE',
      remaining_quantity: 5,
    },
  ],
  upcoming_sales: [
    {
      id: '802',
      product_id: '602',
      title: '포근한 겨울, 순면 아기 내의',
      category_id: '2',
      seller: { id: '20', display_name: '꼬물 장난감 상점' },
      representative_image: null,
      unit_price: 19000,
      delivery_fee: 3000,
      starts_at: '2026-12-15T01:00:00.000000Z',
      ends_at: '2026-12-15T09:00:00.000000Z',
      display_status: 'SCHEDULED',
      remaining_quantity: 15,
    },
  ],
  nearby_trades: [
    {
      id: '101',
      title: '깨끗하게 세탁한 아기 내의',
      trade_type: 'SHARE',
      price: 0,
      status: 'AVAILABLE',
      region: { id: '11', code: '1168010100', name: '역삼동', level: 'DONG' },
      category_id: '2',
      representative_image: null,
      created_at: '2026-12-14T00:48:00.000000Z',
      updated_at: '2026-12-14T00:48:00.000000Z',
    },
    {
      id: '102',
      title: '보관해 둔 유모차 커버',
      trade_type: 'USED',
      price: 8000,
      status: 'AVAILABLE',
      region: { id: '11', code: '1168010100', name: '역삼동', level: 'DONG' },
      category_id: '1',
      representative_image: null,
      created_at: '2026-12-14T00:25:00.000000Z',
      updated_at: '2026-12-14T00:25:00.000000Z',
    },
  ],
};

test.describe('A04 home flow (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('renders guest home, navigates to cards/lists, and redirects protected action to login', async ({
    page,
  }) => {
    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 401,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'UNAUTHORIZED',
            message: '로그인이 필요합니다.',
            fields: [],
            action: 'LOGIN',
            context: {},
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/categories', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: { items: CATEGORIES }, meta: META }),
      });
    });

    await page.route('**/api/v1/home**', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: HOME_DATA, meta: META }),
      });
    });

    await page.route('**/api/v1/sales/801', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            ...HOME_DATA.today_sales[0],
            per_member_limit: 2,
            product: { id: '601', category_id: '3', name: '아기 블록 기본 세트', gallery: [] },
            viewer: null,
          },
          meta: META,
        }),
      });
    });

    await page.goto('/');

    await expect(page.getByTestId('home-header-login')).toBeVisible();
    await expect(page.getByTestId('home-trade-region')).toHaveText('전체 지역');
    await expect(page.getByText('아기 블록 기본 세트')).toBeVisible();
    await expect(page.getByText('24,000원')).toBeVisible();
    await expect(page.getByText('깨끗하게 세탁한 아기 내의')).toBeVisible();
    await expect(page.getByText('포근한 겨울, 순면 아기 내의')).toBeVisible();

    // 오늘 티켓팅 카드 클릭 -> 상세 이동
    await page.getByRole('link', { name: '아기 블록 기본 세트 상품 보기' }).click();
    await expect(page).toHaveURL('/ticketing/801');

    // 홈으로 복귀 후 나눔 필터 및 거래 상세 이동
    await page.goto('/');
    await page.getByTestId('home-trade-filter-share').click();
    await expect(page.getByTestId('home-trade-card')).toHaveCount(1);
    await page.getByRole('link', { name: '깨끗하게 세탁한 아기 내의 물품 보기' }).click();
    await expect(page).toHaveURL('/trades/101');

    // 홈으로 복귀 후 비회원 보호 동작(물품 등록) -> 로그인 복귀 경로 이동
    await page.goto('/');
    await page.getByTestId('home-register-cta').click();
    await expect(page).toHaveURL('/login?redirect=%2Ftrades%2Fnew');
  });

  test('renders member region and navigates directly to protected screens', async ({ page }) => {
    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: { id: '7', role: 'MEMBER', nickname: '육아친구', region: '역삼동' },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/categories', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: { items: CATEGORIES }, meta: META }),
      });
    });

    await page.route('**/api/v1/home**', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: HOME_DATA, meta: META }),
      });
    });

    await page.goto('/');

    await expect(page.getByTestId('home-member-region')).toHaveText('역삼동');
    await expect(page.getByTestId('home-trade-region')).toHaveText('역삼동');
    await expect(page.getByTestId('home-header-login')).toHaveCount(0);

    await page.getByTestId('home-register-cta').click();
    await expect(page).toHaveURL('/trades/new');

    await page.goto('/');
    await page.getByTestId('home-header-messages').click();
    await expect(page).toHaveURL('/messages');
  });

  test('renders empty home state when API returns empty lists', async ({ page }) => {
    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 401,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'UNAUTHORIZED',
            message: '로그인 필요',
            fields: [],
            action: 'LOGIN',
            context: {},
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/categories', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: { items: CATEGORIES }, meta: META }),
      });
    });

    await page.route('**/api/v1/home**', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: { today_sales: [], upcoming_sales: [], nearby_trades: [] },
          meta: META,
        }),
      });
    });

    await page.goto('/');

    await expect(page.getByTestId('home-empty')).toBeVisible();
    await expect(page.getByTestId('home-error')).toHaveCount(0);

    await page.getByRole('button', { name: '티켓팅 둘러보기' }).click();
    await expect(page).toHaveURL('/ticketing');
  });

  test('shows error state instead of empty home on failure and recovers after retry', async ({
    page,
  }) => {
    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 401,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'UNAUTHORIZED',
            message: '로그인 필요',
            fields: [],
            action: 'LOGIN',
            context: {},
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/categories', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: { items: CATEGORIES }, meta: META }),
      });
    });

    let callCount = 0;
    await page.route('**/api/v1/home**', async (route) => {
      callCount += 1;
      if (callCount === 1) {
        await route.fulfill({
          status: 500,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'INTERNAL_SERVER_ERROR',
              message: '홈 데이터를 불러오지 못했습니다.',
              fields: [],
              action: 'RETRY_LATER',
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
        body: JSON.stringify({ data: HOME_DATA, meta: META }),
      });
    });

    await page.goto('/');

    await expect(page.getByTestId('home-error')).toBeVisible();
    await expect(page.getByTestId('home-empty')).toHaveCount(0);
    await expect(page.getByText('홈 데이터를 불러오지 못했습니다.')).toBeVisible();

    await page.getByRole('button', { name: '다시 시도' }).click();
    await expect(page.getByTestId('home-error')).toHaveCount(0);
    await expect(page.getByText('아기 블록 기본 세트')).toBeVisible();
  });
});
