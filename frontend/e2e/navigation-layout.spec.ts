import { expect, test } from '@playwright/test';

const PRIMARY_TABS = [
  { key: 'home', label: '홈', path: '/' },
  { key: 'ticketing', label: '티켓팅', path: '/ticketing' },
  { key: 'trade', label: '나눔·중고', path: '/trades' },
  { key: 'messages', label: '쪽지', path: '/messages' },
  { key: 'my', label: '마이', path: '/my' },
] as const;

test.describe('mobile navigation and layout (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('navigates across all 5 primary routes with accurate active state', async ({ page }) => {
    const errors: string[] = [];
    page.on('pageerror', (error) => errors.push(error.message));

    await page.goto('/');

    const bottomNav = page.getByTestId('bottom-navigation');
    await expect(bottomNav).toBeVisible();

    for (const tab of PRIMARY_TABS) {
      await bottomNav.locator(`a[data-nav-key="${tab.key}"]`).click();
      await expect(page).toHaveURL(tab.path);

      const activeItems = bottomNav.locator('a[aria-current="page"]');
      await expect(activeItems).toHaveCount(1);
      await expect(activeItems.first()).toHaveAttribute('data-nav-key', tab.key);
    }

    expect(errors).toEqual([]);
  });

  test('keeps long content end visible above sticky action bar without overlap', async ({
    page,
  }) => {
    await page.route('**/api/v1/sales/sample-1', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            id: 'sample-1',
            product_id: '601',
            title: '아기 블록 기본 세트',
            category_id: '11',
            seller: { id: '20', display_name: '봄봄키즈' },
            unit_price: 24000,
            delivery_fee: 3000,
            starts_at: '2026-12-14T01:00:00.000000Z',
            ends_at: '2026-12-14T09:00:00.000000Z',
            display_status: 'ON_SALE',
            remaining_quantity: 28,
            per_member_limit: 2,
            dispatch_notice: '결제 완료 후 2영업일 이내 출고합니다.',
            product: {
              id: '601',
              category_id: '11',
              name: '아기 블록 기본 세트',
              model_name: 'BB-01',
              brand: '봄봄키즈',
              manufacturer: '봄봄토이',
              description_doc: {
                type: 'doc',
                content: Array.from({ length: 12 }, (_, idx) => ({
                  type: 'paragraph',
                  content: [
                    {
                      type: 'text',
                      text: `상품 안내 문단 ${idx + 1}: 긴 본문 스크롤 시 마지막 안내 영역까지 하단 고정 액션 바에 가려지지 않고 도달할 수 있어야 합니다.`,
                    },
                  ],
                })),
              },
              gallery: [],
            },
            viewer: {
              remaining_limit: 2,
              purchasable_quantity: 2,
              pending_order_ids: [],
              action: 'BUY',
              role: 'MEMBER',
            },
          },
          meta: {
            request_id: 'req-e2e-nav-1',
            server_time: '2026-12-14T01:00:00.000000Z',
          },
        }),
      });
    });

    await page.route('**/api/v1/categories', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: { items: [] },
          meta: {
            request_id: 'req-e2e-nav-cat',
            server_time: '2026-12-14T01:00:00.000000Z',
          },
        }),
      });
    });

    await page.route('**/api/v1/sales?*', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            items: [
              {
                id: 'sample-1',
                product_id: '601',
                title: '아기 블록 기본 세트',
                category_id: '11',
                seller: { id: '20', display_name: '봄봄키즈' },
                representative_image: null,
                unit_price: 24000,
                delivery_fee: 3000,
                starts_at: '2026-12-14T01:00:00.000000Z',
                ends_at: '2026-12-14T09:00:00.000000Z',
                display_status: 'ON_SALE',
                remaining_quantity: 28,
              },
            ],
            page: 1,
            size: 20,
            has_next: false,
          },
          meta: {
            request_id: 'req-e2e-nav-sales',
            server_time: '2026-12-14T01:00:00.000000Z',
          },
        }),
      });
    });

    await page.goto('/ticketing');
    await page.getByRole('link', { name: /아기 블록 기본 세트/ }).click();
    await expect(page).toHaveURL('/ticketing/sample-1');

    await expect(page.getByTestId('bottom-navigation')).toHaveCount(0);
    const stickyBar = page.getByTestId('sticky-action-bar');
    await expect(stickyBar).toBeVisible();
    await expect(stickyBar.getByRole('button', { name: '구매하기' })).toBeVisible();

    await page.evaluate(() => {
      window.scrollTo(0, document.documentElement.scrollHeight);
    });

    const endMarker = page.getByTestId('detail-content-end');
    await expect(endMarker).toBeVisible();

    const endBox = await endMarker.boundingBox();
    const stickyBox = await stickyBar.boundingBox();
    expect(endBox).not.toBeNull();
    expect(stickyBox).not.toBeNull();
    expect(endBox!.y + endBox!.height).toBeLessThanOrEqual(stickyBox!.y);

    await page.getByRole('button', { name: '뒤로 가기' }).click();
    await expect(page).toHaveURL('/ticketing');
  });

  test('supports keyboard navigation across skip link and bottom tabs', async ({ page }) => {
    await page.goto('/');

    await page.keyboard.press('Tab');
    const skipLink = page.getByRole('link', { name: '본문으로 건너뛰기' });
    await expect(skipLink).toBeFocused();

    const tradeLink = page.locator('a[data-nav-key="trade"]');
    await tradeLink.focus();
    await expect(tradeLink).toBeFocused();
    await page.keyboard.press('Enter');

    await expect(page).toHaveURL('/trades');
    await expect(tradeLink).toHaveAttribute('aria-current', 'page');
  });
});

test.describe('narrow mobile viewport (320x568)', () => {
  test.use({ viewport: { width: 320, height: 568 } });

  test('prevents horizontal overflow and preserves touch target sizes', async ({ page }) => {
    await page.goto('/ticketing');

    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth > window.innerWidth,
    );
    expect(overflow).toBe(false);

    const links = page.locator('[data-testid="bottom-navigation"] a.wm-bottom-nav__link');
    await expect(links).toHaveCount(5);

    const boxes = await Promise.all(
      Array.from({ length: 5 }, (_, index) => links.nth(index).boundingBox()),
    );

    for (let i = 0; i < boxes.length; i += 1) {
      const box = boxes[i];
      expect(box).not.toBeNull();
      expect(box!.width).toBeGreaterThanOrEqual(44);
      expect(box!.height).toBeGreaterThanOrEqual(44);
      expect(box!.x).toBeGreaterThanOrEqual(0);
      expect(box!.x + box!.width).toBeLessThanOrEqual(320.5);
      if (i > 0) {
        expect(box!.x).toBeGreaterThanOrEqual(boxes[i - 1]!.x + boxes[i - 1]!.width - 0.5);
      }
    }
  });
});
