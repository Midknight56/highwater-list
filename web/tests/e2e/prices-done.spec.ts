// The Prices header says Done with a check, as the board and the Android app do (it was Back).
import { expect, test } from '@playwright/test';

test('Prices leaves with Done, not Back', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough#/prices');
  const top = page.locator('header.topbar');
  await expect(top.getByRole('button', { name: 'Done' })).toBeVisible();
  await expect(top.getByRole('button', { name: 'Back' })).toHaveCount(0);
  await expect(top.locator('svg[data-icon="check"]')).toHaveCount(1);
  await top.getByRole('button', { name: 'Done' }).click();
  await expect(page).toHaveURL(/#\/list/);
});
