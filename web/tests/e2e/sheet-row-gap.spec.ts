import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';

test('a wrapped sheet header keeps 12 px between rows at 320 px and 200% text', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 });
  const css = readFileSync(new URL('../../src/ui/tokens.css', import.meta.url), 'utf8');
  await page.setContent(`<style>${css} html { font-size: 200%; } body { width: 320px; } :root { --bg: white; --text: black; --surface: white; --line: black; --focus: blue; }</style>
    <div class="sheet-head">
      <div class="sheet-row" data-sheet-row>
        <h2 class="title head-title">Account settings</h2>
        <span class="chip device">Online</span>
        <button class="btn small-btn" type="button">Close</button>
      </div>
    </div>`);

  const rows = await page.locator('[data-sheet-row]').evaluate((row) => {
    const children = [...row.children].map((child) => {
      const rect = child.getBoundingClientRect();
      return { top: rect.top, bottom: rect.bottom };
    });
    const rowTops = [...new Set(children.map((child) => child.top))].sort((a, b) => a - b);
    const bands = rowTops.map((top) => ({
      top,
      bottom: Math.max(...children.filter((child) => child.top === top).map((child) => child.bottom)),
    }));
    return { bands, wrapped: bands.length > 1, gap: bands.length > 1 ? bands[1].top - bands[0].bottom : 0 };
  });

  expect(rows.wrapped, 'header items should wrap to two rows').toBe(true);
  expect(rows.gap, `wrapped row gap was ${rows.gap}px`).toBeGreaterThanOrEqual(12);
});
