import { test, expect, type Page } from '@playwright/test';

// Every route opens with the walkthrough list loaded, with no script error.
const ROUTES = ['list', 'room/00000000-0000-4000-8000-000000000102', 'doubles', 'prices', 'policy', 'page', 'booklet', 'send', 'letter', 'export', 'offer', 'more', 'model', 'up', 'ledger', 'about'];

function watch(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (e) => errors.push(`pageerror: ${e.message}`));
  page.on('console', (m) => { if (m.type() === 'error') errors.push(`console: ${m.text()}`); });
  return errors;
}

test('first open goes to the tour', async ({ page }) => {
  const errors = watch(page);
  await page.goto('/?fake=1');
  await expect(page.locator('[data-screen="S1"]')).toBeVisible();
  expect(errors).toEqual([]);
});

for (const r of ROUTES) {
  test(`route ${r} opens with no error`, async ({ page }) => {
    const errors = watch(page);
    await page.goto(`/?fake=1&seed=walkthrough#/${r}`);
    await expect(page.locator('main [data-screen]').first()).toBeVisible();
    expect(errors).toEqual([]);
  });
}
