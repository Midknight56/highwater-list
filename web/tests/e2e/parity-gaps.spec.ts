import { test, expect } from '@playwright/test';

// Three screens that lacked a part iPhone and Android have: S20 "Check again" and "The model did not answer.",
// the three S23 section titles, and S4 "Not saved, retry" that runs the row's action again.
const ROOM = '00000000-0000-4000-8000-000000000101';

test('S20 Check again reads the model state again', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough&device=unavailable#/model');
  const words = page.locator('#gate-words');
  await expect(words).toBeVisible();
  const before = await words.textContent();
  await page.evaluate(() => { (window as any).__hl.demo.state = 'available'; });
  await page.getByRole('button', { name: 'Check again', exact: true }).click();
  await expect(words).not.toHaveText(before ?? '');
  await expect(page.getByRole('button', { name: 'Try it', exact: true })).toBeVisible();
});

test('S20 a device try that fails says the model did not answer', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough&device=available#/model');
  await page.evaluate(() => { const r = (window as any).__hl.hybrid.router; r.run = async () => { throw Object.assign(new Error('no'), { kind: 'device_error' }); }; });
  await page.getByRole('button', { name: 'Try it', exact: true }).click();
  await expect(page.getByRole('alert')).toHaveText('The model did not answer.');
});

test('S23 has the three section titles', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough#/about');
  for (const name of ['What it does not do', 'Where your data lives', 'The cloud']) {
    await expect(page.getByRole('heading', { name, exact: true })).toBeVisible();
  }
});

test('S4 a row that did not save shows Not saved, retry, and the retry saves it', async ({ page }) => {
  await page.goto(`/?fake=1&seed=walkthrough#/room/${ROOM}`);
  await expect(page.locator('[data-screen="S4"]')).toBeVisible();
  // A proposal (a row the model suggested, not yet kept), so the row has Keep and Drop.
  await page.evaluate((room) => (window as any).__hl.repo.addItem({ room_id: room, name: 'Retry lamp', confirmed: false }), ROOM);
  const row = page.locator('[data-item="Retry lamp"]');
  await expect(row).toBeVisible();
  const name = await row.getAttribute('data-item');
  await page.evaluate(() => {
    const repo = (window as any).__hl.repo;
    const real = repo.deleteItem.bind(repo);
    let fails = 1;
    repo.deleteItem = async (id: string) => { if (fails-- > 0) throw Object.assign(new Error('QuotaExceededError'), { name: 'QuotaExceededError' }); return real(id); };
  });
  await row.getByRole('button', { name: 'Drop', exact: true }).click();
  const retry = row.getByRole('button', { name: 'Not saved, retry', exact: true });
  await expect(retry).toBeVisible();
  await expect(page.locator('[data-retry]')).toHaveCount(1);
  await retry.click();
  await expect(page.locator(`[data-item="${name}"]`)).toHaveCount(0);
});
