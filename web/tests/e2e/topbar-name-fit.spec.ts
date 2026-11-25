// The app name in the top bar fits its box at 320 px and 200% text: it steps down 5% at a time (to 70% at least) while
// it would not fit, as on Android. Before, a 14 letter name ran 14 px past its box and ended 2 px from the screen edge.
import { expect, test } from '@playwright/test';

test('a long app name in the top bar fits at 320 px and 200% text', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 });
  await page.goto('/?fake=1&seed=walkthrough#/list');
  const name = page.locator('.topbar .mark-name');
  await expect(name).toBeVisible();
  await name.evaluate((el) => {
    el.textContent = 'Where Watts Go';
    const elements = [...document.querySelectorAll('body *')] as HTMLElement[];
    const sizes = elements.map((item) => parseFloat(getComputedStyle(item).fontSize));
    elements.forEach((item, i) => { if (sizes[i]) item.style.setProperty('font-size', `${sizes[i] * 2}px`, 'important'); });
    window.dispatchEvent(new Event('resize'));
  });
  await page.waitForTimeout(200);
  const m = await name.evaluate((el) => {
    const r = el.getBoundingClientRect();
    const box = el.closest('.mark')!.getBoundingClientRect();
    return { right: r.right, boxRight: box.right, edge: innerWidth - 16, scroll: el.scrollWidth, client: el.clientWidth };
  });
  expect(m.right, JSON.stringify(m)).toBeLessThanOrEqual(m.boxRight + 0.5);
  expect(m.right, JSON.stringify(m)).toBeLessThanOrEqual(m.edge + 0.5);
  expect(m.scroll, `cut with an ellipsis: ${JSON.stringify(m)}`).toBeLessThanOrEqual(m.client);
});
