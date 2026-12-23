import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-reservation',
  server_time: '2099-12-14T01:00:00.000000Z',
};

function createMemberSaleDetail(overrides: Record<string, unknown> = {}) {
  return {
    id: '801',
    product_id: '601',
    title: '아기 블록 기본 세트',
    category_id: '11',
    seller: {
      id: '20',
      display_name: '봄봄키즈',
    },
    unit_price: 24000,
    delivery_fee: 3000,
    starts_at: '2099-12-14T01:00:00.000000Z',
    ends_at: '2099-12-14T09:00:00.000000Z',
    display_status: 'ON_SALE',
    remaining_quantity: 28,
    per_member_limit: 2,
    dispatch_notice: '결제 완료 후 2영업일 이내 출고합니다.',
    product: {
      id: '601',
      category_id: '11',
      name: '아기 블록 기본 세트',
      gallery: [],
    },
    viewer: {
      remaining_limit: 2,
      purchasable_quantity: 2,
      pending_order_ids: [],
      action: 'BUY',
      role: 'MEMBER',
    },
    ...overrides,
  };
}

test.describe('ticketing B03 quantity selection and reservation flow (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('verifies min/max bounds, no hold on selection, response-loss retry with same UUID, B04 entry, and leave release + new UUID re-entry', async ({
    page,
  }) => {
    const reserveRequests: Array<{ client_request_id: string; sale_id: string; quantity: number }> =
      [];
    const releasedIds: string[] = [];
    let reserveAttempt = 0;

    await page.route('**/api/v1/sales/801', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: createMemberSaleDetail(), meta: META }),
      });
    });

    await page.route('**/api/v1/order-reservations', async (route) => {
      const body = route.request().postDataJSON() as {
        client_request_id: string;
        sale_id: string;
        quantity: number;
      };
      reserveRequests.push(body);
      reserveAttempt += 1;

      if (reserveAttempt === 1) {
        // 1차 요청 응답 유실 시뮬레이션
        await route.abort('failed');
        return;
      }

      if (reserveAttempt === 2) {
        // 동일 UUID 재시도 → 200 OK 기존 확보 반환
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({
            data: {
              id: '901',
              sale_id: body.sale_id,
              quantity: body.quantity,
              state: 'HELD',
              created_at: '2099-12-14T01:00:00.000000Z',
              expires_at: '2099-12-14T01:30:00.000000Z',
            },
            meta: META,
          }),
        });
        return;
      }

      // 이탈 해제 후 재진입 신규 확보 → 201 Created 새 확보 ID
      await route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            id: '902',
            sale_id: body.sale_id,
            quantity: body.quantity,
            state: 'HELD',
            created_at: '2099-12-14T01:05:00.000000Z',
            expires_at: '2099-12-14T01:35:00.000000Z',
          },
          meta: { ...META, server_time: '2099-12-14T01:05:00.000000Z' },
        }),
      });
    });

    await page.route('**/api/v1/order-reservations/*', async (route) => {
      const url = route.request().url();
      const id = url.split('/').pop() ?? '';
      releasedIds.push(id);
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            id,
            sale_id: '801',
            quantity: 2,
            state: 'RELEASED',
            created_at: '2099-12-14T01:00:00.000000Z',
            expires_at: '2099-12-14T01:30:00.000000Z',
          },
          meta: META,
        }),
      });
    });

    await page.goto('/ticketing/801');
    await expect(page.getByTestId('sale-primary-cta')).toHaveText('구매하기');

    // B03 바텀시트 열기 (아직 확보 요청 없음)
    await page.getByTestId('sale-primary-cta').click();
    await expect(page.getByTestId('sale-quantity-sheet')).toBeVisible();
    await expect(page.getByTestId('quantity-value')).toHaveText('1');
    await expect(page.getByTestId('quantity-decrease')).toBeDisabled();
    await expect(page.getByTestId('quantity-increase')).toBeEnabled();
    await expect(page.getByTestId('quantity-total-amount')).toContainText('27,000원');
    await expect(page.getByTestId('quantity-price-breakdown')).toContainText(
      '상품가 24,000원 + 배송비 3,000원',
    );
    await expect(page.getByTestId('quantity-hold-notice')).toContainText('확보되지 않아요');

    // 최대 수량(2)까지 증가 → + 버튼 비활성, 여전히 ORDER-10 미호출
    await page.getByTestId('quantity-increase').click();
    await expect(page.getByTestId('quantity-value')).toHaveText('2');
    await expect(page.getByTestId('quantity-decrease')).toBeEnabled();
    await expect(page.getByTestId('quantity-increase')).toBeDisabled();
    await expect(page.getByTestId('quantity-total-amount')).toContainText('51,000원');
    await expect(page.getByTestId('quantity-price-breakdown')).toContainText(
      '상품가 24,000원 × 2 + 배송비 3,000원',
    );
    expect(reserveRequests).toHaveLength(0);

    // 1차 요청 응답 유실 → 같은 요청 재시도 안내
    await page.getByTestId('quantity-submit-cta').click();
    await expect(page.getByTestId('quantity-error-alert')).toContainText('같은 요청으로 다시 시도');
    expect(reserveRequests).toHaveLength(1);

    // 2차 재시도 → 동일 client_request_id로 전송 후 B04 진입
    await page.getByTestId('quantity-submit-cta').click();
    await expect(page).toHaveURL('/ticketing/801/order');
    await expect(page.getByText('배송지 입력을 나가시겠어요?')).toHaveCount(0);
    expect(reserveRequests).toHaveLength(2);
    expect(reserveRequests[1]!.client_request_id).toBe(reserveRequests[0]!.client_request_id);

    // B04에서 확보 ID, 기한(연장 불가), 총액 확인
    await expect(page.getByTestId('reservation-id')).toHaveText('901');
    await expect(page.getByTestId('reservation-expires-at')).toContainText('연장 불가');
    await expect(page.getByTestId('reservation-total')).toContainText('51,000원');

    // 수량 변경하기로 이탈 시도 → 확인 다이얼로그에서 취소 시 B04 유지
    await page.getByTestId('change-quantity-btn').click();
    await expect(page.getByText('배송지 입력을 나가시겠어요?')).toBeVisible();
    await page.getByRole('button', { name: '계속 진행하기' }).click();
    await expect(page).toHaveURL('/ticketing/801/order');
    expect(releasedIds).toHaveLength(0);

    // 다시 이탈 시도 → 확인 시 ORDER-11 호출 후 B01+B03 복귀
    await page.getByTestId('change-quantity-btn').click();
    await page.getByRole('button', { name: '나가고 재고 해제' }).click();
    await expect(page).toHaveURL('/ticketing/801');
    expect(releasedIds).toEqual(['901']);

    // 복귀 후 B03에서 다시 확보 시 새로운 UUID로 요청
    await expect(page.getByTestId('sale-quantity-sheet')).toBeVisible();
    await page.getByTestId('quantity-submit-cta').click();
    await expect(page).toHaveURL('/ticketing/801/order');
    await expect(page.getByText('배송지 입력을 나가시겠어요?')).toHaveCount(0);
    expect(reserveRequests).toHaveLength(3);
    expect(reserveRequests[2]!.client_request_id).not.toBe(reserveRequests[0]!.client_request_id);
    await expect(page.getByTestId('reservation-id')).toHaveText('902');
  });

  test('blocks duplicate clicks while request is in-flight and handles 409 SOLD_OUT', async ({
    page,
  }) => {
    let detailCallCount = 0;
    let reserveCallCount = 0;

    await page.route('**/api/v1/sales/801', async (route) => {
      detailCallCount += 1;
      const isSecond = detailCallCount > 1;
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: createMemberSaleDetail(
            isSecond ? { display_status: 'SOLD_OUT', remaining_quantity: 0 } : {},
          ),
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/order-reservations', async (route) => {
      reserveCallCount += 1;
      await new Promise((resolve) => setTimeout(resolve, 250));
      await route.fulfill({
        status: 409,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'SOLD_OUT',
            message: '확보 가능한 재고가 부족합니다.',
            fields: [],
            action: 'RELOAD',
          },
          meta: META,
        }),
      });
    });

    await page.goto('/ticketing/801');
    await page.getByTestId('sale-primary-cta').click();
    await expect(page.getByTestId('sale-quantity-sheet')).toBeVisible();

    const submitBtn = page.getByTestId('quantity-submit-cta');
    await submitBtn.click();
    // 진행 중 중복 클릭 차단 확인
    await expect(submitBtn).toBeDisabled();
    await expect(page.getByTestId('quantity-error-alert')).toContainText('남은 재고가 부족해요');
    expect(reserveCallCount).toBe(1);
    // 재조회 후 품절 상태로 갱신되어 제출 비활성화
    await expect(page.getByTestId('quantity-disabled-reason')).toContainText('품절');
    await expect(submitBtn).toBeDisabled();
  });

  test('disables purchase entry when member remaining limit is 0', async ({ page }) => {
    await page.route('**/api/v1/sales/801', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: createMemberSaleDetail({
            viewer: {
              remaining_limit: 0,
              purchasable_quantity: 0,
              pending_order_ids: [],
              action: 'LIMIT_REACHED',
              role: 'MEMBER',
            },
          }),
          meta: META,
        }),
      });
    });

    await page.goto('/ticketing/801');
    const cta = page.getByTestId('sale-primary-cta');
    await expect(cta).toBeDisabled();
    await expect(cta).toHaveText('구매 한도 도달');
    await expect(page.getByTestId('cta-disabled-reason')).toContainText('구매 한도(2개)');
  });
});
