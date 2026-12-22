import { expect, test, type Page } from '@playwright/test';
const META = { request_id: 'req-seller-126', server_time: '2026-12-22T01:00:00Z' };
const makeSale = (id: number) => ({
  id: String(id),
  product_id: '601',
  category_id: '11',
  title: '같은 상품명',
  seller: { id: '20', display_name: '시연 업체' },
  representative_image: null,
  unit_price: 24000,
  delivery_fee: 3000,
  starts_at: '2026-12-23T00:00:00Z',
  ends_at: '2026-12-24T00:00:00Z',
  display_status: 'ON_SALE',
  remaining_quantity: 4,
  order_counts: {
    all: id === 801 ? 2 : 7,
    payment_pending: 1,
    paid: id === 801 ? 1 : 6,
    failed: 0,
    expired: 0,
    cancelled: 0,
  },
  question_counts: { all: 5, waiting: 2, answered: 3 },
});
async function mockSales(page: Page) {
  const queries: URLSearchParams[] = [];
  await page.route('**/api/v1/seller/sales**', async (route) => {
    const url = new URL(route.request().url());
    const match = url.pathname.match(/\/sales\/(\d+)\/(orders|questions)$/);
    if (match) {
      if (match[1] === '999') {
        await route.fulfill({
          status: 404,
          json: {
            error: { code: 'RESOURCE_NOT_FOUND', message: '접근할 수 없는 판매글' },
            meta: META,
          },
        });
      } else {
        await route.fulfill({
          json: {
            data: {
              sale: makeSale(Number(match[1])),
              counts:
                match[2] === 'orders'
                  ? { all: 0, payment_pending: 0, paid: 0, failed: 0, expired: 0, cancelled: 0 }
                  : { all: 0, waiting: 0, answered: 0 },
              items: [],
              page: 1,
              size: 1,
              has_next: false,
            },
            meta: META,
          },
        });
      }
      return;
    }
    queries.push(url.searchParams);
    const nextPage = Number(url.searchParams.get('page') || 1);
    const items =
      url.searchParams.get('q') === '없음'
        ? []
        : nextPage === 1
          ? Array.from({ length: 20 }, (_, i) => makeSale(801 + i))
          : [makeSale(821)];
    await route.fulfill({
      json: {
        data: {
          items,
          page: nextPage,
          size: 20,
          has_next: items.length === 20,
          counts: { all: 28, scheduled: 6, on_sale: 16, sold_out: 3, ended: 2, restricted: 1 },
        },
        meta: META,
      },
    });
  });
  return queries;
}
test('same names retain sale IDs, separate counts, combined question filters and return position', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  const queries = await mockSales(page);
  await page.goto('/seller/questions?q=상품&from=2026-12-01&to=2026-12-22');
  await expect(page.locator('[data-sale-id]')).toHaveCount(20);
  await page.getByRole('button', { name: '답변 대기 있음', exact: true }).click();
  await expect(page).toHaveURL(/question_filter=HAS_WAITING/);
  await expect(page.locator('[data-sale-id]')).toHaveCount(20);
  await page.getByRole('button', { name: '답변 완료 있음', exact: true }).click();
  await expect(page).toHaveURL(/question_filter=HAS_ANSWERED/);
  await expect(page.locator('[data-status=""]')).toContainText('전체 28');
  await expect(page.locator('[data-sale-id="802"]')).toContainText(
    'Q&A 5건 · 답변 대기 2건 · 답변 완료 3건',
  );
  await page.getByRole('button', { name: '더 보기', exact: true }).click();
  await expect(page.locator('[data-sale-id]')).toHaveCount(21);
  const selected = page.locator('[data-sale-id="821"] button');
  await selected.scrollIntoViewIfNeeded();
  const scroll = await page.evaluate(() => window.scrollY);
  const listUrl = page.url();
  await selected.click();
  await expect(page).toHaveURL(/\/seller\/sales\/821\/questions/);
  await expect(page.getByText('판매글 번호 821', { exact: true })).toBeVisible();
  await expect(page.getByText('아직 문의가 없어요', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: '뒤로 가기', exact: true }).click();
  await expect(page).toHaveURL(listUrl);
  await expect(page.locator('[data-sale-id]')).toHaveCount(21);
  await expect.poll(() => page.evaluate(() => window.scrollY)).toBeGreaterThan(scroll - 60);
  expect(
    queries.some(
      (q) =>
        q.get('question_filter') === 'HAS_ANSWERED' &&
        q.get('from') === '2026-11-30T15:00:00.000Z' &&
        q.get('to') === '2026-12-22T15:00:00.000Z',
    ),
  ).toBe(true);
  expect(queries.every((q) => !q.has('seller_id'))).toBe(true);
});
test('product, order and Q&A tabs navigate by sale ID and explain editing restrictions', async ({
  page,
}) => {
  await mockSales(page);
  await page.goto('/seller');
  await page.locator('[data-sale-id="801"] button').click();
  await expect(page.getByRole('dialog')).toContainText('판매 시작 전이며 주문이 없는 경우');
  await page.getByRole('button', { name: '확인', exact: true }).click();
  await page
    .getByRole('navigation', { name: '업체 관리 메뉴' })
    .getByRole('button', { name: '주문', exact: true })
    .click();
  await expect(page).toHaveURL(/\/seller\/orders$/);
  await expect(page.locator('[data-sale-id="801"]')).toContainText('주문 2건');
  await expect(page.locator('[data-sale-id="802"]')).toContainText('주문 7건');
  await page.locator('[data-sale-id="802"] button').click();
  await expect(page).toHaveURL(/\/seller\/sales\/802\/orders/);
  await expect(page.getByRole('heading', { name: '이 상품의 주문' })).toBeVisible();
  await expect(page.getByText('판매글 번호 802', { exact: true })).toBeVisible();
  await expect(page.getByText('아직 주문이 없어요', { exact: true })).toBeVisible();
  await page.goto('/seller/sales/999/orders');
  await expect(page.getByText('판매글을 확인할 수 없어요', { exact: true })).toBeVisible();
  await expect(page.getByText('같은 상품명', { exact: true })).toHaveCount(0);
});
test('320px layout, empty search, network error and permission denial stay distinct', async ({
  page,
}, testInfo) => {
  await page.setViewportSize({ width: 320, height: 740 });
  await mockSales(page);
  await page.goto('/seller/orders');
  await expect(page.locator('[data-sale-id]')).toHaveCount(20);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.screenshot({ path: testInfo.outputPath('seller-orders-320.png') });
  await page.getByRole('searchbox').fill('없음');
  await page.getByRole('searchbox').press('Enter');
  await expect(page.getByText('조건에 맞는 판매글이 없어요', { exact: true })).toBeVisible();
  await page.route('**/api/v1/seller/sales**', (route) => route.abort());
  await page.reload();
  await expect(page.getByText('목록을 불러오지 못했어요', { exact: true })).toBeVisible();
  await page.route('**/api/v1/seller/sales**', (route) =>
    route.fulfill({
      status: 403,
      json: { error: { code: 'FORBIDDEN', message: '업체 권한 없음' }, meta: META },
    }),
  );
  await page.getByRole('button', { name: '다시 시도', exact: true }).click();
  await expect(page.getByText('업체 관리 권한이 없어요', { exact: true })).toBeVisible();
  await expect(page.locator('[data-sale-id]')).toHaveCount(0);
});
