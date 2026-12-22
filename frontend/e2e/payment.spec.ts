import { expect, test, type Page } from '@playwright/test';

const meta = { request_id: 'payment-e2e', server_time: '2099-01-01T00:00:00Z' };
const expires = '2099-01-01T00:30:00Z';
const requestUuid = '11111111-1111-4111-8111-111111111111';

function buildOrder(overrides: Record<string, unknown> = {}) {
  return {
    id: '902',
    order_number: 'TEST-902',
    sale_id: '801',
    product_name: '테스트 아기 블록',
    quantity: 1,
    unit_price: 24000,
    delivery_fee: 3000,
    total_amount: 27000,
    status: 'PAYMENT_PENDING',
    payment_status: 'READY',
    payment_provider: 'TOSS_TEST',
    allocation_state: 'HELD',
    created_at: meta.server_time,
    expires_at: expires,
    paid_at: null,
    cancelled_at: null,
    product_snapshot: null,
    dispatch_notice: null,
    address: null,
    latest_operation: null,
    ...overrides,
  };
}

function buildSession(amount = 27000) {
  return {
    order_id: '902',
    order_number: 'TEST-902',
    order_name: '테스트 아기 블록',
    amount,
    currency: 'KRW',
    provider: 'TOSS_TEST',
    success_path: '/orders/902/payment/success',
    fail_path: '/orders/902/payment/fail',
    expires_at: expires,
  };
}

async function mockTossSdk(
  page: Page,
  mode: 'success' | 'user_cancel' | 'fail_redirect',
  capturedPayloads: unknown[] = [],
) {
  await page.addInitScript(() => {
    (window as unknown as { __WM_TOSS_CLIENT_KEY__?: string }).__WM_TOSS_CLIENT_KEY__ =
      'test_ck_e2e_double';
  });
  await page.exposeFunction('__recordTossRequest', (payload: unknown) => {
    capturedPayloads.push(payload);
  });

  await page.route('https://js.tosspayments.com/**', (route) => {
    const body = `
      window.TossPayments = function () {
        return {
          ANONYMOUS: '@@ANONYMOUS',
          payment: function () {
            return {
              requestPayment: async function (payload) {
                if (typeof window.__recordTossRequest === 'function') {
                  await window.__recordTossRequest(payload);
                }
                if (${JSON.stringify(mode)} === 'user_cancel') {
                  const err = new Error('사용자가 결제창을 닫았습니다.');
                  err.code = 'USER_CANCEL';
                  throw err;
                }
                if (${JSON.stringify(mode)} === 'fail_redirect') {
                  const fail = new URL(payload.failUrl);
                  fail.searchParams.set('code', 'REJECT_CARD_COMPANY');
                  fail.searchParams.set('message', '카드사 거절');
                  fail.searchParams.set('orderId', payload.orderId);
                  window.location.assign(fail.toString());
                  return;
                }
                const success = new URL(payload.successUrl);
                success.searchParams.set('paymentKey', 'pk_test_902');
                success.searchParams.set('orderId', payload.orderId);
                success.searchParams.set('amount', String(payload.amount.value));
                window.location.assign(success.toString());
              },
            };
          },
        };
      };
      window.TossPayments.ANONYMOUS = '@@ANONYMOUS';
    `;
    return route.fulfill({ contentType: 'text/javascript', body });
  });
}

test.describe('P01/C01/C02 Toss test payment & callbacks', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('completes positive payment via Toss SDK successUrl and ORDER-06 confirmation', async ({
    page,
  }) => {
    const confirmPayloads: unknown[] = [];
    const tossPayloads: unknown[] = [];
    const readyOrder = buildOrder();
    const paidOrder = buildOrder({
      status: 'PAID',
      payment_status: 'SUCCEEDED',
      allocation_state: 'SOLD',
      paid_at: meta.server_time,
    });

    await mockTossSdk(page, 'success', tossPayloads);
    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: readyOrder, meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-session', (route) =>
      route.fulfill({ json: { data: buildSession(27000), meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-confirmation', async (route) => {
      confirmPayloads.push(route.request().postDataJSON());
      await route.fulfill({
        json: {
          data: { order: paidOrder, result: 'CONFIRMED', next_check_after_seconds: null },
          meta,
        },
      });
    });

    await page.goto('/orders/902/payment');
    await expect(page.getByTestId('payment-ready-card')).toBeVisible();
    await expect(page.getByTestId('payment-total-amount')).toHaveText('27,000원');

    await page.getByTestId('toss-pay-button').click();
    await expect(page).toHaveURL(/\/orders\/902\/payment\/success/);
    await expect(page.getByTestId('payment-callback-completed')).toBeVisible();
    expect(tossPayloads).toHaveLength(1);
    expect(confirmPayloads).toEqual([
      {
        order_number: 'TEST-902',
        payment_key: 'pk_test_902',
        amount: 27000,
      },
    ]);
  });

  test('reports USER_CANCEL to ORDER-07 and shows C02 failed card when SDK rejects', async ({
    page,
  }) => {
    const interruptionPayloads: unknown[] = [];
    const readyOrder = buildOrder();
    const failedOrder = buildOrder({
      status: 'FAILED',
      payment_status: 'FAILED',
      allocation_state: 'RELEASED',
    });

    await mockTossSdk(page, 'user_cancel');
    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: readyOrder, meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-session', (route) =>
      route.fulfill({ json: { data: buildSession(27000), meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-interruption', async (route) => {
      interruptionPayloads.push(route.request().postDataJSON());
      await route.fulfill({
        json: {
          data: { order: failedOrder, result: 'FAILED', next_check_after_seconds: null },
          meta,
        },
      });
    });

    await page.goto('/orders/902/payment');
    await page.getByTestId('toss-pay-button').click();

    await expect(page.getByTestId('payment-failed-card')).toBeVisible();
    await expect(page.getByTestId('payment-failure-subtitle')).toContainText(
      '결제창을 닫아 결제가 중단됐어요',
    );
    expect(interruptionPayloads).toEqual([{ provider_code: 'USER_CANCEL' }]);
  });

  test('handles failUrl 202 CHECK_REQUIRED into C01 and transitions to completed on ORDER-08 recheck', async ({
    page,
  }) => {
    const readyOrder = buildOrder();
    const checkingOrder = buildOrder({
      payment_status: 'APPROVAL_UNKNOWN',
      requires_result_check: true,
    });
    const paidOrder = buildOrder({
      status: 'PAID',
      payment_status: 'SUCCEEDED',
      allocation_state: 'SOLD',
      paid_at: meta.server_time,
    });
    let currentOrder = readyOrder;

    await mockTossSdk(page, 'fail_redirect');
    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: currentOrder, meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-session', (route) =>
      route.fulfill({ json: { data: buildSession(27000), meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-interruption', async (route) => {
      currentOrder = checkingOrder;
      await route.fulfill({
        status: 202,
        json: {
          data: { order: checkingOrder, result: 'CHECK_REQUIRED', next_check_after_seconds: 30 },
          meta,
        },
      });
    });
    await page.route('**/api/v1/orders/902/payment-result', (route) =>
      route.fulfill({
        json: {
          data: { order: paidOrder, result: 'CONFIRMED', next_check_after_seconds: null },
          meta,
        },
      }),
    );

    await page.goto('/orders/902/payment');
    await page.getByTestId('toss-pay-button').click();

    await expect(page).toHaveURL('/orders/902/payment?phase=checking');
    await expect(page.getByTestId('payment-checking-card')).toBeVisible();
    await expect(page.getByTestId('toss-pay-button')).toHaveCount(0);

    await page.getByTestId('recheck-payment-button').click();
    await expect(page.getByTestId('payment-completed-card')).toBeVisible();
  });

  test('blocks completion on amount tampering (client expectedSession mismatch and server 422)', async ({
    page,
  }) => {
    let confirmCalls = 0;
    await page.route('**/api/v1/orders/902/payment-confirmation', async (route) => {
      confirmCalls++;
      await route.fulfill({
        status: 422,
        json: {
          error: { code: 'PAYMENT_AMOUNT_MISMATCH', message: '결제 금액이 일치하지 않습니다.' },
          meta,
        },
      });
    });

    await page.addInitScript(() => {
      sessionStorage.setItem(
        'wm:payment:expected:902',
        JSON.stringify({
          order_id: '902',
          order_number: 'TEST-902',
          amount: 27000,
          expires_at: '2099-01-01T00:30:00Z',
        }),
      );
    });

    await page.goto('/orders/902/payment/success?paymentKey=pk_1&orderId=TEST-902&amount=1000');
    await expect(page.getByTestId('payment-callback-error')).toBeVisible();
    await expect(page.getByTestId('payment-callback-completed')).toHaveCount(0);
    expect(confirmCalls).toBe(0);

    await page.evaluate(() => sessionStorage.clear());
    await page.goto('/orders/902/payment/success?paymentKey=pk_1&orderId=TEST-902&amount=27000');
    await expect(page.getByTestId('payment-callback-error')).toBeVisible();
    await expect(page.getByTestId('payment-callback-completed')).toHaveCount(0);
    expect(confirmCalls).toBe(1);
  });

  test('rejects missing paymentKey and recovers missing path orderId via ORDER-02 UUID lookup', async ({
    page,
  }) => {
    let confirmCalls = 0;
    const interruptionPayloads: unknown[] = [];
    const readyOrder = buildOrder();
    const failedOrder = buildOrder({
      status: 'FAILED',
      payment_status: 'FAILED',
      allocation_state: 'RELEASED',
    });

    await page.route('**/api/v1/orders/902/payment-confirmation', async (route) => {
      confirmCalls++;
      await route.fulfill({ json: { data: {}, meta } });
    });

    await page.goto('/orders/902/payment/success?orderId=TEST-902&amount=27000');
    await expect(page.getByTestId('payment-callback-error')).toBeVisible();
    expect(confirmCalls).toBe(0);

    await page.route(`**/api/v1/orders/by-request/${requestUuid}`, (route) =>
      route.fulfill({
        json: {
          data: { order: readyOrder, result: 'READY', next_check_after_seconds: null },
          meta,
        },
      }),
    );
    await page.route('**/api/v1/orders/902/payment-interruption', async (route) => {
      interruptionPayloads.push(route.request().postDataJSON());
      await route.fulfill({
        json: {
          data: { order: failedOrder, result: 'FAILED', next_check_after_seconds: null },
          meta,
        },
      });
    });
    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: failedOrder, meta } }),
    );

    await page.evaluate((uuid) => {
      sessionStorage.setItem('wm:payment:last-request-id', uuid);
    }, requestUuid);

    await page.goto('/orders/payment/fail?code=USER_CANCEL');
    await expect(page).toHaveURL('/orders/902/payment?phase=failed&reason=USER_CANCEL');
    await expect(page.getByTestId('payment-failed-card')).toBeVisible();
    expect(interruptionPayloads).toEqual([{ provider_code: 'USER_CANCEL' }]);
  });

  test('skips payment-session and SDK for 0 KRW order, but charges 3,000 KRW shipping when product is 0 KRW', async ({
    page,
  }) => {
    let zeroSessionCalls = 0;
    const zeroOrder = buildOrder({
      unit_price: 0,
      delivery_fee: 0,
      total_amount: 0,
      status: 'PAID',
      payment_status: 'SUCCEEDED',
      payment_provider: 'NO_CHARGE',
      allocation_state: 'SOLD',
      paid_at: meta.server_time,
    });

    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: zeroOrder, meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-session', async (route) => {
      zeroSessionCalls++;
      await route.fulfill({ json: { data: buildSession(0), meta } });
    });

    await page.goto('/orders/902/payment');
    await expect(page.getByTestId('payment-completed-card')).toBeVisible();
    await expect(page.getByText('0원 주문이 완료됐어요')).toBeVisible();
    expect(zeroSessionCalls).toBe(0);

    await page.unroute('**/api/v1/orders/902');
    await page.unroute('**/api/v1/orders/902/payment-session');

    const tossPayloads: Array<{ amount: { value: number } }> = [];
    const shippingOnlyOrder = buildOrder({
      unit_price: 0,
      delivery_fee: 3000,
      total_amount: 3000,
      status: 'PAYMENT_PENDING',
      payment_status: 'READY',
      payment_provider: 'TOSS_TEST',
      allocation_state: 'HELD',
    });
    const paidShippingOrder = buildOrder({
      unit_price: 0,
      delivery_fee: 3000,
      total_amount: 3000,
      status: 'PAID',
      payment_status: 'SUCCEEDED',
      payment_provider: 'TOSS_TEST',
      allocation_state: 'SOLD',
      paid_at: meta.server_time,
    });

    await mockTossSdk(page, 'success', tossPayloads);
    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: shippingOnlyOrder, meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-session', (route) =>
      route.fulfill({ json: { data: buildSession(3000), meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-confirmation', (route) =>
      route.fulfill({
        json: {
          data: { order: paidShippingOrder, result: 'CONFIRMED', next_check_after_seconds: null },
          meta,
        },
      }),
    );

    await page.goto('/orders/902/payment');
    await expect(page.getByTestId('payment-ready-card')).toBeVisible();
    await expect(page.getByTestId('payment-total-amount')).toHaveText('3,000원');
    await expect(page.getByTestId('toss-pay-button')).toContainText('3,000원 테스트 카드 결제하기');

    await page.getByTestId('toss-pay-button').click();
    await expect(page.getByTestId('payment-callback-completed')).toBeVisible();
    expect(tossPayloads).toHaveLength(1);
    expect(tossPayloads[0]!.amount.value).toBe(3000);
  });

  test('auto-polls C01, recovers from temporary 503 outage, and completes B06 with delivery info', async ({
    page,
  }) => {
    let resultCalls = 0;
    const checkingOrder = buildOrder({
      payment_status: 'APPROVAL_UNKNOWN',
      requires_result_check: true,
    });
    const confirmedOrder = buildOrder({
      status: 'PAID',
      payment_status: 'SUCCEEDED',
      allocation_state: 'SOLD',
      paid_at: meta.server_time,
      dispatch_notice: '결제일 기준 2영업일 이내 출고 예정',
      address: {
        recipient_name: '김꼬물',
        phone: '010-1234-5678',
        postal_code: '06234',
        road_address: '서울특별시 강남구 테헤란로 123',
        detail_address: '101호',
        delivery_request: '문 앞에 놓아주세요',
      },
      requires_result_check: false,
    });

    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: checkingOrder, meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-result', async (route) => {
      resultCalls += 1;
      if (resultCalls === 1) {
        await route.fulfill({
          status: 202,
          json: {
            data: { order: checkingOrder, result: 'CHECK_REQUIRED', next_check_after_seconds: 1 },
            meta,
          },
        });
        return;
      }
      if (resultCalls === 2) {
        await route.fulfill({
          status: 503,
          json: {
            error: {
              code: 'SERVICE_UNAVAILABLE',
              message: '일시적으로 조회할 수 없습니다.',
            },
            meta,
          },
        });
        return;
      }
      await route.fulfill({
        status: 200,
        json: {
          data: { order: confirmedOrder, result: 'CONFIRMED', next_check_after_seconds: null },
          meta,
        },
      });
    });

    await page.goto('/orders/902/payment?phase=checking');
    await expect(page.getByTestId('payment-checking-card')).toBeVisible();
    await expect(page.getByTestId('toss-pay-button')).toHaveCount(0);

    // 2차 503 응답 후에도 확인 중 상태와 오류 안내를 유지해야 한다.
    await expect(page.getByTestId('recheck-error')).toBeVisible({ timeout: 5000 });
    await expect(page.getByTestId('payment-checking-card')).toBeVisible();
    await expect(page.getByTestId('toss-pay-button')).toHaveCount(0);

    // 3차 200 CONFIRMED 응답 후 B06 완료 및 배송 정보 표시
    await expect(page.getByTestId('payment-completed-card')).toBeVisible({ timeout: 5000 });
    await expect(page.getByTestId('payment-paid-at')).toBeVisible();
    await expect(page.getByTestId('payment-completed-delivery')).toBeVisible();

    await page.waitForTimeout(1500);
    expect(resultCalls).toBe(3);
  });

  test('stops C01 auto-polling when navigating away to /orders', async ({ page }) => {
    let resultCalls = 0;
    const checkingOrder = buildOrder({
      payment_status: 'APPROVAL_UNKNOWN',
      requires_result_check: true,
    });

    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: checkingOrder, meta } }),
    );
    await page.route('**/api/v1/orders/902/payment-result', async (route) => {
      resultCalls += 1;
      await route.fulfill({
        status: 202,
        json: {
          data: { order: checkingOrder, result: 'CHECK_REQUIRED', next_check_after_seconds: 1 },
          meta,
        },
      });
    });
    await page.route('**/api/v1/orders?*', (route) =>
      route.fulfill({
        json: {
          data: {
            items: [],
            page: 0,
            size: 20,
            total_elements: 0,
            total_pages: 0,
            has_next: false,
            counts: {
              all: 0,
              payment_pending: 0,
              paid: 0,
              failed: 0,
              expired: 0,
              cancelled: 0,
            },
          },
          meta,
        },
      }),
    );

    await page.goto('/orders/902/payment?phase=checking');
    await expect(page.getByTestId('payment-checking-card')).toBeVisible();
    await expect.poll(() => resultCalls).toBe(1);

    await page.getByRole('button', { name: '내 주문 내역' }).click();
    await expect(page).toHaveURL('/orders');

    await page.waitForTimeout(1500);
    expect(resultCalls).toBe(1);
  });
});
