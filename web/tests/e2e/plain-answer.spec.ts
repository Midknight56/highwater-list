// A phone model answered "1. **Circle**" and the screen showed the asterisks. A model's words are shown as plain text:
// the marks go, the words stay. The unit tests (model-words.test.ts) cover every place; these look at the screens.
import { expect, test, type Page } from '@playwright/test';

/** The fake model's next answer to a feature (the test build's fake model only). */
const plant = (page: Page, match: string, text: string) => page.evaluate(([match, text]) => {
  (window as unknown as { __hl: { demo: { scripts: unknown[] } } }).__hl.demo.scripts.push({ match, steps: [{ text }] });
}, [match, text] as const);

test.use({ viewport: { width: 390, height: 844 } });

test('Try it shows the answer without markdown marks', async ({ page }, info) => {
  await page.goto('/?fake=1&seed=walkthrough&device=available#/model');
  await expect(page.getByRole('button', { name: 'Try it' })).toBeVisible();
  await plant(page, '', '1. **Circle**\n2. *Square*');
  await page.getByRole('button', { name: 'Try it' }).click();
  const shown = page.locator('[data-try] .pre-line');
  await expect(shown).toBeVisible();
  expect(await shown.textContent()).toBe('1. Circle\n2. Square');
  await page.screenshot({ path: `test-results/plain-answer/try-it-${info.project.name}.png` });
});

test('typed line rows show names without markdown marks', async ({ page }, info) => {
  await page.goto('/?fake=1&seed=walkthrough&device=available#/room/00000000-0000-4000-8000-000000000102?sheet=line');
  const box = page.locator('[data-screen="S6"] input, [data-screen="S6"] textarea').first();
  await expect(box).toBeVisible();
  await plant(page, 'F2_line', JSON.stringify({ items: [{ name: '**kettle**', qty: 1, cat: 'other', age_years: null, room: null }] }));
  await box.fill('a kettle');
  await page.locator('[data-screen="S6"]').getByRole('button', { name: 'Add', exact: true }).click();
  const name = page.locator('[data-screen="S6"]').getByRole('textbox', { name: 'Name' });
  await expect(name).toHaveValue('kettle');
  await page.screenshot({ path: `test-results/plain-answer/typed-line-${info.project.name}.png` });
});
