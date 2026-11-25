// On the model screen's Try it, the time line broke inside its words at 200% text: "Took 0.0 s" read "Took 0.0" and
// "s" on two lines on web, and "To / ok / 0.0 / s" on Android at 320 dp (25 Nov 2026). The line stays whole, and moves
// under the chip when the row is too narrow for both.
import { expect, test, type Page } from '@playwright/test';

/** Each element's own text size doubled, as Android's largest text does to px sizes (as reach-320). */
async function largest(page: Page) {
  await page.evaluate(async () => {
    await document.fonts.ready;
    const els = [...document.querySelectorAll('body *')] as HTMLElement[];
    const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
    els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i]! * 2}px`, 'important'); });
    window.dispatchEvent(new Event('resize'));
  });
  await page.waitForTimeout(250);
}

for (const width of [320, 390]) {
  for (const scheme of ['light', 'dark'] as const) {
    test(`the Try it time line stays whole at ${width} px, 200% text, ${scheme}`, async ({ page }, info) => {
      test.skip(info.project.name !== 'phone', 'Phone sizes are set here.');
      await page.emulateMedia({ colorScheme: scheme });
      await page.setViewportSize({ width, height: 700 });
      await page.goto('/?fake=1&seed=walkthrough&device=available#/model');
      await expect(page.getByRole('button', { name: 'Try it' })).toBeVisible();
      // The test build's fake model takes this as its next answer.
      await page.evaluate(() => {
        (window as unknown as { __hl: { demo: { scripts: unknown[] } } }).__hl.demo.scripts.push({ match: '', steps: [{ text: 'Circle' }] });
      });
      await page.getByRole('button', { name: 'Try it' }).click();
      const time = page.locator('[data-try] .small', { hasText: /^Took/ });
      await expect(time).toBeVisible();
      await largest(page);
      const found = await time.evaluate((el) => {
        const range = document.createRange();
        range.selectNodeContents(el);
        const lines = new Set([...range.getClientRects()].map((r) => Math.round(r.top)));
        const card = el.closest('[data-try]')!.getBoundingClientRect();
        const box = el.getBoundingClientRect();
        return { lines: lines.size, inside: box.left >= card.left - 1 && box.right <= card.right + 1,
          text: (el.textContent ?? '').replace(/\u00a0/g, ' ') };
      });
      expect(found.text).toMatch(/^Took \d+\.\d s$/);
      expect({ lines: found.lines, inside: found.inside }).toEqual({ lines: 1, inside: true });
      await page.locator('[data-try]').evaluate((el) => el.scrollIntoView({ block: 'center' }));
      await page.screenshot({ path: `test-results/try-time/web-${width}-${scheme}.png` });
    });
  }
}
