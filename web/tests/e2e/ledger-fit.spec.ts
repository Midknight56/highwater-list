// The Ledger fits the screen: no cell or label passes the content edge (16 px from the right), at 390 and at 320 with
// the text doubled, and the page never scrolls sideways.
import { expect, test, type Page } from '@playwright/test';

async function bigText(page: Page) {
  await page.evaluate(() => {
    const els = [...document.querySelectorAll('body *')] as HTMLElement[];
    const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
    els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i] * 2}px`, 'important'); });
  });
}

async function pastTheEdge(page: Page) {
  return page.evaluate(() => {
    const width = document.documentElement.clientWidth;
    const out: string[] = [];
    if (document.documentElement.scrollWidth > width + 1) out.push(`page scrolls sideways: ${document.documentElement.scrollWidth} on ${width}`);
    for (const el of document.querySelectorAll('[data-ledger], [data-ledger] *')) {
      const r = (el as HTMLElement).getBoundingClientRect();
      if (r.width > 0 && r.right > width - 15) out.push(`${el.tagName.toLowerCase()} "${(el.textContent || '').trim().slice(0, 20)}" right ${Math.round(r.right)} of ${width}`);
    }
    return out;
  });
}

for (const [name, size, big] of [['390', { width: 390, height: 844 }, false], ['320 at 200%', { width: 320, height: 568 }, true]] as const) {
  test(`Ledger at ${name}: nothing passes the content edge`, async ({ page }) => {
    await page.setViewportSize(size);
    await page.goto('/?fake=1&seed=walkthrough#/ledger');
    await expect(page.locator('[data-ledger]')).toBeVisible();
    if (big) await bigText(page);
    expect(await pastTheEdge(page)).toEqual([]);
  });
}
