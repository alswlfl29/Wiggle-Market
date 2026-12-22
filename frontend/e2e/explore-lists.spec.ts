import { expect, test } from '@playwright/test';

const SERVER_TIME = '2026-12-14T02:00:00.000000Z';

function okResponse(data: unknown, requestId = 'req-e2e') {
  return {
    status: 200,
    contentType: 'application/json',
    body: JSON.stringify({
      data,
      meta: {
        request_id: requestId,
        server_time: SERVER_TIME,
      },
    }),
  };
}

function makeTradeItem(id: string, title: string, tradeType: 'GIVEAWAY' | 'USED', price: number) {
  return {
    id,
    title,
    trade_type: tradeType,
    price,
    status: 'AVAILABLE',
    region: { id: '301', code: '1168010100', name: '역삼동', level: 'DONG' },
    category_id: '11',
    representative_image: null,
    created_at: '2026-12-14T01:00:00.000000Z',
  };
}

function makeSaleItem(
  id: string,
  title: string,
  displayStatus: 'SCHEDULED' | 'ON_SALE' | 'SOLD_OUT' | 'ENDED' | 'RESTRICTED',
  unitPrice: number,
) {
  return {
    id,
    product_id: `p-${id}`,
    title,
    category_id: '11',
    seller: { id: '20', display_name: '봄봄키즈' },
    representative_image: null,
    unit_price: unitPrice,
    delivery_fee: 3000,
    starts_at: '2026-12-14T05:00:00.000000Z',
    ends_at: '2026-12-14T09:00:00.000000Z',
    display_status: displayStatus,
    remaining_quantity: 12,
  };
}

test.describe('A05/A06 explore lists (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('A05: supports AND filters, GIVEAWAY vs USED 0 KRW distinction, page dedupe, and back-navigation restore', async ({
    page,
  }) => {
    const requestedUrls: URL[] = [];

    await page.route('**/api/v1/categories', (route) =>
      route.fulfill(
        okResponse({
          items: [
            {
              id: '4',
              code: 'PLAY',
              name: '완구·교구',
              display_order: 1,
              children: [{ id: '11', code: 'TOY', name: '장난감', display_order: 1 }],
            },
          ],
        }),
      ),
    );

    await page.route('**/api/v1/regions*', (route) => {
      const url = new URL(route.request().url());
      if (url.searchParams.get('parent_id') === '10') {
        return route.fulfill(
          okResponse({
            items: [
              { id: '301', parent_id: '10', code: '1168010100', name: '역삼동', level: 'DONG' },
            ],
          }),
        );
      }
      return route.fulfill(
        okResponse({
          items: [
            { id: '10', parent_id: null, code: '1100000000', name: '서울특별시', level: 'SIDO' },
          ],
        }),
      );
    });

    await page.route('**/api/v1/trade-posts*', (route) => {
      const url = new URL(route.request().url());
      requestedUrls.push(url);
      const pageNum = Number(url.searchParams.get('page') ?? '1');
      const tradeType = url.searchParams.get('trade_type');
      const q = url.searchParams.get('q');

      if (q === '없는물품') {
        return route.fulfill(okResponse({ items: [], page: 1, size: 20, has_next: false }));
      }

      if (tradeType === 'USED' && pageNum === 1) {
        const items = Array.from({ length: 10 }, (_, idx) =>
          makeTradeItem(
            String(200 + idx),
            idx === 0 ? '중고 0원 유모차 커버' : `중고 유모차 아이템 ${idx}`,
            'USED',
            idx === 0 ? 0 : (idx + 1) * 3000,
          ),
        );
        return route.fulfill(okResponse({ items, page: 1, size: 20, has_next: true }));
      }

      if (tradeType === 'USED' && pageNum === 2) {
        return route.fulfill(
          okResponse({
            items: [
              // 209는 1페이지 마지막 항목과 중복 → 제거되어야 함
              makeTradeItem('209', '중복 유모차 아이템', 'USED', 30000),
              makeTradeItem('210', '2페이지 신규 유모차', 'USED', 33000),
            ],
            page: 2,
            size: 20,
            has_next: false,
          }),
        );
      }

      return route.fulfill(
        okResponse({
          items: [
            makeTradeItem('101', '깨끗하게 세탁한 아기 내의', 'GIVEAWAY', 0),
            makeTradeItem('102', '중고 0원 아기 모자', 'USED', 0),
          ],
          page: 1,
          size: 20,
          has_next: false,
        }),
      );
    });

    await page.goto('/trades');

    // 나눔(GIVEAWAY) 0원 vs 중고(USED) 0원 구분
    const initialCards = page.getByTestId('trade-list-card');
    await expect(initialCards).toHaveCount(2);
    await expect(initialCards.nth(0).getByTestId('trade-type-badge')).toHaveText('나눔');
    await expect(initialCards.nth(0).getByTestId('trade-price')).toHaveText('무료 나눔');
    await expect(initialCards.nth(1).getByTestId('trade-type-badge')).toHaveText('중고');
    await expect(initialCards.nth(1).getByTestId('trade-price')).toHaveText('0원');

    // 필터 AND 적용: 거래 유형(USED) + 상세 필터(카테고리 11, 지역 301, 가격 0~50000, 거래완료 제외)
    await page.locator('[data-trade-type-filter="USED"]').click();
    await expect(initialCards).toHaveCount(10);

    await page.getByTestId('trade-open-filter-sheet').click();
    await expect(page.locator('[data-category-id="11"]')).toHaveCount(0);
    await page.locator('[data-category-id="4"]').click();
    await expect(page.getByTestId('trade-filter-sub-categories')).toBeVisible();
    await page.locator('[data-category-id="11"]').click();
    await page.locator('[data-region-id="10"]').click();
    await page.locator('[data-region-id="301"]').click();
    await page.getByTestId('trade-min-price-input').locator('input').fill('0');
    await page.getByTestId('trade-max-price-input').locator('input').fill('50000');
    await page
      .getByTestId('trade-exclude-completed-switch')
      .locator('button, input')
      .first()
      .click();
    await page.getByTestId('trade-filter-apply').click();

    await expect(page).toHaveURL(/trade_type=USED/);
    await expect(page).toHaveURL(/category_id=11/);
    await expect(page).toHaveURL(/region_id=301/);
    await expect(page).toHaveURL(/exclude_completed=true/);

    // 다음 페이지 로드 & 중복 ID('209') 제거 확인
    await page.getByTestId('trade-list-load-more').click();
    await expect(page.getByTestId('trade-list-card')).toHaveCount(11);
    await expect(page.locator('[data-trade-id="209"]')).toHaveCount(1);
    await expect(page.locator('[data-trade-id="210"]')).toHaveCount(1);

    // 스크롤 이동 후 상세 진입 → 뒤로 가기 시 조건·목록·스크롤 복원 (추가 API 호출 없음)
    await page.evaluate(() => window.scrollTo(0, 360));
    const countBeforeDetail = requestedUrls.length;
    await page.locator('[data-trade-id="210"] a').click();
    await expect(page).toHaveURL('/trades/210');

    await page.getByRole('button', { name: '뒤로 가기' }).click();
    await expect(page).toHaveURL(/trade_type=USED/);
    await expect(page.getByTestId('trade-list-card')).toHaveCount(11);
    expect(requestedUrls.length).toBe(countBeforeDetail);

    // 빈 결과 확인 및 필터 초기화
    await page.getByTestId('trade-search-field').locator('input').fill('없는물품');
    await page.getByTestId('trade-search-field').locator('input').press('Enter');
    await expect(page.getByTestId('trade-list-empty')).toBeVisible();
  });

  test('A06: excludes region filter, drops out-of-order stale responses, and distinguishes error from empty', async ({
    page,
  }) => {
    let releaseFirstRequest!: () => void;
    const firstRequestGate = new Promise<void>((resolve) => {
      releaseFirstRequest = resolve;
    });
    let callCount = 0;
    const saleRequests: URL[] = [];

    await page.route('**/api/v1/categories', (route) =>
      route.fulfill(
        okResponse({
          items: [
            {
              id: '4',
              code: 'PLAY',
              name: '완구·교구',
              display_order: 1,
              children: [{ id: '11', code: 'TOY', name: '장난감', display_order: 1 }],
            },
          ],
        }),
      ),
    );

    await page.route('**/api/v1/sales*', async (route) => {
      const url = new URL(route.request().url());
      saleRequests.push(url);
      callCount += 1;

      if (callCount === 1) {
        // 첫 요청은 의도적으로 지연시켜 응답 역전 시나리오 검증
        await firstRequestGate;
        return route.fulfill(
          okResponse({
            items: [makeSaleItem('999', '늦게 도착한 이전 응답', 'ON_SALE', 99000)],
            page: 1,
            size: 20,
            has_next: false,
          }),
        );
      }

      if (url.searchParams.get('q') === '오류테스트') {
        return route.fulfill({
          status: 500,
          contentType: 'application/json',
          body: JSON.stringify({
            error: { code: 'INTERNAL_SERVER_ERROR', message: '서버 일시 오류', fields: [] },
            meta: { request_id: 'req-err', server_time: SERVER_TIME },
          }),
        });
      }

      return route.fulfill(
        okResponse({
          items: [makeSaleItem('801', '스팀 젖병 소독기', 'SCHEDULED', 89000)],
          page: 1,
          size: 20,
          has_next: false,
        }),
      );
    });

    await page.goto('/ticketing?region_id=301');

    // 첫 요청 완료 전에 판매 예정 필터 선택
    await page.locator('[data-sale-status-filter="SCHEDULED"]').click();
    await expect(page.getByTestId('sale-list-card')).toHaveCount(1);
    await expect(page.getByTestId('sale-list-card').first()).toContainText('스팀 젖병 소독기');

    // 지연됐던 첫 요청 해제 → 최신 결과를 덮어쓰지 않아야 함
    releaseFirstRequest();
    await page.waitForTimeout(150);
    await expect(page.getByTestId('sale-list-card')).toHaveCount(1);
    await expect(page.getByTestId('sale-list-card').first()).toContainText('스팀 젖병 소독기');

    // 모든 티켓팅 요청에 region_id/region 파라미터가 절대 포함되지 않음
    for (const reqUrl of saleRequests) {
      expect(reqUrl.searchParams.has('region_id')).toBe(false);
      expect(reqUrl.searchParams.has('region')).toBe(false);
    }

    // 조회 실패 시 빈 목록이 아닌 오류 상태가 표시됨
    await page.getByTestId('sale-search-field').locator('input').fill('오류테스트');
    await page.getByTestId('sale-search-field').locator('input').press('Enter');
    await expect(page.getByTestId('sale-list-error')).toBeVisible();
    await expect(page.getByTestId('sale-list-empty')).toHaveCount(0);
  });
});
