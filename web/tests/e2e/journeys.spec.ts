import { test, expect, type Page, type Locator } from '@playwright/test';
import { readFileSync, existsSync, mkdirSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { PDFDocument } from 'pdf-lib';

// Two journeys on the fake model: one happy path from the tour to the export, and the bad paths.
const HERE = path.dirname(fileURLToPath(import.meta.url));
const REPO = path.resolve(HERE, '..', '..', '..');
const fixture = (rel: string) => path.join(REPO, 'shared', 'fixtures', rel);
const aiFixture = (name: string) => JSON.parse(readFileSync(fixture(`ai/${name}`), 'utf8')) as { answers: Array<{ text?: string; source?: string }>; expect: { words: string } };
const BOOKLET_PDF = fixture('walkthrough/policy-wording.pdf');
const GOLDEN = path.join(HERE, 'golden', 'journey.csv');

type Step = { text?: string; source?: string; error?: { status: number; message: string; retryAfterMs?: number } };
const hl = '(window as any).__hl';
void hl;

function watch(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (e) => errors.push(`pageerror: ${e.message}`));
  return errors;
}

async function script(page: Page, match: string, steps: Step[]) {
  await page.evaluate(([m, s]) => { (window as any).__hl.demo.scripts.push({ match: m, steps: s }); }, [match, steps] as const);
}
const calls = (page: Page) => page.evaluate(() => (window as any).__hl.demo.calls as Array<{ feature: string; source: string | null }>);
const go = (page: Page, hash: string) => page.evaluate((h) => { location.hash = h; }, hash);

/** Tour, then setup, then the list. */
async function begin(page: Page, qs: string, through = true) {
  await page.goto(`/?fake=1${qs}`);
  await expect(page.locator('[data-screen="S1"]')).toBeVisible();
  if (through) {
    await page.getByRole('button', { name: 'Next', exact: true }).click();
    await page.getByRole('button', { name: 'Next', exact: true }).click();
    await page.getByRole('button', { name: 'Start', exact: true }).click();
  } else {
    await page.getByRole('button', { name: 'Skip', exact: true }).click();
  }
  await expect(page.locator('[data-screen="S2"]')).toBeVisible();
  await page.getByRole('button', { name: 'Start my list' }).click();
  await expect(page.locator('[data-screen="S3"]')).toBeVisible();
}

async function openRoom(page: Page, name: string) {
  await go(page, 'list');
  await expect(page.locator('[data-screen="S3"]')).toBeVisible();
  await page.locator('[data-room]', { hasText: name }).first().click();
  await expect(page.locator('[data-screen="S4"]')).toBeVisible();
}

const roomScreen = (page: Page) => page.locator('[data-screen="S4"]');
const lineSheet = (page: Page) => page.locator('[role=dialog][data-screen="S6"]');

async function pickDamage(page: Page, word = 'Damaged') {
  await page.locator('[data-damage-sheet]').getByRole('button', { name: word, exact: true }).click();
}

/** Opens the Type sheet and reads one line. Leaves the sheet open with its proposals. */
async function readLine(page: Page, text: string) {
  const sheet = lineSheet(page);
  if (!(await sheet.isVisible())) {
    await roomScreen(page).getByRole('button', { name: 'Type', exact: true }).click();
    await expect(sheet).toBeVisible();
  }
  await sheet.getByPlaceholder('55 inch tv, 3 years old').fill(text);
  await sheet.getByRole('button', { name: 'Add', exact: true }).click();
}

async function keepProposal(page: Page, name: string, damage = true) {
  const row = lineSheet(page).locator(`[data-proposal="${name}"]`);
  await expect(row).toBeVisible();
  await row.getByRole('button', { name: 'Keep', exact: true }).click();
  if (damage && (await page.locator('[data-damage-sheet]').isVisible().catch(() => false))) await pickDamage(page);
  await expect(row).toHaveCount(0);
}

async function closeLine(page: Page) {
  await lineSheet(page).getByRole('button', { name: 'Done', exact: true }).click();
  await expect(lineSheet(page)).toHaveCount(0);
}

/** A typed line, kept as one or more rows, sheet closed. */
async function addTyped(page: Page, line: string, names: string[]) {
  await readLine(page, line);
  for (const n of names) await keepProposal(page, n);
  await closeLine(page);
  for (const n of names) await expect(roomScreen(page).locator(`[data-item="${n}"]`)).toBeVisible();
}

/** Makes every waiting cloud job due and ticks the queue until `done` is true. */
async function drive(page: Page, done: () => Promise<boolean>, ms = 45_000) {
  const t0 = Date.now();
  while (Date.now() - t0 < ms) {
    if (await done()) return;
    await page.evaluate(async () => {
      const h = (window as any).__hl.hybrid;
      for (const j of await h.jobs.list()) if (j.status === 'waiting' || j.status === 'waiting_quota') await h.jobs.update(j.id, { nextTryAt: 0 });
      h.queue.tick();
    });
    await page.waitForTimeout(600);
  }
}

/** The S21 sheet: answer the two questions when asked, then Send. */
async function giveYes(page: Page, o: { adult?: 'Yes' | 'No'; country?: string } = {}) {
  const dlg = page.getByRole('dialog').last();
  await expect(dlg).toBeVisible();
  // A fresh install has cloud help off: the sheet says so and offers the switch before the two questions.
  const sw = dlg.getByRole('button', { name: 'Cloud help', exact: true });
  if (await sw.isVisible()) await sw.click();
  await expect(dlg.locator('[data-questions], [data-preview], [data-blocked]')).toBeVisible();
  if (await dlg.locator('[data-questions]').isVisible()) {
    await dlg.getByRole('group', { name: 'Are you 18 or older?' }).getByRole('button', { name: o.adult ?? 'Yes', exact: true }).click();
    await dlg.locator('#up-country').selectOption(o.country ?? 'CA');
    await dlg.getByRole('button', { name: 'Continue', exact: true }).click();
  }
  if (o.adult === 'No') return;
  await expect(dlg.locator('[data-preview]')).toBeVisible();
  await dlg.getByRole('button', { name: 'Send', exact: true }).click();
  await expect(page.locator('[role=dialog]')).toHaveCount(0);
}

async function sendBooklet(page: Page, pdf: string | Buffer, o: { adult?: 'Yes' | 'No'; country?: string } = {}) {
  await go(page, 'booklet');
  await expect(page.locator('[data-screen="S13"]')).toBeVisible();
  await page.locator('[data-screen="S13"] input[type=file]').setInputFiles(typeof pdf === 'string' ? pdf : { name: 'wording.pdf', mimeType: 'application/pdf', buffer: pdf });
  await expect(page.locator('[data-step="pages"]')).toBeVisible();
  await page.getByRole('button', { name: 'Make the send file' }).click();
  await giveYes(page, o);
  await expect(page.locator('[data-step="sent"]')).toBeVisible();
}

const bookletLine = (page: Page) => page.locator('[data-card="booklet"] [data-booklet]');

async function dropPhoto(page: Page) {
  await expect(page.locator('[data-step="get"]')).toBeVisible();
  await page.evaluate(async () => {
    const c = document.createElement('canvas'); c.width = 640; c.height = 480;
    const g = c.getContext('2d')!; g.fillStyle = '#7a5'; g.fillRect(0, 0, 640, 480);
    const b: Blob = await new Promise((r) => c.toBlob((x) => r(x!), 'image/jpeg'));
    const dt = new DataTransfer(); dt.items.add(new File([b], 'room.jpg', { type: 'image/jpeg' }));
    window.dispatchEvent(new DragEvent('drop', { dataTransfer: dt, bubbles: true, cancelable: true }));
  });
}

async function suggestPrices(page: Page, expectRows: number) {
  await roomScreen(page).getByRole('button', { name: 'Prices', exact: true }).click();
  await expect(page.locator('[data-screen="S10"]')).toBeVisible();
  await page.getByRole('button', { name: 'Suggest prices' }).click();
  await expect(page.locator('[data-price-row]', { hasText: 'Suggested range' })).toHaveCount(expectRows);
}

/** Item screen: take the estimate, tick "I checked this price", make sure there is an age, save. */
async function finishItem(page: Page, name: string, age = '3') {
  await go(page, 'list');
  await expect(page.locator('[data-screen="S3"]')).toBeVisible();
  await page.locator('[data-room]', { hasText: 'Kitchen' }).first().click();
  await roomScreen(page).locator(`[data-item="${name}"] button.plainbtn`).click();
  await expect(page.locator('[data-screen="S7"]')).toBeVisible();
  const est = page.locator('[data-estimate]');
  if (await est.isVisible()) await est.getByRole('button', { name: /^Use / }).click();
  await page.locator('[data-accepted]').getByRole('button', { name: 'I checked this price' }).click();
  if (!(await page.locator('#iage').inputValue())) await page.locator('#iage').fill(age);
  await page.locator('[data-screen="S7"]').getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.locator('[data-screen="S4"]')).toBeVisible();
}

const numberIn = (s: string) => Number(s.replace(/[^0-9.\-]/g, ''));

async function download(page: Page, click: () => Promise<void>, n: number) {
  const got: Array<{ name: string; bytes: Buffer }> = [];
  const pending: Array<Promise<void>> = [];
  const on = (d: import('@playwright/test').Download) => {
    pending.push((async () => { const p = await d.path(); got.push({ name: d.suggestedFilename(), bytes: readFileSync(p) }); })());
  };
  page.on('download', on);
  await click();
  await expect.poll(() => pending.length, { timeout: 20_000 }).toBeGreaterThanOrEqual(n);
  await Promise.all(pending);
  page.off('download', on);
  return got;
}

test.describe('journey 1: happy path', () => {
  test('tour to export, with the numbers matching', async ({ page }) => {
    test.setTimeout(240_000);
    const errors = watch(page);
    const f4 = aiFixture('f4_good.json');
    await begin(page, '&device=available');
    await script(page, 'F4_booklet', [{ text: f4.answers[0]!.text!, source: 'cloud' }]);

    // Kitchen, one typed line with two items, both kept.
    await openRoom(page, 'Kitchen');
    await readLine(page, 'microwave 2 years, 2 bar stools');
    await expect(lineSheet(page).locator('[data-proposal]')).toHaveCount(2);
    await keepProposal(page, 'microwave');
    await keepProposal(page, 'bar stool');
    await closeLine(page);
    await expect(roomScreen(page).locator('[data-item]')).toHaveCount(2);
    expect((await calls(page)).filter((c) => c.source === 'cloud')).toEqual([]);

    // Prices for the two rows, shown as an estimate in the hero.
    await suggestPrices(page, 2);
    await go(page, 'list');
    await expect(page.locator('[data-hero] [data-total="estimated"]')).toBeVisible();

    // A photo dropped on the room: three rows kept.
    await openRoom(page, 'Kitchen');
    await roomScreen(page).getByRole('button', { name: 'Photo', exact: true }).click();
    await dropPhoto(page);
    await expect(page.locator('[data-step="review"] [data-proposal]')).toHaveCount(3);
    const review = page.locator('[data-step="review"]');
    for (const n of ['sofa', 'floor lamp', 'rug']) {
      await review.locator(`[data-proposal="${n}"]`).getByRole('button', { name: 'Keep', exact: true }).click();
      if (await page.locator('[data-damage-sheet]').isVisible().catch(() => false)) await pickDamage(page);
      await expect(review.locator(`[data-proposal="${n}"]`)).toHaveCount(0);
    }
    await review.getByRole('button', { name: 'Done', exact: true }).click();
    await expect(roomScreen(page).locator('[data-item]')).toHaveCount(5);

    // What else: one pill added, then kept.
    await roomScreen(page).getByRole('button', { name: 'What else?', exact: true }).click();
    const els = page.locator('[role=dialog][data-screen="S9"]');
    await expect(els.locator('[data-pill]')).not.toHaveCount(0);
    await els.locator('[data-pill]').first().click();
    await expect(els.locator('[data-pill][aria-pressed="true"]')).toHaveCount(1);
    await els.getByRole('button', { name: 'Done', exact: true }).click();
    await expect(roomScreen(page).locator('[data-item]')).toHaveCount(6);
    const dashed = roomScreen(page).locator('.dashed[data-item]');
    await expect(dashed).toHaveCount(1);
    await dashed.getByRole('button', { name: 'Keep', exact: true }).click();
    await pickDamage(page);
    await expect(roomScreen(page).locator('.dashed[data-item]')).toHaveCount(0);
    const names = await roomScreen(page).locator('[data-item]').evaluateAll((els) => els.map((e) => e.getAttribute('data-item')!));

    // Prices for the other four rows.
    await suggestPrices(page, 6);

    // Doubles: none.
    await go(page, 'doubles');
    await expect(page.locator('[data-screen="S8"]')).toContainText('No doubles left');

    // Policy: your page with a contents limit and a policy number.
    await go(page, 'policy');
    await page.locator('[data-card="page"]').click();
    await page.getByRole('button', { name: 'Type it' }).click();
    await page.locator('#p-contents_limit').fill('50000');
    await page.locator('#p-policy_number').fill('HL 2201 77');
    await page.locator('[data-screen="S12"]').getByRole('button', { name: 'Save', exact: true }).click();
    await expect(page.locator('[data-screen="S11"]')).toBeVisible();
    await expect(page.locator('[data-limit]').first()).toContainText('Contents limit');

    // The booklet: S21 yes (18 or older, Canada), send, then the queue reads it.
    await sendBooklet(page, BOOKLET_PDF);
    await go(page, 'policy');
    await drive(page, async () => (await bookletLine(page).getAttribute('data-booklet').catch(() => null)) === 'done');
    await expect(bookletLine(page)).toContainText(f4.expect.words + '.');
    const cloud = (await calls(page)).filter((c) => c.source === 'cloud');
    expect(cloud.map((c) => c.feature)).toEqual(['F4_booklet']);

    // The furniture limit card: select two rows, use it.
    await page.locator('[data-list="waiting"]').getByRole('button', { name: /Furniture limit/ }).click();
    const card = page.locator('[data-screen="S14"]');
    await expect(card.locator('[data-quote]')).toContainText('USD 500.50');
    await card.getByLabel('I read the quote').check();
    // Bad path: no scope picked yet (the booklet card is "quote only"), so Use stays off and says why.
    await card.locator('[data-tick]').check();
    await expect(card.getByRole('button', { name: 'Use this rule' })).toBeDisabled();
    await expect(card.locator('[data-why="limit"]')).toBeVisible();
    await card.getByRole('button', { name: 'Select items', exact: true }).click();
    await card.locator('[data-select-items]').getByLabel('microwave', { exact: true }).check();
    await card.locator('[data-select-items]').getByLabel('bar stool', { exact: true }).check();
    await card.locator('[data-tick]').check();
    await card.getByRole('button', { name: 'Use this rule' }).click();
    await expect(page.locator('[data-screen="S11"]')).toBeVisible();
    await expect(page.locator('[data-limit]', { hasText: 'Furniture limit, 2 items' })).toBeVisible();

    // I checked this price, row by row.
    for (const n of names) await finishItem(page, n);

    // Send: the ready check is clear.
    await go(page, 'send');
    await expect(page.locator('[data-ready="yes"]')).toContainText('Ready to send.');

    // The letter.
    await page.locator('[data-card="letter"]').click();
    await page.getByLabel('Ask for more time').check();
    await page.getByRole('button', { name: 'Write it' }).click();
    await expect(page.locator('[data-letter]')).toBeVisible();
    await expect(page.locator('[data-letter] u.slot').first()).toBeVisible();

    // Export: PDF and CSV.
    await go(page, 'export');
    const files = await download(page, () => page.getByRole('button', { name: 'Make files' }).click(), 2);
    const pdf = files.find((f) => f.name.endsWith('.pdf'))!;
    const csv = files.find((f) => f.name.endsWith('.csv'))!;
    expect(pdf.bytes.subarray(0, 4).toString('latin1')).toBe('%PDF');

    // The CSV against its golden file (written once, reviewed by hand).
    if (!existsSync(GOLDEN)) { mkdirSync(path.dirname(GOLDEN), { recursive: true }); writeFileSync(GOLDEN, csv.bytes); }
    expect(csv.bytes.equals(readFileSync(GOLDEN))).toBe(true);

    // The CSV totals against the hero card.
    const text = csv.bytes.toString('utf8');
    const docLine = /"Total documented","([^"]*)"/.exec(text)!;
    const estLine = /"Total estimated","([^"]*)"/.exec(text)!;
    const dataRows = text.split('\r\n').filter((l) => /^"\d+","/.test(l));
    expect(dataRows.length).toBe(6);
    await go(page, 'list');
    const hero = page.locator('[data-hero]');
    await expect(hero.locator('[data-total="items"]')).toHaveText(`${dataRows.length} items`);
    expect(numberIn((await hero.locator('[data-total="documented"]').innerText()))).toBe(numberIn(docLine[1]!));
    if (numberIn(estLine[1]!) > 0) expect(numberIn(await hero.locator('[data-total="estimated"]').innerText())).toBe(numberIn(estLine[1]!));
    else await expect(hero.locator('[data-total="estimated"]')).toHaveCount(0);
    await expect(hero).toContainText('6 of 6 prices checked');

    expect(errors).toEqual([]);
  });
});

test.describe('journey 2: bad paths', () => {
  test('1 offline from the start: saved here, then all synced', async ({ page }) => {
    await begin(page, '&offline=1&device=available');
    await openRoom(page, 'Kitchen');
    const items = ['kettle', 'toaster', 'blender', 'pot', 'pan'];
    for (const n of items) await addTyped(page, n, [n]);
    const chip = page.locator('[data-chip="status"], [data-chip="sync"]');
    await expect(page.locator('[data-chip="status"], [data-chip="signal"]').first()).toContainText('0 bars');
    await expect(chip).toContainText(/Saved here|\d+ waiting/);
    await page.evaluate(() => (window as any).__hl.signal.set(true));
    await expect(chip).toContainText('All synced', { timeout: 30_000 });
  });

  test('1b JUDGES.md order: Start my list, then the Walkthrough claim, and every row reaches the account', async ({ page }) => {
    // Judge walk H0 (18 Nov): the Walkthrough claim was written over the synced setup claim as revision 1, the account
    // refused it, and its rooms and items waited behind it ("43 waiting" for good).
    await begin(page, '');
    const chip = page.locator('[data-chip="status"], [data-chip="sync"]');
    await expect(chip).toContainText('All synced', { timeout: 30_000 });
    await go(page, 'more');
    await page.getByRole('button', { name: 'Walkthrough claim' }).click();
    await page.getByRole('button', { name: 'Start', exact: true }).click();
    await expect(page.locator('[data-screen="S3"]')).toBeVisible();
    await expect(chip).toContainText('All synced', { timeout: 30_000 });
    await go(page, 'ledger');
    await expect(page.locator('[data-refused]')).toHaveCount(0);
  });

  test('1d Back after Start my list, or an old Setup link, never makes a second claim', async ({ page }) => {
    // 20 Nov: the judges preview showed Setup again over a saved claim. Start my list made a second claim at revision 1
    // and six more rooms; the account refused the claim for good ("1 waiting", then "2 waiting").
    await begin(page, '');
    const chip = page.locator('[data-chip="status"], [data-chip="sync"]');
    await expect(chip).toContainText('All synced', { timeout: 30_000 });
    const rooms = await page.locator('[data-room]').count();
    await page.goBack();
    await expect(page.locator('[data-screen="S3"]')).toBeVisible();
    await expect(page.locator('[data-screen="S1"], [data-screen="S2"]')).toHaveCount(0);
    await go(page, 'setup');
    await expect(page.locator('[data-screen="S3"]')).toBeVisible();
    await go(page, 'tour');
    await expect(page.locator('[data-screen="S3"]')).toBeVisible();
    await expect(page.locator('[data-room]')).toHaveCount(rooms);
    await expect(chip).toContainText('All synced', { timeout: 30_000 });
    await go(page, 'ledger');
    await expect(page.locator('[data-refused]')).toHaveCount(0);
  });

  test('1c a record the account refuses waits alone and says so in the Ledger; the rest still syncs', async ({ page }) => {
    await begin(page, '');
    const chip = page.locator('[data-chip="status"], [data-chip="sync"]');
    await expect(chip).toContainText('All synced', { timeout: 30_000 });
    // The fake account refuses one item by name, as the rules would refuse a bad record.
    await page.evaluate(() => (window as any).__hl.remote.setValidator((_p: string, d: Record<string, unknown> | null) => d?.name !== 'kettle'));
    await openRoom(page, 'Kitchen');
    await addTyped(page, 'kettle', ['kettle']);
    await addTyped(page, 'toaster', ['toaster']);
    await expect(chip).toContainText('1 waiting', { timeout: 30_000 });
    await go(page, 'ledger');
    await expect(page.locator('[data-refused]')).toHaveCount(1);
    await expect(page.locator('[data-refused]')).toContainText('kettle: The cloud would not take this request.');
  });

  test('2 a device answer with no name keeps the plain row', async ({ page }) => {
    await begin(page, '&device=available');
    await openRoom(page, 'Kitchen');
    const bad = '{"items":[{"qty":1,"cat":"furniture","age_years":null,"room":null}]}';
    await script(page, 'F2_line', [{ text: bad, source: 'device' }, { text: bad, source: 'device' }]);
    await readLine(page, 'old rocking chair');
    const row = lineSheet(page).locator('[data-proposal]');
    await expect(row).toHaveCount(1);
    await expect(row.getByRole('textbox', { name: 'Name' })).toHaveValue('old rocking chair');
    await expect(lineSheet(page)).toContainText('Could not read that line. It is saved as one row.');
    await keepProposal(page, 'old rocking chair');
    await closeLine(page);
    await expect(roomScreen(page).locator('[data-item="old rocking chair"]')).toBeVisible();
  });

  test('2b a row not in the typed words is shown as left out, with why', async ({ page }) => {
    await begin(page, '&device=available');
    await openRoom(page, 'Kitchen');
    const answer = JSON.stringify({ items: [
      { name: 'kettle', qty: 1, cat: 'appliances', age_years: null, room: null },
      { name: 'toaster', qty: 1, cat: 'appliances', age_years: null, room: null },
    ] });
    await script(page, 'F2_line', [{ text: answer, source: 'device' }]);
    await readLine(page, 'kettle');
    await expect(lineSheet(page).locator('[data-proposal]')).toHaveCount(1);
    const leftLine = lineSheet(page).locator('[data-left]');
    await expect(leftLine).toHaveText('1 item left out. It was not in your words.');
    await leftLine.click();
    const list = page.locator('[role=dialog][data-screen=S6] [data-left-list] li');
    await expect(list).toHaveCount(1);
    await expect(list.first()).toContainText('toaster');
    await expect(list.first()).toContainText('This name is not in your words.');
  });

  test('2c a row the line puts in another room: Undo on the toast works while the sheet is open', async ({ page }) => {
    await begin(page, '&device=available');
    await openRoom(page, 'Kitchen');
    await script(page, 'F2_line', [{ text: JSON.stringify({ items: [{ name: 'lamp', qty: 1, cat: 'furniture', age_years: null, room: 'Bedroom' }] }), source: 'device' }]);
    await readLine(page, 'lamp in the bedroom');
    await keepProposal(page, 'lamp');
    const toast = page.locator('.toast');
    await expect(toast).toContainText('Put in Bedroom.');
    await toast.getByRole('button', { name: 'Undo' }).click();
    await expect(toast).toHaveCount(0);
    await closeLine(page);
    await expect(roomScreen(page).locator('[data-item="lamp"]')).toBeVisible();
  });

  test('3a a booklet 429 waits, then lands when due', async ({ page }) => {
    const f4 = aiFixture('f4_good.json');
    await begin(page, '&device=available&consent=yes', false);
    await script(page, 'F4_booklet', [
      { error: { status: 429, message: 'Please retry in 30s', retryAfterMs: 30_000 } },
      { text: f4.answers[0]!.text!, source: 'cloud' },
    ]);
    await sendBooklet(page, BOOKLET_PDF);
    await go(page, 'policy');
    await expect.poll(async () => (await calls(page)).filter((c) => c.feature === 'F4_booklet').length, { timeout: 15_000 }).toBeGreaterThanOrEqual(1);
    await expect(bookletLine(page)).not.toHaveAttribute('data-booklet', 'done');
    await drive(page, async () => (await bookletLine(page).getAttribute('data-booklet').catch(() => null)) === 'done');
    await expect(bookletLine(page)).toContainText(f4.expect.words + '.');
  });

  test('3b every booklet model answers 429: the wait words show a time', async ({ page }) => {
    // One 429 on a list of two names steps to the next name (3a). When the last name also answers 429 with a server
    // delay, the job waits for that delay (waiting_quota) and S11 says when the next try is.
    await begin(page, '&device=available&consent=yes', false);
    const busy = { error: { status: 429, message: 'Please retry in 11h24m11.89s', retryAfterMs: 41_051_890 } };
    await script(page, 'F4_booklet', [busy, busy, busy, busy]);
    await sendBooklet(page, BOOKLET_PDF);
    await go(page, 'policy');
    await drive(page, async () => (await bookletLine(page).getAttribute('data-booklet').catch(() => null)) === 'quota');
    await expect(bookletLine(page)).toContainText(/Waiting for the cloud\. Saved\. Next try \d{1,2}:\d{2}/);
  });

  test('4w one press loads the walkthrough booklet, no file to fetch (judge walk: a phone judge cannot get the repo PDF)', async ({ page }) => {
    const f4 = aiFixture('f4_good.json');
    await begin(page, '&device=available&consent=yes', false);
    await script(page, 'F4_booklet', [{ text: f4.answers[0]!.text!, source: 'cloud' }]);
    await go(page, 'booklet');
    await page.getByRole('button', { name: 'Use the walkthrough booklet', exact: true }).click();
    await expect(page.locator('[data-step="pages"]')).toBeVisible();
    await expect(page.locator('[data-page]')).toHaveCount(3);
    await page.getByRole('button', { name: 'Make the send file' }).click();
    await giveYes(page, {});
    await expect(page.locator('[data-step="sent"]')).toBeVisible();
    await go(page, 'policy');
    await drive(page, async () => (await bookletLine(page).getAttribute('data-booklet').catch(() => null)) === 'done');
    await expect(bookletLine(page)).toContainText(f4.expect.words + '.');
  });

  test('4z More has a Privacy row that opens the policy page, with every event name, no sign in', async ({ page, context }) => {
    await page.goto('/?fake=1&seed=walkthrough#/more');
    const more = page.locator('[data-screen="S19"]');
    await expect(more).toBeVisible();
    const [policy] = await Promise.all([context.waitForEvent('page'), more.getByRole('link', { name: 'Privacy', exact: true }).click()]);
    await policy.waitForLoadState();
    expect(new URL(policy.url()).pathname).toBe('/privacy');
    await expect(policy.getByRole('heading', { level: 1, name: 'Privacy' })).toBeVisible();
    const html = await policy.content();
    const events = JSON.parse(readFileSync(new URL('../../../shared/tables/events.json', import.meta.url), 'utf8')) as Record<string, unknown>;
    expect(Object.keys(events).filter((n) => !html.includes(`<code>${n}</code>`))).toEqual([]);
  });

  test('4x export never ends silent: the letter with no letter written says so, and makes no empty "File ready"', async ({ page }) => {
    // Judge walk H7 (18 Nov): Make files gave no file and no message.
    await page.goto('/?fake=1&seed=walkthrough#/export');
    const ex = page.locator('[data-screen="S17"]');
    await expect(ex).toBeVisible();
    await ex.getByLabel('Contents list (PDF)').uncheck();
    await ex.getByLabel('Contents list (CSV)').uncheck();
    await ex.getByLabel('Letter (PDF)').check();
    await ex.getByRole('button', { name: 'Make files' }).click();
    await expect(ex.getByText('Write the letter first.')).toBeVisible({ timeout: 10_000 });
    await expect(ex.locator('[data-export-done]')).toHaveCount(0);
  });

  test('4y a toast never takes the press meant for the button under it (judge walk H7: the booklet toast sat on Make files)', async ({ page }) => {
    await page.goto('/?fake=1&seed=walkthrough#/export');
    const ex = page.locator('[data-screen="S17"]');
    await expect(ex).toBeVisible();
    await ex.getByLabel('Letter (PDF)').check(); // its policy number line pushes Make files down, as in the walk
    await page.evaluate(() => {
      const h = (window as unknown as { __hl: { state: Record<string, unknown>; subs: Set<(s: unknown) => void> } }).__hl;
      h.state = { ...h.state, toast: { text: '3 rules found, 0 dropped.' } };
      h.subs.forEach((cb) => cb(h.state));
    });
    await expect(page.locator('.toast')).toBeVisible();
    await ex.getByRole('button', { name: 'Make files' }).click({ timeout: 3000 });
    await expect(ex.locator('[data-export-done]')).toBeVisible({ timeout: 10_000 });
  });

  test('4 a bad quote is dropped and counted', async ({ page }) => {
    const bad = aiFixture('t02_quote_off.json');
    await begin(page, '&device=available&consent=yes', false);
    await script(page, 'F4_booklet', [{ text: bad.answers[0]!.text!, source: 'cloud' }]);
    await sendBooklet(page, BOOKLET_PDF);
    await go(page, 'policy');
    await drive(page, async () => (await bookletLine(page).getAttribute('data-booklet').catch(() => null)) === 'done');
    await expect(bookletLine(page)).toContainText('1 dropped');
    await expect(bookletLine(page)).toContainText(bad.expect.words + '.');
    // The count opens the list of each rule left out, with why.
    await bookletLine(page).click();
    const list = page.locator('[role=dialog][data-screen=S11] [data-left-list] li');
    await expect(list).toHaveCount(1);
    await expect(list.first()).toContainText(JSON.parse(bad.answers[0]!.text!).cards[0].title);
    await expect(list.first()).toContainText('Its quoted words are not in your PDF.');
    // The "rules found" toast is still up: it must not cover the list.
    const toastBox = await page.locator('.toast').boundingBox();
    const itemBox = await list.first().boundingBox();
    expect(toastBox, 'the toast is showing').not.toBeNull();
    expect(toastBox!.y + toastBox!.height <= itemBox!.y || toastBox!.y >= itemBox!.y + itemBox!.height).toBe(true);
  });

  test('5 a line with a phone number stays on the device', async ({ page }) => {
    await begin(page, '&consent=yes', false);
    await openRoom(page, 'Kitchen');
    await readLine(page, 'call 902 555 0123 about the sofa');
    await expect(lineSheet(page)).toContainText('This line has personal details. It stays on this device.');
    await expect(lineSheet(page).locator('[data-proposal]')).toHaveCount(1);
    expect(await calls(page)).toEqual([]);
  });

  test('6 cloud help off: a line and the letter make no cloud call', async ({ page }) => {
    await begin(page, '&consent=yes', false);
    await go(page, 'more');
    await expect(page.locator('[data-screen="S19"]')).toBeVisible();
    const sw = page.getByRole('switch', { name: 'Cloud help' });
    await expect(sw).toBeChecked();
    await sw.uncheck();
    await expect(sw).not.toBeChecked();
    await openRoom(page, 'Kitchen');
    await readLine(page, 'a copper pot');
    await expect(lineSheet(page).locator('[data-proposal]')).toHaveCount(1);
    await keepProposal(page, 'a copper pot');
    await closeLine(page);
    await go(page, 'letter');
    await page.getByRole('button', { name: 'Write it' }).click();
    await expect(page.locator('[data-letter]')).toBeVisible();
    expect(await calls(page)).toEqual([]);
  });

  test('7 not 18 or older: every cloud path stays closed and says why', async ({ page }) => {
    await begin(page, '', false);
    // More: turn cloud help on, answer the two questions with No.
    await go(page, 'more');
    await page.getByRole('switch', { name: 'Cloud help' }).click();
    await page.locator('[data-screen="S19"]').getByRole('button', { name: 'Continue', exact: true }).click();
    await expect(page.locator('[data-screen="S21"] [data-questions]')).toBeVisible();
    await page.getByRole('group', { name: 'Are you 18 or older?' }).getByRole('button', { name: 'No', exact: true }).click();
    await page.locator('#up-country').selectOption('CA');
    await page.locator('[data-questions]').getByRole('button', { name: 'Continue', exact: true }).click();
    await expect(page.locator('[data-screen="S19"]')).toBeVisible();
    await expect(page.locator('[data-cloud-reason="age"]')).toContainText('Only for people 18 or older');
    // A typed line, the booklet and the letter: no sheet, no call.
    await openRoom(page, 'Kitchen');
    await readLine(page, 'a copper pot');
    await expect(lineSheet(page).locator('[data-proposal]')).toHaveCount(1);
    await expect(page.locator('[role=dialog]:not([data-screen="S6"])')).toHaveCount(0);
    await closeLine(page);
    await go(page, 'letter');
    await page.getByRole('button', { name: 'Write it' }).click();
    await expect(page.locator('[data-letter]')).toBeVisible();
    await go(page, 'booklet');
    await page.locator('[data-screen="S13"] input[type=file]').setInputFiles(BOOKLET_PDF);
    await page.getByRole('button', { name: 'Make the send file' }).click();
    const dlg = page.getByRole('dialog');
    await expect(dlg.locator('[data-blocked="age"]')).toContainText('The cloud is closed: Only for people 18 or older');
    await dlg.getByRole('button', { name: 'Not now' }).click();
    expect(await calls(page)).toEqual([]);
    expect(await page.evaluate(async () => (await (window as any).__hl.hybrid.jobs.list()).length)).toBe(0);
  });

  test('8 a price batch sent later skips a renamed row', async ({ page }) => {
    // Cloud settings need one online check, so this starts online and loses signal before the prices.
    await begin(page, '&consent=yes', false);
    await page.evaluate(() => (window as any).__hl.signal.set(false));
    await openRoom(page, 'Kitchen');
    await addTyped(page, 'kettle', ['kettle']);
    await addTyped(page, 'toaster', ['toaster']);
    await roomScreen(page).getByRole('button', { name: 'Prices', exact: true }).click();
    await page.getByRole('button', { name: 'Send when connected' }).click();
    await giveYes(page);
    await expect(page.locator('[data-state="no-signal"]')).toBeVisible();
    // Rename one row before the answer comes back.
    await go(page, 'list');
    await page.locator('[data-room]', { hasText: 'Kitchen' }).first().click();
    await roomScreen(page).locator('[data-item="toaster"] button.plainbtn').click();
    await page.locator('#iname').fill('toaster oven');
    await page.locator('[data-screen="S7"]').getByRole('button', { name: 'Save', exact: true }).click();
    await expect(roomScreen(page).locator('[data-item="toaster oven"]')).toBeVisible();
    await page.evaluate(() => (window as any).__hl.signal.set(true));
    await drive(page, async () => (await page.locator('.toast').count()) > 0);
    await expect(page.locator('.toast')).toContainText('Some items changed. Review the remaining prices.');
    await roomScreen(page).locator('[data-item="kettle"] button.plainbtn').click();
    await expect(page.locator('[data-estimate]')).toBeVisible();
    await go(page, 'list');
    await page.locator('[data-room]', { hasText: 'Kitchen' }).first().click();
    await roomScreen(page).locator('[data-item="toaster oven"] button.plainbtn').click();
    await expect(page.locator('[data-estimate]')).toHaveCount(0);
  });

  test('9 a booklet with no text is stopped before anything is sent', async ({ page }) => {
    const doc = await PDFDocument.create();
    for (let i = 0; i < 2; i++) doc.addPage([300, 300]).drawRectangle({ x: 20, y: 20, width: 200, height: 200 });
    const bytes = Buffer.from(await doc.save());
    await begin(page, '&device=available&consent=yes', false);
    await go(page, 'booklet');
    await page.locator('[data-screen="S13"] input[type=file]').setInputFiles({ name: 'scan.pdf', mimeType: 'application/pdf', buffer: bytes });
    await expect(page.locator('[data-booklet-error]')).toContainText('This booklet is a scan, so its rules cannot be checked against its words. Add your limits by hand.');
    await expect(page.getByRole('dialog')).toHaveCount(0);
    expect(await page.evaluate(async () => (await (window as any).__hl.hybrid.jobs.list()).length)).toBe(0);
    expect(await calls(page)).toEqual([]);
  });
});
