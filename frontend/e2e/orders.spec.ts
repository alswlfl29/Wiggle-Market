import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-orders',
  server_time: '2026-12-14T01:10:00.000000Z',
};

function makePaidSummary(index: number) {
  const id = String(1000 + index);
  return {
    id,
    order_number: `TEST-20261214-00${id}`,
    sale_id: '801',
    product_name: `아기 블록 기본 세트 #${index}`,
    quantity: 1,
    unit_price: 24000,
    delivery_fee: 3000,
    total_amount: 27000,
    status: 'PAID',
    payment_status: 'SUCCEEDED',
    allocation_state: 'SOLD',
    created_at: '2026-12-14T00:50:00.000000Z',
    expires_at: '2026-12-14T01:20:00.000000Z',
    paid_at: '2026-12-14T00:52:00.000000Z',
    cancelled_at: null,
  };
}

const PAID_DETAIL = {
  ...makePaidSummary(8),
  product_snapshot: {
    name: '아기 블록 기본 세트 #8 (주문 스냅샷)',
    model_name: 'BB-08',
    brand: '꼬물토이',
    gallery: [],
    notice_fields: [
      { field_key: 'material', label: '재질', value: '합성수지' },
      { field_key: 'country_of_origin', label: '제조국', value: '대한민국' },
    ],
    seller: {
      id: '20',
      display_name: '꼬물 장난감 상점',
      customer_phone: '0212345678',
    },
  },
  dispatch_notice: '결제 완료 후 2영업일 이내 출고합니다.',
  address: {
    recipient_name: '김예시',
    phone: '01012345678',
    postal_code: '06236',
    road_address: '서울특별시 강남구 테헤란로 100',
    detail_address: '101동 1001호',
    delivery_request: '문 앞에 놓아 주세요.',
  },
  latest_operation: {
    id: '1608',
    kind: 'APPROVE',
    origin: 'BUYER',
    status: 'SUCCEEDED',
    created_at: '2026-12-14T00:52:00.000000Z',
    updated_at: '2026-12-14T00:52:00.000000Z',
  },
};

const UNKNOWN_DETAIL = {
  id: '901',
  order_number: 'TEST-20261214-000901',
  sale_id: '801',
  product_name: '아기 블록 기본 세트',
  quantity: 1,
  unit_price: 24000,
  delivery_fee: 3000,
  total_amount: 27000,
  status: 'PAYMENT_PENDING',
  payment_status: 'APPROVAL_UNKNOWN',
  allocation_state: 'HELD',
  created_at: '2026-12-14T01:00:00.000000Z',
  expires_at: '2026-12-14T01:30:00.000000Z',
  paid_at: null,
  cancelled_at: null,
  product_snapshot: {
    name: '아기 블록 기본 세트',
    model_name: 'BB-01',
    brand: '꼬물토이',
    gallery: [],
    notice_fields: [{ field_key: 'material', label: '재질', value: '합성수지' }],
    seller: { id: '20', display_name: '꼬물 장난감 상점' },
  },
  dispatch_notice: '결제 완료 후 2영업일 이내 출고합니다.',
  address: {
    recipient_name: '김예시',
    phone: '01012345678',
    postal_code: '06236',
    road_address: '서울특별시 강남구 테헤란로 100',
    detail_address: '101동 1001호',
    delivery_request: '문 앞에 놓아 주세요.',
  },
  latest_operation: {
    id: '1601',
    kind: 'APPROVE',
    origin: 'BUYER',
    status: 'UNKNOWN',
    created_at: '2026-12-14T01:05:00.000000Z',
    updated_at: '2026-12-14T01:05:00.000000Z',
  },
};

test.describe('my orders list and detail flow (C03/C04, 390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('preserves filter and scroll position when returning from order detail, and displays snapshot & raw address', async ({
    page,
  }) => {
    const paidItems = Array.from({ length: 12 }, (_, idx) => makePaidSummary(idx + 1));

    await page.route('**/api/v1/me/orders*', async (route) => {
      const url = new URL(route.request().url());
      const status = url.searchParams.get('status');
      const items = status === 'PAID' ? paidItems : [UNKNOWN_DETAIL, ...paidItems.slice(0, 2)];

      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            items,
            page: 1,
            size: 20,
            has_next: false,
            counts: {
              all: 13,
              payment_pending: 1,
              paid: 12,
              failed: 0,
              expired: 0,
              cancelled: 0,
            },
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/orders/1008', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: PAID_DETAIL, meta: META }),
      });
    });

    await page.goto('/orders');
    await expect(page.getByTestId('order-list-items')).toBeVisible();

    await page.locator('[data-filter-key="PAID"]').click();
    await expect(page).toHaveURL(/\/orders\?status=PAID/);
    await expect(page.locator('.wm-order-card')).toHaveCount(12);

    await page.evaluate(() => window.scrollTo(0, 720));
    const scrollBefore = await page.evaluate(() => window.scrollY);
    expect(scrollBefore).toBeGreaterThan(300);

    await page.locator('[data-order-id="1008"] button').click();
    await expect(page).toHaveURL('/orders/1008');

    await expect(page.getByTestId('order-status-title')).toHaveText('결제 완료');
    await expect(page.getByTestId('order-snapshot-name')).toHaveText(
      '아기 블록 기본 세트 #8 (주문 스냅샷)',
    );
    await expect(page.getByTestId('order-address-recipient')).toHaveText('김예시');
    await expect(page.getByTestId('order-address-phone')).toHaveText('01012345678');
    await expect(page.getByTestId('order-cancel-button')).toBeVisible();

    await page.getByRole('button', { name: '뒤로 가기' }).click();
    await expect(page).toHaveURL(/\/orders\?status=PAID/);
    await expect(page.locator('[data-filter-key="PAID"]')).toHaveAttribute(
      'data-state',
      'selected',
    );

    await expect
      .poll(async () => page.evaluate(() => window.scrollY))
      .toBeGreaterThan(scrollBefore - 80);
  });

  test('rechecks unresolved payment on detail revisit without proposing re-payment', async ({
    page,
  }) => {
    let recheckCount = 0;

    await page.route('**/api/v1/orders/901', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: UNKNOWN_DETAIL, meta: META }),
      });
    });

    await page.route('**/api/v1/orders/901/payment-result', async (route) => {
      recheckCount += 1;
      if (recheckCount === 1) {
        await route.fulfill({
          status: 202,
          contentType: 'application/json',
          body: JSON.stringify({
            data: {
              order: UNKNOWN_DETAIL,
              result: 'CHECK_REQUIRED',
              next_check_after_seconds: 15,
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
          data: {
            order: {
              ...UNKNOWN_DETAIL,
              status: 'PAID',
              payment_status: 'SUCCEEDED',
              allocation_state: 'SOLD',
              paid_at: '2026-12-14T01:10:00.000000Z',
              latest_operation: {
                id: '1601',
                kind: 'APPROVE',
                origin: 'BUYER',
                status: 'SUCCEEDED',
                created_at: '2026-12-14T01:05:00.000000Z',
                updated_at: '2026-12-14T01:10:00.000000Z',
              },
            },
            result: 'CONFIRMED',
            next_check_after_seconds: null,
          },
          meta: META,
        }),
      });
    });

    await page.goto('/orders/901');

    await expect(page.getByTestId('order-status-title')).toHaveText('결제 확인 중');
    await expect(page.getByTestId('order-unresolved-banner')).toContainText('다시 결제하지 마세요');
    await expect(page.getByTestId('order-next-check-hint')).toContainText('약 15초 후');
    await expect(page.getByTestId('order-pay-button')).toHaveCount(0);

    await page.getByTestId('order-recheck-button').click();

    await expect(page.getByTestId('order-status-title')).toHaveText('결제 완료');
    await expect(page.getByTestId('order-cancel-button')).toBeVisible();
    expect(recheckCount).toBe(2);
  });

  test('distinguishes empty list, fetch error, and other-member order forbidden state', async ({
    page,
  }) => {
    await page.route('**/api/v1/me/orders*', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            items: [],
            page: 1,
            size: 20,
            has_next: false,
            counts: { all: 0, payment_pending: 0, paid: 0, failed: 0, expired: 0, cancelled: 0 },
          },
          meta: META,
        }),
      });
    });

    await page.goto('/orders');
    await expect(page.getByTestId('order-list-empty')).toBeVisible();

    await page.route('**/api/v1/orders/999', async (route) => {
      await route.fulfill({
        status: 404,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'RESOURCE_NOT_FOUND',
            message: '주문을 찾을 수 없습니다.',
            fields: [],
            action: 'NONE',
            context: {},
          },
          meta: META,
        }),
      });
    });

    await page.goto('/orders/999');
    await expect(page.getByTestId('order-detail-forbidden')).toBeVisible();
    await expect(page.getByTestId('order-detail-forbidden')).toContainText('다른 회원의 주문');

    await page.route('**/api/v1/orders/998', async (route) => {
      await route.fulfill({
        status: 500,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'INTERNAL_SERVER_ERROR',
            message: '일시적인 오류가 발생했어요.',
            fields: [],
            action: 'RETRY_LATER',
            context: {},
          },
          meta: META,
        }),
      });
    });

    await page.goto('/orders/998');
    await expect(page.getByTestId('order-detail-error')).toBeVisible();
  });
});
