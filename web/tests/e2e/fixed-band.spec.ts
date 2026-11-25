import { test, expect, type Page } from '@playwright/test';

// A list row must never show through between a fixed bar and the tab bar, and the last row must scroll fully above
// the bars (lead review 18 Nov: "Floor lamp $50.00" was cut through between the add bar and the tab bar on S4).
async function room(page: Page) {
  await page.goto('/?fake=1&seed=walkthrough&device=available#/list');
  await expect.poll(() => page.evaluate(() => (window as any).__hl.state.snap.rooms.length)).toBeGreaterThan(0);
  // A long room: 10 more rows, so rows scroll past the bars at every height.
  await page.evaluate(async () => {
    const app = (window as any).__hl; const id = app.state.snap.rooms[0].id;
    for (let i = 1; i <= 10; i++) await app.repo.addItem({ room_id: id, name: `Box ${i}`, qty: 1, confirmed: true, damage_state: 'damaged', unit_price_minor: 1000 * i, price_state: 'confirmed' });
    location.hash = `#/room/${id}`;
  });
  await expect(page.locator('[data-screen="S4"] [role="list"] [role="listitem"]').first()).toBeVisible();
}

/** Rows whose box crosses the band between the add bar's bottom and the tab bar's top (where nothing covers them). */
async function rowsInBand(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const bar = document.querySelector('[data-addbar]')!.getBoundingClientRect();
    const tabs = document.querySelector('.tabbar')!.getBoundingClientRect();
    if (tabs.top - bar.bottom < 1) return [];
    return [...document.querySelectorAll('[data-screen="S4"] [role="listitem"]')]
      .filter((r) => { const b = r.getBoundingClientRect(); return b.bottom > bar.bottom + 0.5 && b.top < tabs.top - 0.5; })
      .map((r) => `scroll ${Math.round(scrollY)}, band ${Math.round(bar.bottom)} to ${Math.round(tabs.top)}: ${(r.textContent ?? '').trim().slice(0, 30)}`);
  });
}

test('S4: no row shows between the add bar and the tab bar, and the last row scrolls fully above them', async ({ page }, info) => {
  test.skip(info.project.name !== 'phone', 'the tab bar sits at the bottom only on a phone');
  await room(page);
  const hits: string[] = [];
  const max = await page.evaluate(() => document.scrollingElement!.scrollHeight - window.innerHeight);
  for (let y = 0; y <= max + 4; y += 4) {
    await page.evaluate((v) => window.scrollTo(0, v), y);
    hits.push(...(await rowsInBand(page)));
  }
  expect(hits.slice(0, 3), 'rows seen in the band').toEqual([]);
  await page.evaluate(() => window.scrollTo(0, document.scrollingElement!.scrollHeight));
  const gap = await page.evaluate(() => {
    const rows = document.querySelectorAll('[data-screen="S4"] [role="listitem"]');
    const last = rows[rows.length - 1]!.getBoundingClientRect();
    return document.querySelector('[data-addbar]')!.getBoundingClientRect().top - last.bottom;
  });
  expect(gap, 'the last row ends above the add bar').toBeGreaterThanOrEqual(0);
});

// A field in use hides the tab bar on a phone. The tap on the page's last button takes the focus off the field, so the
// bar comes back at once: the button must already sit above where the bar comes back, or the tap lands on the bar
// (journey 1 on the phone, 20 Nov: S12 Save stayed on S12, "S11 not visible").
test('S12: Save under a field in use is not covered when the tab bar comes back', async ({ page }, info) => {
  test.skip(info.project.name !== 'phone', 'the tab bar sits at the bottom only on a phone');
  await page.goto('/?fake=1&seed=walkthrough&device=available#/policy');
  await page.locator('[data-card="page"]').click();
  const s12 = page.locator('[data-screen="S12"]');
  // The screen can draw a moment after the press (on a loaded PC the look came first, found no button, and the fill then
  // waited for a form that never opened): wait for the form, or the button that opens it, before choosing.
  const typeIt = s12.getByRole('button', { name: 'Type it' });
  const number = page.locator('#p-policy_number');
  await expect(typeIt.or(number).first()).toBeVisible();
  if (await typeIt.isVisible()) await typeIt.click();
  await number.fill('HL 2201 77');
  await expect(page.locator('.tabbar')).toBeHidden();
  await s12.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.locator('[data-screen="S11"]')).toBeVisible();
});
