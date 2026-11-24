import { test, expect } from '@playwright/test';

// Spec A 3a, line 129: on the room screen, with no on device model, a card with the reason and the two ways on.
// "Type it in" opens the by hand form; "Use the cloud" shows only when online and cloud help is allowed.
async function firstRoom(page: import('@playwright/test').Page, device: string) {
  await page.goto(`/?fake=1&seed=walkthrough&device=${device}#/list`);
  await expect.poll(() => page.evaluate(() => (window as any).__hl.state.snap.rooms.length)).toBeGreaterThan(0);
  await page.evaluate(() => { location.hash = `#/room/${(window as any).__hl.state.snap.rooms[0].id}`; });
  await expect(page.locator('[data-screen="S4"]')).toBeVisible();
}

test('no model: the card shows its reason and Type it in opens the by hand form', async ({ page }) => {
  await firstRoom(page, 'unavailable');
  const card = page.locator('[data-state="model-missing"]');
  await expect(card).toContainText('No on device model here.');
  // On screen, not cut off by the fixed add bar.
  await expect(card).toBeInViewport({ ratio: 1 });
  await expect(card.getByRole('button')).toHaveText(['Type it in']);
  await card.getByRole('button', { name: 'Type it in', exact: true }).click();
  await expect(page).toHaveURL(/#\/item\/new/);
});

test('no model, cloud help on: both buttons show and Use the cloud opens the typed line', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough&device=unavailable&consent=yes#/list');
  await expect.poll(() => page.evaluate(() => (window as any).__hl.state.snap.rooms.length)).toBeGreaterThan(0);
  await page.evaluate(() => { location.hash = `#/room/${(window as any).__hl.state.snap.rooms[0].id}`; });
  const card = page.locator('[data-state="model-missing"]');
  await expect(card).toBeInViewport({ ratio: 1 });
  // Spec A line 129: exactly the two ways on. A third "On device model" button read as a contradiction.
  await expect(card.getByRole('button')).toHaveText(['Type it in', 'Use the cloud']);
  await card.getByRole('button', { name: 'Use the cloud', exact: true }).click();
  await expect(page).toHaveURL(/sheet=line/);
});

test('model ready: no card', async ({ page }) => {
  await firstRoom(page, 'available');
  await expect(page.locator('[data-addbar]')).toBeVisible();
  await expect(page.locator('[data-state="model-missing"]')).toHaveCount(0);
});

// With no model, "Check again" checks again and then says so by the button, and a screen reader reads it out; before,
// the press showed nothing.
test('Check again with no model says it is still missing, read out to screen readers', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough&device=unavailable#/model');
  const screen = page.locator('[data-screen="S20"]');
  const live = screen.locator('[data-live="gate-check"]');
  await expect(live).toHaveAttribute('role', 'status');
  await expect(live).toHaveText('');
  await screen.getByRole('button', { name: 'Check again', exact: true }).click();
  await expect(live).toHaveText('Checked just now: still no on device model.');
  await expect(screen.locator('[data-line="still-none"]')).toBeVisible();
  await expect(screen.locator('[data-line="still-none"]')).toHaveText('Checked just now: still no on device model.');
});
