import { test, expect } from '@playwright/test';

// The Ledger names each feature in words. It showed the inner feature codes ("F1 Photo", 25 Nov 2026, seen in a film take).
test('the Ledger names its features without codes', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough#/ledger');
  await expect(page.locator('[data-ledger] .ledger-name')).toHaveText(
    ['Photo', 'Typed line', 'Damage note', 'Booklet', 'Your page', 'Letter', 'What else', 'Prices']);
});
