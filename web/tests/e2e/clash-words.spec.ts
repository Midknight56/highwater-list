// The choice when the Google account already has a list (spec C R29, line 887: both counts and last saved dates, asked
// once). 20 Nov: on his Pixel he tapped "Use account list" without seeing that it swaps the list on the phone. Each
// button now says what it does to this device's list, and the card fits a 320 px screen.
import { expect, test } from '@playwright/test';

test('each choice says what it does to this device\'s list, with counts and dates, at 320 px', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 720 });
  await page.goto('/?fake=1&seed=walkthrough&link=collision#/more');
  const more = page.locator('[data-screen="S19"]');
  await expect(more).toBeVisible();
  await more.getByRole('button', { name: 'Account', exact: true }).click();
  await page.getByRole('button', { name: 'Link Google' }).click();
  const card = page.locator('[data-collision]');
  await expect(card).toBeVisible();
  await expect(card.getByText('This Google account already has a list.')).toBeVisible();
  await expect(card.getByText('This device\'s list is saved in Older lists. Then the account list opens.')).toBeVisible();
  await expect(card.getByText('Nothing changes. This device keeps its own list.')).toBeVisible();
  // Both rows give a count and a last saved date.
  await expect(card.locator('[data-side="device"]')).toContainText(/\d+ items?, saved /);
  await expect(card.locator('[data-side="account"]')).toContainText('3 items, saved ');
  const fit = await card.evaluate((el) => ({ sw: el.scrollWidth, cw: el.clientWidth, right: el.getBoundingClientRect().right }));
  expect(fit.sw, 'nothing in the card runs wider than the card').toBeLessThanOrEqual(fit.cw);
  expect(fit.right, 'the card stays inside the 320 px screen').toBeLessThanOrEqual(320);
});
