import { expect, test } from '@playwright/test';

test('loads the built Vue application', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.goto('/');
  await expect(page.getByTestId('home-brand').getByAltText('꼬물장터')).toBeVisible();
  await expect(page.getByRole('heading', { name: /육아용품을\s*찾아보세요/ })).toBeVisible();
  expect(errors).toEqual([]);
});
