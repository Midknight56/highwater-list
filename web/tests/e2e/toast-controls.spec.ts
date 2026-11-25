// A message never covers a pinned control, and it leaves with its screen (it stayed over the Export screen's Make files
// button after the booklet was read).
import { expect, test, type Page } from '@playwright/test';

const ROOM = '/?fake=1&seed=walkthrough#/room/00000000-0000-4000-8000-000000000101';

/** Swipes the first row left and deletes it: the screen shows the "Delete" message. */
async function deleteRow(page: Page) {
  await page.goto(ROOM);
  await swipe(page);
  await page.getByRole('dialog').getByRole('button', { name: 'Delete', exact: true }).click();
  await expect(page.locator('.toast')).toBeVisible();
  await expect(page.getByRole('dialog')).toHaveCount(0);
}

/** Swipes the first row left: the screen asks whether to delete it, in a sheet. */
async function swipe(page: Page) {
  const row = page.locator('[data-item]').first();
  await row.waitFor();
  // Each touch event gets its own frame, so the row has drawn the swipe before the finger lifts.
  for (const [type, x] of [['touchstart', 320], ['touchmove', 120], ['touchend', 120]] as const) {
    await row.evaluate((el, step) => {
      const r = el.getBoundingClientRect();
      const touches = step.type === 'touchend' ? [] : [new Touch({ identifier: 1, target: el, clientX: step.x, clientY: r.top + r.height / 2 })];
      el.dispatchEvent(new TouchEvent(step.type, { bubbles: true, touches }));
    }, { type, x });
    await page.waitForTimeout(100);
  }
}

/** The pinned controls the message lies on: a button of the tabs, the add bar or a pinned step under its box. */
const covered = (page: Page) => page.evaluate(() => {
  const box = document.querySelector('.toast')!.getBoundingClientRect();
  return [...document.querySelectorAll<HTMLElement>('.tabbar button, .addbar button, .bottom-action button')]
    .filter((b) => {
      const r = b.getBoundingClientRect();
      return r.height > 0 && r.left < box.right && r.right > box.left && r.top < box.bottom && r.bottom > box.top;
    })
    .map((b) => b.innerText.trim());
});

for (const height of [851, 568]) {
  test(`a message lies on no pinned control, 393 x ${height}`, async ({ page }, info) => {
    test.skip(info.project.name !== 'phone');
    await page.setViewportSize({ width: 393, height });
    await deleteRow(page);
    await page.waitForTimeout(300);
    expect(await covered(page)).toEqual([]);
  });
}

test('a message leaves with its screen', async ({ page }, info) => {
  test.skip(info.project.name !== 'phone');
  await deleteRow(page);
  await page.getByRole('button', { name: 'Back', exact: true }).click();
  await expect(page.locator('[data-screen="S3"]')).toBeVisible();
  await expect(page.locator('.toast')).toHaveCount(0, { timeout: 2000 });
});

test('a message made on the way to a screen shows there', async ({ page }, info) => {
  test.skip(info.project.name !== 'phone');
  await page.goto('/?fake=1#/setup');
  await page.locator('#loss').fill('2026-11-10');
  await page.getByRole('button', { name: 'Start my list' }).click();
  await page.locator('[data-screen="S3"]').waitFor();
  await page.goto('/?fake=1#/more');
  await page.getByRole('button', { name: 'Walkthrough claim', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Start', exact: true }).click();
  await expect(page.locator('[data-screen="S3"]')).toBeVisible();
  await page.waitForTimeout(600);
  await expect(page.locator('.toast')).toBeVisible();
});

test('a message moves to the top, at its own height, when a sheet opens', async ({ page }, info) => {
  test.skip(info.project.name !== 'phone');
  await deleteRow(page);
  const before = (await page.locator('.toast').boundingBox())!;
  // This sheet opens without the screen being drawn again from the top, as the booklet's list does.
  await swipe(page);
  await expect(page.getByRole('dialog')).toBeVisible();
  const after = (await page.locator('.toast').boundingBox())!;
  expect(after.height, JSON.stringify({ before, after })).toBeLessThanOrEqual(before.height + 1);
  expect(after.y, JSON.stringify({ before, after })).toBeLessThan(40);
});
