import { test, expect } from '@playwright/test';

// What goes up offers "Do not ask again" only where the kit says the app allows it (desc.canRemember). Before, the
// sheet showed the box for every text ask, and a saved yes then let a queued job send without the sheet.
test('the sheet shows no Do not ask again for a feature the app does not allow', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough#/');
  await expect(page.locator('[data-screen="S3"]')).toBeVisible();
  await page.evaluate(() => {
    const a = (window as any).__hl;
    Object.assign(a.state.consent, { cloud_help_on: true, adult: 'yes', current_country: 'CA' });
    void a.hybrid.preview.confirm(a.hybrid.preview.describe('F1_photo', 'text', { prompt: 'Example text to send.' }, 'm-a'));
  });
  const sheet = page.locator('[data-preview]');
  await expect(sheet).toBeVisible();
  await expect(sheet.locator('[data-payload]')).toHaveText('Example text to send.');
  await expect(sheet.getByText('Do not ask again', { exact: false })).toHaveCount(0);
});

// Typed text features may offer it (the app's design).
test('the sheet offers Do not ask again for a typed line', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough#/');
  await expect(page.locator('[data-screen="S3"]')).toBeVisible();
  await page.evaluate(() => {
    const a = (window as any).__hl;
    Object.assign(a.state.consent, { cloud_help_on: true, adult: 'yes', current_country: 'CA' });
    void a.hybrid.preview.confirm(a.hybrid.preview.describe('F2_line', 'text', { prompt: 'Example text to send.' }, 'm-a'));
  });
  await expect(page.locator('[data-preview]').getByText('Do not ask again', { exact: false })).toHaveCount(1);
});
