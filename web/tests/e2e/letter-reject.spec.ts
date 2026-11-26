import { test, expect, type Page } from '@playwright/test';

// Spec C R33, web half (Android: LetterRejectTest). The model's letter holds a slot the app does not know, or bare
// digits; or the person presses Stop before the letter is checked. No invalid letter is ever shown or kept, and a
// stopped answer is not saved. A good letter is kept, so the checks are not just refusing everything.

const body = (extra: string) => 'I am writing about the loss at my home. With this letter I am sending an itemized list of ' +
  `{{ITEM_COUNT}} items that were damaged or lost.\n\nThe confirmed total is {{TOTAL_CONFIRMED}}. ${extra} Please tell me ` +
  'the next steps for this claim and when an adjuster can visit.\n\nThank you for your help with this.';

type Step = { text: string } | { hang: true };
async function script(page: Page, steps: Step[]) {
  await page.evaluate((s) => { (window as any).__hl.demo.scripts.push({ match: 'F6_letter', steps: s }); }, steps);
}
const letterCalls = (page: Page) => page.evaluate(() => ((window as any).__hl.demo.calls as Array<{ feature: string }>).filter((c) => c.feature === 'F6_letter').length);

async function toLetter(page: Page) {
  await page.goto('/?fake=1&device=available&seed=walkthrough&consent=yes');
  await expect(page.locator('[data-screen]').first()).toBeVisible();
  await page.evaluate(() => { location.hash = 'letter'; });
  await expect(page.locator('[data-screen="S16"]')).toBeVisible();
}

test.describe('R33 the letter checks', () => {
  test('an unknown slot never becomes the letter: the standard letter is used and says so', async ({ page }) => {
    await toLetter(page);
    const bad = body('My claim number is {{CLAIM_NUMBER}}.');
    await script(page, [{ text: bad }, { text: bad }, { text: bad }]);
    await page.getByRole('button', { name: 'Write it' }).click();
    await expect(page.locator('[data-letter]')).toBeVisible();
    await expect(page.getByText('Used the standard letter.')).toBeVisible();
    await expect(page.locator('[data-letter]')).not.toContainText('CLAIM_NUMBER');
    expect(await letterCalls(page)).toBeGreaterThanOrEqual(1);
  });

  test('literal digits never become the letter', async ({ page }) => {
    await toLetter(page);
    const bad = body('I lost 14 items worth 2300 dollars.');
    await script(page, [{ text: bad }, { text: bad }, { text: bad }]);
    await page.getByRole('button', { name: 'Write it' }).click();
    await expect(page.getByText('Used the standard letter.')).toBeVisible();
    await expect(page.locator('[data-letter]')).not.toContainText('2300');
    await expect(page.locator('[data-letter]')).not.toContainText('14 items');
  });

  test('a checked opening is shown above the standard letter', async ({ page }) => {
    await toLetter(page);
    const opening = 'Please help me with my claim after the hurricane.';
    await script(page, [{ text: opening }]);
    await page.getByRole('button', { name: 'Write it' }).click();
    await expect(page.locator('[data-letter]')).toContainText(opening);
    await expect(page.locator('[data-letter]')).toContainText('I am writing about the loss at my home on');
    await expect(page.getByText('Used the standard letter.')).toHaveCount(0);
  });

  test('Stop before the check shows and saves no letter', async ({ page }) => {
    await toLetter(page);
    await script(page, [{ hang: true }]);
    await page.getByRole('button', { name: 'Write it' }).click();
    await expect.poll(() => letterCalls(page)).toBe(1);
    await page.locator('[data-screen="S16"]').getByRole('button', { name: 'Stop', exact: true }).click();
    await expect(page.getByRole('button', { name: 'Write it' })).toBeVisible();
    await expect(page.locator('[data-letter]')).toHaveCount(0);
    const saved = await page.evaluate(async () => {
      const store = (window as any).__hl.store;
      return { letter: (await store.get('private', 'letter')) ?? null, draft: (await store.get('private', 'letter_draft')) ?? null };
    });
    expect(saved).toEqual({ letter: null, draft: null });
  });
});
