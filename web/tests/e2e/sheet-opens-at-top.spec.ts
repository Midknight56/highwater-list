import { test, expect } from '@playwright/test';

// A long What goes up sheet opens with its title in view and its body at the top, so the person reads what goes up
// from the start. A sheet that focused a button after the payload opened scrolled to its end (seen on 25 Nov 2026).
for (const width of [320, 390]) {
  test(`What goes up with a long text opens at its top at ${width} px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 640 });
    await page.goto('/?fake=1&seed=walkthrough#/list');
    await expect(page.locator('[data-screen="S3"]')).toBeVisible();
    await page.evaluate(() => {
      const a = (window as any).__hl;
      Object.assign(a.state.consent, { cloud_help_on: true, adult: 'yes', current_country: 'CA' });
      const long = Array.from({ length: 80 }, (_, i) => `Line ${i + 1} of the text to send.`).join('\n');
      void a.hybrid.preview.confirm(a.hybrid.preview.describe('task', 'text', { prompt: long }, 'm-a'));
    });
    const sheet = page.locator('[role="dialog"]');
    await expect(sheet.locator('[data-payload]')).toBeVisible();
    await page.waitForTimeout(300);
    const where = await sheet.evaluate((el) => {
      const title = el.querySelector('h2')!.getBoundingClientRect();
      const body = el.querySelector('.sheet-body') as HTMLElement | null;
      const scrolled = [el, body, ...el.querySelectorAll<HTMLElement>('*')].filter(Boolean).reduce((n, e) => n + (e as HTMLElement).scrollTop, 0);
      return { titleTop: title.top, titleBottom: title.bottom, innerHeight, scrolled, focus: document.activeElement?.textContent?.trim().slice(0, 20) };
    });
    expect(where.titleTop, JSON.stringify(where)).toBeGreaterThanOrEqual(0);
    expect(where.titleBottom, JSON.stringify(where)).toBeLessThanOrEqual(where.innerHeight);
    expect(where.scrolled, JSON.stringify(where)).toBe(0);
  });
}
