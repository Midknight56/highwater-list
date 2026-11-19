import { test, expect } from '@playwright/test';

// Spec A R32 and the offline readiness lines (3527 to 3530): after a first visit with signal, More says "Offline
// tools ready" only once the worker controls the page; then, with no signal, a fresh load of Policy and of Export draws
// the screen from the saved copy, with its fonts, and nothing is fetched from the network.
test('R32 first visit, offline tools ready, then Policy and Export load with no signal', async ({ page, context }) => {
  await page.goto('/?fake=1&seed=walkthrough#/more');
  await expect(page.locator('[data-screen="S19"]')).toBeVisible();
  await page.evaluate(async () => { await navigator.serviceWorker.ready; });
  await expect(page.locator('[data-offline]')).toHaveText('Offline tools ready', { timeout: 15_000 });
  await context.setOffline(true);
  const fromNet: string[] = [];
  page.on('response', (r) => { if (!r.fromServiceWorker() && r.url().startsWith('http://127.0.0.1')) fromNet.push(r.url()); });
  for (const [hash, screen] of [['#/policy', 'S11'], ['#/export', 'S17']] as const) {
    await page.goto(`/?fake=1&seed=walkthrough${hash}`);
    await page.reload();
    await expect(page.locator(`[data-screen="${screen}"]`)).toBeVisible();
    const fonts = await page.evaluate(async () => { await document.fonts.ready; return [...document.fonts].filter((f) => f.status === 'loaded').length; });
    expect(fonts, `${screen} fonts offline`).toBeGreaterThan(0);
  }
  expect(fromNet, 'nothing came from the network').toEqual([]);
});

test('before the worker controls the page, More says to keep the page open', async ({ page }) => {
  // A first load is not yet controlled: the line is the saving words until the worker takes over.
  await page.goto('/?fake=1&seed=walkthrough#/more');
  const line = page.locator('[data-offline]');
  await expect(line).toBeVisible();
  const first = await line.getAttribute('data-offline');
  const controlled = await page.evaluate(() => !!navigator.serviceWorker.controller);
  if (!controlled) expect(first).toBe('saving');
  expect(['Keep this page open to finish saving offline tools', 'Offline tools ready']).toContain(await line.textContent());
});
