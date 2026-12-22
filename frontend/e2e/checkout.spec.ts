import { expect, test, type Page } from '@playwright/test';

const meta = { request_id: 'checkout-test', server_time: '2099-01-01T00:00:00Z' };
const expires = '2099-01-01T00:30:00Z';
const reservationUuid = '11111111-1111-4111-8111-111111111111';
function result(total = 27000, status = total === 0 ? 'PAID' : 'PAYMENT_PENDING') {
  return {
    order: {
      id: '902',
      order_number: 'TEST-902',
      sale_id: '801',
      product_name: '테스트 상품',
      quantity: 1,
      unit_price: total === 0 ? 0 : 24000,
      delivery_fee: total === 0 ? 0 : 3000,
      total_amount: total,
      status,
      payment_status: status === 'PAID' ? 'SUCCEEDED' : 'READY',
      allocation_state: status === 'PAID' ? 'SOLD' : 'HELD',
      created_at: meta.server_time,
      expires_at: expires,
      paid_at: status === 'PAID' ? meta.server_time : null,
      cancelled_at: null,
      product_snapshot: null,
      dispatch_notice: null,
      address: null,
      latest_operation: null,
    },
    result: total === 0 ? 'NO_CHARGE' : 'READY',
    next_check_after_seconds: null,
  };
}
async function seed(page: Page, unitPrice = 24000, fee = 3000, deadline = expires) {
  await page.addInitScript(
    ({ unitPrice, fee, deadline, reservationUuid }) => {
      if (!sessionStorage.getItem('wm:active-order-reservation')) {
        sessionStorage.setItem(
          'wm:active-order-reservation',
          JSON.stringify({
            reservation: {
              id: '901',
              sale_id: '801',
              quantity: 1,
              state: 'HELD',
              created_at: '2099-01-01T00:00:00Z',
              expires_at: deadline,
            },
            sale: {
              id: '801',
              title: '테스트 상품',
              unit_price: unitPrice,
              delivery_fee: fee,
              per_member_limit: 2,
              remaining_quantity: 5,
            },
            server_time_offset_ms: Date.parse('2099-01-01T00:00:00Z') - Date.now(),
          }),
        );
        sessionStorage.setItem('test-reservation-uuid', reservationUuid);
      }
    },
    { unitPrice, fee, deadline, reservationUuid },
  );
  await page.route('https://t1.kakaocdn.net/**', (route) =>
    route.fulfill({
      contentType: 'text/javascript',
      body: `window.kakao = { Postcode: class { constructor(options) { this.options = options; } embed(el) { const b = document.createElement('button'); b.textContent = '테스트 도로명 선택'; b.onclick = () => this.options.oncomplete({roadAddress: '서울특별시 강남구 테헤란로 212', zonecode: '06220'}); el.append(b); } } };`,
    }),
  );
  await page.route('**/api/v1/orders/902', (route) =>
    route.fulfill({ json: { data: result(unitPrice + fee).order, meta } }),
  );
  await page.goto('/ticketing/801/order');
}
async function fill(page: Page) {
  await page.getByLabel('받는 분', { exact: false }).fill('테스트 수령인');
  await page.getByLabel('휴대전화', { exact: false }).fill('010-0000-0000');
  await page.getByRole('button', { name: '도로명 주소 검색', exact: true }).click();
  await page.getByRole('button', { name: '테스트 도로명 선택' }).click();
}
async function confirm(page: Page) {
  await page.getByTestId('shipping-next').click();
  await page.getByLabel('주문 내용 확인 및 필수 동의').check();
}

test.describe('B04/B05 checkout (API and address provider doubles)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('validates input, keeps draft on address cancel and browser back, requires consent and uses a separate UUID', async ({
    page,
  }) => {
    const requests: Record<string, unknown>[] = [];
    let releases = 0;
    await page.route('**/api/v1/order-reservations/901', async (route) => {
      releases++;
      await route.fulfill({ json: { data: {}, meta } });
    });
    await page.route('**/api/v1/orders', async (route) => {
      requests.push(route.request().postDataJSON());
      await route.fulfill({ status: 201, json: { data: result(), meta } });
    });
    await seed(page);
    await page.getByTestId('shipping-next').click();
    await expect(page.getByText('받는 분 이름을 1~100자로 입력해 주세요.')).toBeVisible();
    await fill(page);
    await page.getByLabel('상세 주소 (선택)').fill('테스트 상세');
    await page.getByRole('button', { name: '도로명 주소 검색', exact: true }).click();
    await page.getByRole('button', { name: '주소 검색 닫기', exact: true }).click();
    await expect(page.getByLabel('기본 주소')).toHaveValue('서울특별시 강남구 테헤란로 212');
    await page.getByTestId('shipping-next').click();
    await expect(page.getByTestId('order-submit')).toBeDisabled();
    await page.goBack();
    await expect(page.getByLabel('상세 주소 (선택)')).toHaveValue('테스트 상세');
    await confirm(page);
    await expect(page.getByTestId('reservation-countdown')).toContainText('29:');
    await page.getByTestId('order-submit').dblclick();
    await expect(page).toHaveURL('/orders/902/payment');
    expect(requests).toHaveLength(1);
    expect(requests[0]).toMatchObject({
      reservation_id: '901',
      sale_id: '801',
      quantity: 1,
      order_agreed: true,
    });
    expect(requests[0]!.client_request_id).not.toBe(reservationUuid);
    expect(requests[0]).not.toHaveProperty('total_amount');
    expect(releases).toBe(0);
    const storage = await page.evaluate(() => JSON.stringify(sessionStorage));
    expect(storage).not.toContain('테스트 수령인');
    expect(storage).not.toContain('테스트 상세');
  });

  for (const [price, fee, path] of [
    [0, 0, '/orders/902'],
    [0, 3000, '/orders/902/payment'],
  ] as const) {
    test(`branches using server order total for product ${price} + shipping ${fee}`, async ({
      page,
    }) => {
      await page.route('**/api/v1/orders', (route) =>
        route.fulfill({ status: 201, json: { data: result(price + fee), meta } }),
      );
      await seed(page, price, fee);
      await fill(page);
      await confirm(page);
      await page.getByTestId('order-submit').click();
      await expect(page).toHaveURL(path);
    });
  }

  test('uses the server result rather than the displayed estimate and skips payment for a confirmed zero total', async ({
    page,
  }) => {
    await page.route('**/api/v1/orders', (route) =>
      route.fulfill({ status: 201, json: { data: result(0), meta } }),
    );
    await seed(page);
    await fill(page);
    await confirm(page);
    await expect(page.getByTestId('order-submit')).toContainText('27,000원');
    await page.getByTestId('order-submit').click();
    await expect(page).toHaveURL('/orders/902');
  });

  test('lost response recovers by UUID and never POSTs again on a failed lookup; explicit retry keeps UUID and payload', async ({
    page,
  }) => {
    const bodies: unknown[] = [];
    const ids: string[] = [];
    await page.route('**/api/v1/orders', async (route) => {
      bodies.push(route.request().postDataJSON());
      if (bodies.length === 1) await route.abort();
      else await route.fulfill({ status: 200, json: { data: result(), meta } });
    });
    await page.route('**/api/v1/orders/by-request/*', async (route) => {
      ids.push(route.request().url().split('/').pop()!);
      await route.fulfill({
        status: 404,
        json: { error: { code: 'ORDER_REQUEST_NOT_FOUND', message: '없음' }, meta },
      });
    });
    await seed(page);
    await fill(page);
    await confirm(page);
    await page.getByTestId('order-submit').click();
    await expect(page.getByTestId('checkout-error')).toContainText('아직 조회되지');
    expect(bodies).toHaveLength(1);
    expect(ids[0]).toBe((bodies[0] as { client_request_id: string }).client_request_id);
    await expect(page.getByLabel('주문 내용 확인 및 필수 동의')).toBeDisabled();
    await page.getByTestId('order-submit').click();
    await expect(page).toHaveURL('/orders/902/payment');
    expect(bodies[0]).toEqual(bodies[1]);
  });

  test('keeps unknown UUID over reload and recovers an existing order even after the reservation deadline', async ({
    page,
  }) => {
    let posts = 0;
    let lookups = 0;
    await page.route('**/api/v1/orders', async (route) => {
      posts++;
      await route.abort();
    });
    await page.route('**/api/v1/orders/by-request/*', async (route) => {
      lookups++;
      if (lookups === 1) await route.abort();
      else await route.fulfill({ json: { data: result(), meta } });
    });
    await seed(page);
    await fill(page);
    await confirm(page);
    await page.getByTestId('order-submit').click();
    await expect.poll(() => lookups).toBe(1);
    await expect(page.getByTestId('recover-order')).toBeEnabled();
    await page.evaluate(() => {
      const s = JSON.parse(sessionStorage.getItem('wm:active-order-reservation')!);
      s.server_time_offset_ms = Date.parse('2099-01-01T00:31:00Z') - Date.now();
      sessionStorage.setItem('wm:active-order-reservation', JSON.stringify(s));
    });
    await page.reload();
    await expect(page).toHaveURL('/orders/902/payment');
    expect(posts).toBe(1);
    expect(lookups).toBe(2);
  });

  for (const code of [
    'INVALID_INPUT',
    'RESERVATION_EXPIRED',
    'RESERVATION_MISMATCH',
    'PAYMENT_AMOUNT_MISMATCH',
  ]) {
    test(`preserves draft and reports ${code}`, async ({ page }) => {
      let posts = 0;
      await page.route('**/api/v1/orders', async (route) => {
        posts++;
        await route.fulfill({
          status: code === 'INVALID_INPUT' ? 400 : code === 'PAYMENT_AMOUNT_MISMATCH' ? 422 : 409,
          json: {
            error: {
              code,
              message: `테스트 오류 ${code}`,
              fields:
                code === 'INVALID_INPUT'
                  ? [
                      {
                        field: 'address.phone',
                        code: 'INVALID_FORMAT',
                        message: '연락처를 확인해 주세요.',
                      },
                    ]
                  : [],
            },
            meta,
          },
        });
      });
      await seed(page);
      await fill(page);
      await confirm(page);
      await page.getByTestId('order-submit').click();
      await expect(page.getByTestId('checkout-error')).toContainText(code);
      expect(posts).toBe(1);
      await page.getByRole('button', { name: '배송지 수정', exact: true }).click();
      await expect(page.getByLabel('받는 분')).toHaveValue('테스트 수령인');
      if (code === 'INVALID_INPUT')
        await expect(page.getByText('연락처를 확인해 주세요.')).toBeVisible();
    });
  }

  test('expired hold retains fields and blocks submission', async ({ page }) => {
    await seed(page, 24000, 3000, '2098-12-31T23:59:00Z');
    await expect(page.getByTestId('reservation-expired-banner')).toBeVisible();
    await expect(page.getByTestId('shipping-next')).toBeDisabled();
  });
});
