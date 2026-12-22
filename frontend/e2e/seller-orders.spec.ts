import { expect, test, type Page } from '@playwright/test';

const META = { request_id: 'req-seller-145', server_time: '2026-12-22T01:00:00Z' };
const sale = (id: number) => ({
  id: String(id),
  product_id: '601',
  category_id: '11',
  title: '아기 블록 기본 세트',
  seller: { id: '20', display_name: '시연 업체' },
  representative_image: null,
  unit_price: 24000,
  delivery_fee: 3000,
  starts_at: '2026-12-23T00:00:00Z',
  ends_at: '2026-12-24T00:00:00Z',
  display_status: 'ON_SALE',
  remaining_quantity: 4,
});
const order = (id: number, saleId: number, status = 'PAID') => ({
  id: String(id),
  order_number: `T-${id}`,
  sale_id: String(saleId),
  product_name: '아기 블록 기본 세트',
  quantity: 1,
  unit_price: 24000,
  delivery_fee: 3000,
  total_amount: 27000,
  status,
  payment_status: status === 'CANCELLED' ? 'CANCELLED' : 'SUCCEEDED',
  allocation_state: 'SOLD',
  created_at: '2026-12-11T01:03:00Z',
  expires_at: '2026-12-11T01:13:00Z',
  paid_at: '2026-12-11T01:04:00Z',
  cancelled_at: status === 'CANCELLED' ? '2026-12-12T01:00:00Z' : null,
  buyer_name_masked: '김*시',
});
const counts = (all: number) => ({
  all,
  payment_pending: 0,
  paid: all,
  failed: 0,
  expired: 0,
  cancelled: 0,
});

async function mock(page: Page) {
  const queries: URLSearchParams[] = [];
  await page.route('**/api/v1/seller/sales/**', async (route) => {
    const url = new URL(route.request().url());
    const match = url.pathname.match(/\/sales\/(\d+)\/orders(?:\/(\d+))?$/);
    if (!match) return route.fallback();
    const [, saleId, orderId] = match;
    if (saleId === '999') {
      return route.fulfill({
        status: 404,
        json: { error: { code: 'RESOURCE_NOT_FOUND', message: '없음' }, meta: META },
      });
    }
    if (orderId) {
      // 다른 판매글의 주문 ID 접근은 서버가 404로 거부한다.
      if (orderId === '9001') {
        return route.fulfill({
          status: 404,
          json: { error: { code: 'RESOURCE_NOT_FOUND', message: '없음' }, meta: META },
        });
      }
      return route.fulfill({
        json: {
          data: {
            ...order(Number(orderId), Number(saleId), orderId === '3' ? 'CANCELLED' : 'PAID'),
            product_snapshot: null,
            dispatch_notice: '12월 14일 출고 예정',
            latest_operation: null,
            recipient_masked: {
              name: '김*시',
              phone: '010-****-5678',
              region_path: '서울특별시 강남구 역삼동',
              road_address_masked: '테헤란로 ***',
              detail_address_masked: '***',
            },
          },
          meta: META,
        },
      });
    }
    queries.push(url.searchParams);
    const empty = saleId === '802' || url.searchParams.get('q') === '없음';
    const pageNo = Number(url.searchParams.get('page') || 1);
    const items = empty
      ? []
      : pageNo === 1
        ? [order(1, 801), order(2, 801), order(3, 801, 'CANCELLED')]
        : [];
    await route.fulfill({
      json: {
        data: {
          items,
          page: pageNo,
          size: 20,
          has_next: false,
          sale: sale(Number(saleId)),
          counts: saleId === '802' ? counts(0) : counts(3),
        },
        meta: META,
      },
    });
  });
  return queries;
}

test('lists orders of the selected sale, filters, and returns with context', async ({ page }) => {
  const queries = await mock(page);
  const listUrl = '/seller/sales/801/orders?return_to=%2Fseller%2Forders';
  await page.goto(listUrl);
  await expect(page.getByRole('heading', { name: '이 상품의 주문' })).toBeVisible();
  await expect(page.locator('[data-order-id]')).toHaveCount(3);
  await expect(page.getByText('주문자 김*시').first()).toBeVisible();
  await page.getByRole('searchbox').fill('T-1');
  await page.getByRole('searchbox').press('Enter');
  await expect(page).toHaveURL(/q=T-1/);
  await page.locator('[data-status="CANCELLED"]').click();
  await expect(page).toHaveURL(/status=CANCELLED/);
  await expect
    .poll(() => queries.some((q) => q.get('q') === 'T-1' && q.get('status') === 'CANCELLED'))
    .toBe(true);
  expect(queries.every((q) => !q.has('seller_id'))).toBe(true);
  await page.locator('[data-order-id="1"] button').click();
  await expect(page).toHaveURL(/\/seller\/sales\/801\/orders\/1/);
  await expect(page.getByText('010-****-5678')).toBeVisible();
  await expect(page.getByText('취소 상태', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /주문 취소|취소하기/ })).toHaveCount(0);
  await page.getByRole('button', { name: '주문 목록으로' }).click();
  await expect(page).toHaveURL(/status=CANCELLED/);
  await expect(page.locator('[data-order-id]')).toHaveCount(3);
});

test('zero orders keep the selected sale and cross-sale order access is blocked', async ({
  page,
}) => {
  await mock(page);
  await page.goto('/seller/sales/802/orders');
  await expect(page.getByText('판매글 번호 802', { exact: true })).toBeVisible();
  await expect(page.getByText('아직 주문이 없어요', { exact: true })).toBeVisible();
  await page.goto('/seller/sales/801/orders/9001');
  await expect(page.getByText('010-****-5678')).toHaveCount(0);
  await expect(page.getByText('T-9001')).toHaveCount(0);
});
