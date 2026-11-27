import { expect, test } from '@playwright/test';

test('the first screen and model settings open while the browser model check hangs', async ({ page }) => {
  await page.addInitScript(() => {
    Object.defineProperty(globalThis, 'LanguageModel', {
      value: {
        availability: () => new Promise(() => {}),
        create: () => new Promise(() => {}),
      },
    });
  });

  await page.goto('/', { waitUntil: 'commit' });
  await expect(page.getByRole('heading', { name: 'Storm hit your home?' })).toBeVisible({ timeout: 1500 });
  await page.getByRole('button', { name: 'Skip', exact: true }).click();
  await page.getByRole('button', { name: 'Start my list' }).click();
  await page.getByRole('button', { name: 'More', exact: true }).click();
  await page.getByRole('button', { name: 'On device model', exact: true }).click();

  const checking = page.getByText('Checking the on device model.', { exact: true });
  const getModel = page.getByRole('button', { name: 'Get the model', exact: true });
  const tryModel = page.getByRole('button', { name: 'Try it', exact: true });
  const retry = page.getByRole('button', { name: 'Check again', exact: true });
  await expect(checking).toBeVisible();
  await expect(getModel).toHaveCount(0);
  await expect(tryModel).toHaveCount(0);

  await expect(retry).toBeVisible();
  await retry.click();
  await expect(checking).toBeVisible();
  await expect(getModel).toHaveCount(0);
  await expect(tryModel).toHaveCount(0);
});
