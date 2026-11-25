import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';

// What goes up shows the exact text to be sent. At 320 px and 200% text a long word (a link, an id) must wrap inside
// the box: a sideways scroll hid 284 px of the text in one app (25 Nov 2026).
test('the text to be sent wraps a long word at 320 px and 200% text', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 });
  const css = readFileSync(new URL('../../src/ui/tokens.css', import.meta.url), 'utf8');
  const long = 'https://example.test/' + 'a1b2c3d4e5'.repeat(12);
  await page.setContent(`<style>${css} html { font-size: 200%; }</style><main><pre class="quote payload" data-payload>Send ${long} now.</pre></main>`);
  const box = page.locator('[data-payload]');
  const sizes = await box.evaluate((e) => ({ scroll: e.scrollWidth, client: e.clientWidth }));
  expect(sizes.scroll, `${sizes.scroll - sizes.client} px hidden sideways`).toBeLessThanOrEqual(sizes.client);
});
