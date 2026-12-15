import { expect, test } from '@playwright/test';

test('loads the built Vue application', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Wiggle Market' })).toBeVisible();
  await expect(page.getByText('프로젝트 실행 환경이 준비되었습니다.')).toBeVisible();
  expect(errors).toEqual([]);
});
