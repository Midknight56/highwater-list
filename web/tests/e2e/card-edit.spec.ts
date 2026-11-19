import { test, expect } from '@playwright/test';

// Spec C R41, web half (Android: CardEditTest). A card read from the booklet has a real quote, and the person edits its
// amount on S14. The quote, its hash and the booklet's own amount words stay as they were (the original text match); the
// edited amount is a separate value, the card is marked edited by the person, and both show on the card.

const quote = 'Jewelry and watches are covered up to 1,500 dollars for any one loss.';

test('R41 an edited amount stays apart from the booklet\'s own words', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough');
  await expect(page.locator('[data-screen]').first()).toBeVisible();
  await page.evaluate(async (q) => {
    const now = new Date().toISOString();
    await (window as any).__hl.repo.putCard({
      id: '00000000-0000-4000-8000-0000000004a1', schema_version: 1, kind: 'sub_limit', title: 'Jewelry', quote: q, page: 2, end_page: null, origin: 'cloud',
      source_id: 's1', source_sha256: 'src-hash', quote_sha256: 'quote-hash', amount_text: '1,500 dollars', timing_text: null,
      amount_minor: 150000, scope: 'whole_claim', item_ids: [], scope_confirmed: false, deadline_task: null, date_mode: null, days: null,
      counts_from: null, start_date: null, exact_due_date: null, in_use: false, edited: false, model: 'gemini-3.8-flash', revision: 1,
      created_at: now, updated_at: now,
    });
  }, quote);
  await page.evaluate(() => { location.hash = 'card/00000000-0000-4000-8000-0000000004a1'; });
  const s14 = page.locator('[data-screen="S14"]');
  await expect(s14).toBeVisible();
  await expect(s14.getByText('Values edited by you')).toHaveCount(0);

  await s14.locator('#camt').fill('1200');
  await expect(s14.getByText('Values edited by you')).toBeVisible();
  await expect(s14.locator('[data-quote] blockquote')).toHaveText(quote);
  await expect(s14.getByText('1,500 dollars', { exact: true })).toBeVisible();
  await s14.getByLabel('I read the quote').check();
  await s14.getByLabel('This rule applies to these items and this loss.').check();
  await s14.getByRole('button', { name: 'Use this rule' }).click();
  await expect(page.locator('[data-screen="S11"]')).toBeVisible();

  const saved = await page.evaluate(() => ((window as any).__hl.state.snap.cards as Array<Record<string, unknown>>).find((c) => c.id === '00000000-0000-4000-8000-0000000004a1'));
  expect(saved).toMatchObject({
    quote, quote_sha256: 'quote-hash', source_sha256: 'src-hash', amount_text: '1,500 dollars', page: 2, origin: 'cloud',
    amount_minor: 120000, edited: true, in_use: true,
  });

  // Back on the card: the booklet's words and the edited value both show, apart.
  await page.evaluate(() => { location.hash = 'card/00000000-0000-4000-8000-0000000004a1'; });
  await expect(s14.locator('[data-quote] blockquote')).toHaveText(quote);
  await expect(s14.getByText('1,500 dollars', { exact: true })).toBeVisible();
  await expect(s14.locator('#camt')).toHaveValue(/1,?200/);
  await expect(s14.getByText('Values edited by you')).toBeVisible();
});
