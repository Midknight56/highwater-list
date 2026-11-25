// A sheet title shrinks a word that would split (useFitWord), as the screen headings do. Before, "Walkthrough claim"
// broke as "Walkthrou / gh" at 320 px and 200% text.
import { expect, test } from '@playwright/test';

test('a sheet title never splits a word at 320 px and 200% text', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 568 });
  await page.goto('/?fake=1&seed=walkthrough#/more');
  await page.getByRole('button', { name: 'Walkthrough claim', exact: true }).click();

  const title = page.locator('[role="dialog"] h2.head-title');
  await expect(title).toBeVisible();
  await title.evaluate((el) => {
    const elements = [...document.querySelectorAll('body *')] as HTMLElement[];
    const sizes = elements.map((item) => parseFloat(getComputedStyle(item).fontSize));
    elements.forEach((item, i) => {
      if (sizes[i]) item.style.setProperty('font-size', `${sizes[i] * 2}px`, 'important');
    });
  });

  // The fit runs when the box resizes, a frame after the text grows: ask again until it has run.
  await expect.poll(() => title.evaluate((el) => {
    const node = el.firstChild!;
    const text = node.textContent ?? '';
    const split: string[] = [];
    for (const match of text.matchAll(/\S+/gu)) {
      const range = document.createRange();
      range.setStart(node, match.index!);
      range.setEnd(node, match.index! + match[0].length);
      if (new Set([...range.getClientRects()].map((rect) => Math.round(rect.top))).size > 1) split.push(match[0]);
    }
    return split;
  })).toEqual([]);
});
