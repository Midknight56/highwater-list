import { expect, test } from '@playwright/test';
import type { app } from '../../src/app/core';

test('What goes up keeps both actions in view while the text scrolls', async ({ page }) => {
  const prompt = Array.from({ length: 80 }, (_, i) => 'Line ' + (i + 1) + ' of the text to send.').join('\n');
  const sheet = page.getByRole('dialog', { name: 'What goes up', exact: true });
  const body = sheet.locator('.sheet-body');
  const send = sheet.getByRole('button', { name: 'Send', exact: true });
  const notNow = sheet.getByRole('button', { name: 'Not now', exact: true });

  for (const viewport of [{ width: 1280, height: 720 }, { width: 390, height: 844 }]) {
    await test.step(viewport.width + ' by ' + viewport.height, async () => {
      await page.setViewportSize(viewport);
      await page.goto('/?fake=1&seed=walkthrough#/list');
      await expect(page.locator('[data-screen="S3"]')).toBeVisible();
      await page.evaluate((text) => {
        const shell = (window as Window & { __hl: typeof app }).__hl;
        Object.assign(shell.state.consent, { cloud_help_on: true, adult: 'yes', current_country: 'CA' });
        void shell.hybrid.preview.confirm(shell.hybrid.preview.describe('task', 'text', { prompt: text }, 'm-a'));
      }, prompt);
      await expect(sheet.locator('[data-payload]')).toContainText('Line 80 of the text to send.');
      expect(await sheet.evaluate(el => [el, ...el.querySelectorAll('*')].filter(part => part.scrollTop || part.scrollLeft).length)).toBe(0);

      const bounds = (await sheet.boundingBox())!;
      const positions = [];
      for (const action of [send, notNow]) {
        const name = await action.innerText();
        await expect(action, name + ' is clipped').toBeInViewport({ ratio: 1, timeout: 1500 });
        const box = (await action.boundingBox())!;
        expect(box.x, name + ' left edge').toBeGreaterThanOrEqual(Math.max(0, bounds.x));
        expect(box.y, name + ' top edge').toBeGreaterThanOrEqual(Math.max(0, bounds.y));
        expect(box.x + box.width, name + ' right edge').toBeLessThanOrEqual(Math.min(viewport.width, bounds.x + bounds.width));
        expect(box.y + box.height, name + ' bottom edge').toBeLessThanOrEqual(Math.min(viewport.height, bounds.y + bounds.height));
        positions.push(box);
      }

      expect(await body.evaluate(el => {
        el.scrollTop = el.scrollHeight;
        return el.scrollTop;
      })).toBeGreaterThan(0);
      expect(await Promise.all([send.boundingBox(), notNow.boundingBox()])).toEqual(positions);
      expect(await sheet.evaluate(el => el.scrollTop)).toBe(0);
      if (viewport.width === 1280) {
        await notNow.click();
        await expect(sheet).toBeHidden();
      }
    });
  }

  await test.step('480 high lets the whole box scroll', async () => {
    await page.setViewportSize({ width: 1280, height: 480 });
    await expect(notNow).not.toBeInViewport();
    await notNow.scrollIntoViewIfNeeded();
    await expect(send).toBeInViewport({ ratio: 1 });
    await expect(notNow).toBeInViewport({ ratio: 1 });
    expect(await sheet.evaluate(el => el.scrollTop)).toBeGreaterThan(0);
    expect(await body.evaluate(el => el.scrollTop)).toBe(0);
    await notNow.click();
    await expect(sheet).toBeHidden();
  });
});

