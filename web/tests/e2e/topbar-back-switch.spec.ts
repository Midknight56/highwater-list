// The top bar switches between Back and the app name as screens change. Its hooks run on every render in the same
// order, so going to a screen with Back and back home leaves no error and the name still fits at 320 px and 200% text.
import { expect, test } from '@playwright/test';

test('the top bar switches between Back and the app name with no error', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (e) => errors.push(e.message));
  page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
  await page.setViewportSize({ width: 320, height: 640 });
  await page.goto('/?fake=1&seed=walkthrough#/list');
  const name = page.locator('.topbar .mark-name');
  await expect(name).toBeVisible();
  for (let i = 0; i < 3; i++) {
    await page.evaluate(() => { location.hash = '#/ledger'; });
    await expect(page.locator('.topbar .mark-name')).toHaveCount(0);
    await page.evaluate(() => { location.hash = '#/list'; });
    await expect(name).toBeVisible();
  }
  await name.evaluate((el) => {
    el.textContent = 'Where Watts Go';
    const elements = [...document.querySelectorAll('body *')] as HTMLElement[];
    const sizes = elements.map((item) => parseFloat(getComputedStyle(item).fontSize));
    elements.forEach((item, i) => { if (sizes[i]) item.style.setProperty('font-size', `${sizes[i] * 2}px`, 'important'); });
    window.dispatchEvent(new Event('resize'));
  });
  await expect.poll(() => name.evaluate((el) => el.getBoundingClientRect().right <= innerWidth - 16 + 0.5)).toBe(true);
  expect(errors).toEqual([]);
});
