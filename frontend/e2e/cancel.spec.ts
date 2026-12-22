import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-cancel',
  server_time: '2026-12-14T01:10:00.000000Z',
};

function buildOrder(overrides: Record<string, unknown> = {}) {
  return {
    id: '902',
    order_number: 'TEST-20261214-000902',
    sale_id: '801',
    product_name: '아기 블록 기본 세트',
    quantity: 1,
    unit_price: 24000,
    delivery_fee: 3000,
    total_amount: 27000,
    status: 'PAID',
    payment_status: 'SUCCEEDED',
    payment_provider: 'TOSS_TEST',
    allocation_state: 'SOLD',
    created_at: '2026-12-14T01:00:00.000000Z',
    expires_at: '2026-12-14T01:30:00.000000Z',
    paid_at: '2026-12-14T01:02:00.000000Z',
    cancelled_at: null,
    product_snapshot: {
      name: '아기 블록 기본 세트',
      model_name: 'BB-01',
      brand: '꼬물토이',
      gallery: [],
      notice_fields: [],
      seller: {
        id: '20',
        display_name: '꼬물 장난감 상점',
      },
    },
    dispatch_notice: null,
    address: null,
    latest_operation: {
      id: '1601',
      kind: 'APPROVE',
      origin: 'BUYER',
      status: 'SUCCEEDED',
      created_at: '2026-12-14T01:02:00.000000Z',
      updated_at: '2026-12-14T01:02:00.000000Z',
    },
    ...overrides,
  };
}

function buildCancelledOrder(overrides: Record<string, unknown> = {}) {
  return buildOrder({
    status: 'CANCELLED',
    payment_status: 'CANCELLED',
    allocation_state: 'RELEASED',
    cancelled_at: '2026-12-14T01:12:00.000000Z',
    cancel_origin: 'BUYER',
    latest_operation: {
      id: '1701',
      kind: 'CANCEL',
      origin: 'BUYER',
      status: 'SUCCEEDED',
      created_at: '2026-12-14T01:12:00.000000Z',
      updated_at: '2026-12-14T01:12:00.000000Z',
    },
    ...overrides,
  });
}

test.describe('order full cancellation flow (C04 -> C04CONFIRM -> C05/C06, 390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('completes full cancellation from C04 detail through C04CONFIRM dialog to C05', async ({
    page,
  }) => {
    const paidOrder = buildOrder();
    const cancelledOrder = buildCancelledOrder();
    let cancelCalls = 0;

    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: paidOrder, meta: META } }),
    );
    await page.route('**/api/v1/orders/902/cancellation', async (route) => {
      cancelCalls += 1;
      await route.fulfill({
        json: {
          data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
          meta: META,
        },
      });
    });

    await page.goto('/orders/902');
    await expect(page.getByTestId('order-cancel-button')).toBeVisible();

    await page.getByTestId('order-cancel-button').click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog).toContainText('상품 24,000원 + 배송비 3,000원');
    await expect(dialog).toContainText('테스트 취소 금액 27,000원');

    await dialog.getByRole('button', { name: '전체 취소' }).click();
    await expect(page).toHaveURL('/orders/902/cancel');
    await expect(page.getByTestId('order-cancel-completed')).toBeVisible();
    await expect(page.getByTestId('cancel-completed-badge')).toHaveText('취소 완료');
    await expect(page.getByTestId('cancel-completed-amount')).toHaveText('27,000원');
    expect(cancelCalls).toBe(1);
  });

  test('renders zero-amount internal cancellation and SYSTEM_LATE_APPROVAL result in C05', async ({
    page,
  }) => {
    const zeroPaid = buildOrder({
      id: '903',
      order_number: 'TEST-20261214-000903',
      unit_price: 0,
      delivery_fee: 0,
      total_amount: 0,
      payment_provider: 'NO_CHARGE',
    });
    const zeroCancelled = buildCancelledOrder({
      id: '903',
      order_number: 'TEST-20261214-000903',
      unit_price: 0,
      delivery_fee: 0,
      total_amount: 0,
      payment_provider: 'NO_CHARGE',
    });

    await page.route('**/api/v1/orders/903', (route) =>
      route.fulfill({ json: { data: zeroPaid, meta: META } }),
    );
    await page.route('**/api/v1/orders/903/cancellation', (route) =>
      route.fulfill({
        json: {
          data: { order: zeroCancelled, result: 'CANCELLED', next_check_after_seconds: null },
          meta: META,
        },
      }),
    );

    await page.goto('/orders/903/cancel');
    await expect(page.getByTestId('cancel-confirm-total-amount')).toHaveText(
      '0원 (결제 금액 없음)',
    );
    await page.getByTestId('cancel-confirm-submit-button').click();

    await expect(page.getByTestId('order-cancel-completed')).toBeVisible();
    await expect(page.getByTestId('cancel-completed-amount')).toHaveText('0원 (결제 없음)');
    await expect(page.getByTestId('cancel-completed-subtitle')).toContainText(
      '0원 주문이 내부 처리로 정상 취소됐습니다',
    );

    const lateCancelled = buildCancelledOrder({
      id: '904',
      order_number: 'TEST-20261214-000904',
      cancel_origin: 'SYSTEM_LATE_APPROVAL',
      latest_operation: {
        id: '1704',
        kind: 'CANCEL',
        origin: 'SYSTEM_LATE_APPROVAL',
        status: 'SUCCEEDED',
        created_at: '2026-12-14T01:35:00.000000Z',
        updated_at: '2026-12-14T01:36:00.000000Z',
      },
    });
    await page.route('**/api/v1/orders/904', (route) =>
      route.fulfill({ json: { data: lateCancelled, meta: META } }),
    );

    await page.goto('/orders/904/cancel');
    await expect(page.getByTestId('order-cancel-completed')).toBeVisible();
    await expect(page.getByTestId('cancel-completed-badge')).toHaveText('지연 승인 자동 취소');
    await expect(page.getByTestId('cancel-completed-subtitle')).toContainText(
      '결제 기한 이후 승인이 확인되어 시스템이 자동으로 전액 취소했어요',
    );
  });

  test('shows C06 rejected state without auto retry and re-submits only after dialog confirm', async ({
    page,
  }) => {
    const paidOrder = buildOrder();
    const rejectedOrder = buildOrder({
      latest_operation: {
        id: '1705',
        kind: 'CANCEL',
        origin: 'BUYER',
        status: 'FAILED',
        error_code: 'PROVIDER_REJECTED',
        created_at: '2026-12-14T01:11:00.000000Z',
        updated_at: '2026-12-14T01:11:00.000000Z',
      },
    });
    const cancelledOrder = buildCancelledOrder();
    let cancelCalls = 0;

    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: paidOrder, meta: META } }),
    );
    await page.route('**/api/v1/orders/902/cancellation', async (route) => {
      cancelCalls += 1;
      if (cancelCalls === 1) {
        await route.fulfill({
          json: {
            data: { order: rejectedOrder, result: 'CONFIRMED', next_check_after_seconds: null },
            meta: META,
          },
        });
        return;
      }
      await route.fulfill({
        json: {
          data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
          meta: META,
        },
      });
    });

    await page.goto('/orders/902/cancel');
    await page.getByTestId('cancel-confirm-submit-button').click();

    await expect(page.getByTestId('order-cancel-rejected')).toBeVisible();
    await expect(page.getByTestId('cancel-rejected-message')).toContainText(
      '기존 결제 상태가 유지됩니다',
    );
    expect(cancelCalls).toBe(1);

    await page.getByTestId('cancel-retry-button').click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    expect(cancelCalls).toBe(1);

    await dialog.getByRole('button', { name: '전체 취소' }).click();
    await expect(page.getByTestId('order-cancel-completed')).toBeVisible();
    expect(cancelCalls).toBe(2);
  });

  test('handles 202 CHECK_REQUIRED / CANCEL_UNKNOWN into C06 and resolves to C05 via ORDER-08', async ({
    page,
  }) => {
    const paidOrder = buildOrder();
    const cancelUnknownOrder = buildOrder({
      payment_status: 'CANCEL_UNKNOWN',
      requires_result_check: true,
    });
    const cancelledOrder = buildCancelledOrder();
    let cancelCalls = 0;

    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: paidOrder, meta: META } }),
    );
    await page.route('**/api/v1/orders/902/cancellation', async (route) => {
      cancelCalls += 1;
      await route.fulfill({
        status: 202,
        json: {
          data: {
            order: cancelUnknownOrder,
            result: 'CHECK_REQUIRED',
            next_check_after_seconds: 30,
          },
          meta: META,
        },
      });
    });
    await page.route('**/api/v1/orders/902/payment-result', (route) =>
      route.fulfill({
        json: {
          data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
          meta: META,
        },
      }),
    );

    await page.goto('/orders/902/cancel');
    await page.getByTestId('cancel-confirm-submit-button').click();

    await expect(page.getByTestId('order-cancel-checking')).toBeVisible();
    await expect(page.getByTestId('order-cancel-completed')).toHaveCount(0);
    await expect(page.getByTestId('cancel-confirm-submit-button')).toHaveCount(0);
    expect(cancelCalls).toBe(1);

    await page.getByTestId('cancel-recheck-button').click();
    await expect(page.getByTestId('order-cancel-completed')).toBeVisible();
    expect(cancelCalls).toBe(1);
  });

  test('blocks duplicate POST /cancellation clicks while request is in flight', async ({
    page,
  }) => {
    const paidOrder = buildOrder();
    const cancelledOrder = buildCancelledOrder();
    let cancelCalls = 0;

    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: paidOrder, meta: META } }),
    );
    await page.route('**/api/v1/orders/902/cancellation', async (route) => {
      cancelCalls += 1;
      await new Promise((resolve) => setTimeout(resolve, 250));
      await route.fulfill({
        json: {
          data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
          meta: META,
        },
      });
    });

    await page.goto('/orders/902/cancel');
    const submitButton = page.getByTestId('cancel-confirm-submit-button');
    await expect(submitButton).toBeVisible();

    await submitButton.evaluate((el) => {
      (el as HTMLButtonElement).click();
      (el as HTMLButtonElement).click();
      (el as HTMLButtonElement).click();
    });

    await expect(page.getByTestId('order-cancel-completed')).toBeVisible();
    expect(cancelCalls).toBe(1);
  });

  test('uses ORDER-08 without re-calling ORDER-09 when leaving C06 checking to /orders and returning', async ({
    page,
  }) => {
    const cancelUnknownOrder = buildOrder({
      payment_status: 'CANCEL_UNKNOWN',
      requires_result_check: true,
    });
    const cancelledOrder = buildCancelledOrder();
    let cancelCalls = 0;
    let recheckCalls = 0;

    await page.route('**/api/v1/orders/902', (route) =>
      route.fulfill({ json: { data: cancelUnknownOrder, meta: META } }),
    );
    await page.route('**/api/v1/orders/902/cancellation', async (route) => {
      cancelCalls += 1;
      await route.fulfill({ status: 500, json: { error: { code: 'UNEXPECTED' }, meta: META } });
    });
    await page.route('**/api/v1/orders/902/payment-result', async (route) => {
      recheckCalls += 1;
      if (recheckCalls === 1) {
        await route.fulfill({
          status: 202,
          json: {
            data: {
              order: cancelUnknownOrder,
              result: 'CHECK_REQUIRED',
              next_check_after_seconds: 30,
            },
            meta: META,
          },
        });
        return;
      }
      await route.fulfill({
        json: {
          data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
          meta: META,
        },
      });
    });
    await page.route('**/api/v1/me/orders*', (route) =>
      route.fulfill({
        json: {
          data: {
            items: [cancelUnknownOrder],
            page: 1,
            size: 20,
            has_next: false,
            counts: { all: 1, payment_pending: 0, paid: 1, failed: 0, expired: 0, cancelled: 0 },
          },
          meta: META,
        },
      }),
    );

    await page.goto('/orders/902/cancel');
    await expect(page.getByTestId('order-cancel-checking')).toBeVisible();
    await expect.poll(() => recheckCalls).toBe(1);

    await page.getByTestId('cancel-go-orders-button').click();
    await expect(page).toHaveURL('/orders');

    await page.goto('/orders/902/cancel');
    await expect(page.getByTestId('order-cancel-completed')).toBeVisible();
    expect(cancelCalls).toBe(0);
    expect(recheckCalls).toBe(2);
  });

  test('does not revert C05 CANCELLED view when a stale PAID/SUCCEEDED response arrives late', async ({
    page,
  }) => {
    const paidOrder = buildOrder();
    const cancelledOrder = buildCancelledOrder();

    await page.route('**/api/v1/me/orders*', (route) =>
      route.fulfill({
        json: {
          data: {
            items: [paidOrder],
            page: 1,
            size: 20,
            has_next: false,
            counts: { all: 1, payment_pending: 0, paid: 1, failed: 0, expired: 0, cancelled: 0 },
          },
          meta: META,
        },
      }),
    );
    await page.route('**/api/v1/orders/902', async (route) => {
      await route.fulfill({ json: { data: paidOrder, meta: META } });
    });
    await page.route('**/api/v1/orders/902/cancellation', async (route) => {
      await route.fulfill({
        json: {
          data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
          meta: META,
        },
      });
    });

    await page.goto('/orders');
    await expect(page.getByTestId('order-list-items')).toBeVisible();

    await page.locator('[data-order-id="902"] button').click();
    await expect(page).toHaveURL('/orders/902');
    await page.getByTestId('order-cancel-button').click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await dialog.getByRole('button', { name: '전체 취소' }).click();

    await expect(page).toHaveURL('/orders/902/cancel');
    await expect(page.getByTestId('order-cancel-completed')).toBeVisible();

    await page.getByTestId('cancel-go-orders-button').click();
    await expect(page).toHaveURL('/orders');
    await expect(page.locator('[data-order-id="902"]')).toContainText('취소');
  });
});
