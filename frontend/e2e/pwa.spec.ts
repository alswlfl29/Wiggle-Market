import { expect, test } from '@playwright/test';

test('manifest와 정적 자산을 제공하고 서비스 워커가 개인 API를 캐시하지 않는다', async ({
  page,
  request,
}) => {
  const manifest = await (await request.get('/manifest.webmanifest')).json();
  expect(manifest.display).toBe('standalone');
  expect(manifest.start_url).toBe('/');
  expect((await request.get('/icon-192.png')).ok()).toBe(true);

  const sw = await (await request.get('/sw.js')).text();
  expect(sw).toContain("startsWith('/api/')");
  expect(sw).toContain("request.method !== 'GET'");

  await page.goto('/');
  await expect(page.locator('link[rel="manifest"]')).toHaveAttribute(
    'href',
    '/manifest.webmanifest',
  );
  await page.evaluate(() => navigator.serviceWorker.ready);
  const cachedUrls = await page.evaluate(async () => {
    const urls: string[] = [];
    for (const name of await caches.keys()) {
      const cache = await caches.open(name);
      urls.push(...(await cache.keys()).map((entry) => new URL(entry.url).pathname));
    }
    return urls;
  });
  expect(cachedUrls.some((path) => path.startsWith('/api/'))).toBe(false);
});

test('오프라인에서는 안내 배너를 보여주고 복귀하면 사라진다', async ({ page, context }) => {
  await page.goto('/');
  await expect(page.getByTestId('offline-banner')).toHaveCount(0);
  await context.setOffline(true);
  await expect(page.getByTestId('offline-banner')).toBeVisible();
  await context.setOffline(false);
  await expect(page.getByTestId('offline-banner')).toHaveCount(0);
});
