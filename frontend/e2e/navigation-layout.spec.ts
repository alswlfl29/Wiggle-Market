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

    const endMarker = page.getByTestId('long-content-end');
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
