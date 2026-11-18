// Delete my data (16.A4) on the emulators with the real rules: records this browser never wrote (an item and a job from
// a phone of the same account) go too, the marker stays, the sign in is deleted, and the app starts over at S1. A sign
// in delete that fails says the delete stopped, keeps the list, and Try again finishes it from the saved step.
import { expect, test, type Page } from '@playwright/test';

const P = 'demo-highwater-list';
const FS = `http://127.0.0.1:8081/v1/projects/${P}/databases/(default)/documents`;
const AUTH = `http://127.0.0.1:9101/identitytoolkit.googleapis.com/v1/projects/${P}`;
const CLAIM = '00000000-0000-4000-8000-000000000001';
const owner = { Authorization: 'Bearer owner', 'Content-Type': 'application/json' };
const status = async (path: string) => (await fetch(`${FS}/${path}`, { headers: owner })).status;
const count = async (path: string) => ((await (await fetch(`${FS}/${path}`, { headers: owner })).json()) as { documents?: unknown[] }).documents?.length ?? 0;
const users = async () => ((await (await fetch(`${AUTH}/accounts:query`, { method: 'POST', headers: owner, body: '{}' })).json()) as { userInfo?: { localId: string }[] }).userInfo ?? [];

test.beforeEach(async () => {
  await fetch(`http://127.0.0.1:9101/emulator/v1/projects/${P}/accounts`, { method: 'DELETE' });
  await fetch(`http://127.0.0.1:8081/emulator/v1/projects/${P}/databases/(default)/documents`, { method: 'DELETE' });
});

async function syncedListWithPhoneRecords(page: Page): Promise<string> {
  await page.goto('/');
  await expect(page.locator('[data-screen="S1"]')).toBeVisible();
  await page.getByRole('button', { name: 'Next', exact: true }).click();
  await page.getByRole('button', { name: 'Next', exact: true }).click();
  await page.getByRole('button', { name: 'Start', exact: true }).click();
  await page.getByRole('button', { name: 'Start my list' }).click();
  await expect(page.locator('[data-screen="S3"]')).toBeVisible();
  await expect.poll(async () => (await users()).length, { timeout: 30_000 }).toBe(1);
  const uid = (await users())[0]!.localId;
  await expect.poll(() => status(`users/${uid}/claims/${CLAIM}`), { timeout: 30_000 }).toBe(200);
  // What another phone of the same account wrote, which this browser never saw.
  for (const p of ['items/00000000-0000-4000-8000-00000000a001', 'jobs/00000000-0000-4000-8000-00000000b001']) {
    const r = await fetch(`${FS}/users/${uid}/claims/${CLAIM}/${p}`, { method: 'PATCH', headers: owner, body: JSON.stringify({ fields: { from: { stringValue: 'phone' } } }) });
    expect(r.status).toBe(200);
  }
  return uid;
}

async function askDelete(page: Page) {
  await page.evaluate(() => { location.hash = 'more'; });
  await page.getByRole('button', { name: 'Delete my data' }).click();
  await page.getByRole('button', { name: 'Next', exact: true }).click();
  await page.getByLabel('Type: Delete this list').fill('Delete this list');
  await page.getByRole('button', { name: 'Delete', exact: true }).click();
}

test('every record goes, phone records too, the marker stays, then the sign in, then this device', async ({ page }) => {
  const uid = await syncedListWithPhoneRecords(page);
  await askDelete(page);
  await expect(page.locator('[data-screen="S1"]')).toBeVisible({ timeout: 30_000 });
  for (const c of ['items', 'rooms', 'cards', 'jobs']) expect(await count(`users/${uid}/claims/${CLAIM}/${c}`), c).toBe(0);
  expect(await status(`users/${uid}/claims/${CLAIM}`)).toBe(404);
  expect(await status(`users/${uid}/deletion/marker`)).toBe(200);
  expect((await users()).map((u) => u.localId)).not.toContain(uid);
});

test('a sign in delete that fails is shown, keeps the list, and Try again finishes it', async ({ page }) => {
  const uid = await syncedListWithPhoneRecords(page);
  await page.route('**/accounts:delete*', (route) => route.abort());
  await askDelete(page);
  await expect(page.getByRole('alert')).toContainText('The delete stopped before it was done. Nothing was lost. Try again.', { timeout: 30_000 });
  expect((await users()).map((u) => u.localId)).toContain(uid);
  expect(await status(`users/${uid}/claims/${CLAIM}`)).toBe(404);
  await page.unroute('**/accounts:delete*');
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.locator('[data-screen="S1"]')).toBeVisible({ timeout: 30_000 });
  expect((await users()).map((u) => u.localId)).not.toContain(uid);
  expect(await status(`users/${uid}/deletion/marker`)).toBe(200);
});
