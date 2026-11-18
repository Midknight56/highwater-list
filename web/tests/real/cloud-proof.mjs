// Cloud proof: a real Chrome (tools/gates/chrome_side.mjs, headless, never in front of his game) on a deployed build
// sends the walkthrough policy booklet through What goes up and waits for the queue to read it in the cloud.
// It passes when App Check gets a token from reCAPTCHA Enterprise on this domain, the model call answers 200, and the
// Policy booklet line reaches "done" with rules found.
//
// Usage (from web/):
//   node tests/real/cloud-proof.mjs --url https://<site>--<channel>.web.app [--profile <test profile dir>]
// The receipt (every Google call's host, path and status, the page console, the booklet line, a picture) goes to
// tests/real/.receipts/ (git ignored).
import { mkdirSync, writeFileSync } from 'node:fs';
import { join, dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';
import { startSideChrome } from '../../../tools/gates/chrome_side.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const flag = (n, d) => { const i = process.argv.indexOf(`--${n}`); return i > 0 ? process.argv[i + 1] : d; };
const BASE = String(flag('url', '')).replace(/\/$/, '');
if (!BASE) throw new Error('--url is needed');
const PROFILE = resolve(flag('profile', join(here, '.receipts', 'cloud-profile')));
const PDF = resolve(here, '../../../shared/fixtures/walkthrough/policy-wording.pdf');
const RECEIPTS = join(here, '.receipts');
mkdirSync(RECEIPTS, { recursive: true });
const tag = `${new Date().toISOString().replace(/[:.]/g, '-')}-cloud`;
const notes = [];
const log = (...a) => { const l = `${new Date().toTimeString().slice(0, 8)} ${a.join(' ')}`; console.log(l); notes.push(l); };
const receipt = { url: BASE, pass: false, steps: notes, calls: [], console: [], line: null, state: null, error: null };

const side = await startSideChrome({ profile: PROFILE, port: 4196, method: 'headless', name: 'cloud-proof' });
let browser; let page;
try {
  browser = await chromium.connectOverCDP(side.cdp);
  const ctx = browser.contexts()[0];
  page = ctx.pages()[0] ?? (await ctx.newPage());
  page.on('console', (m) => receipt.console.push(`${m.type()}: ${m.text().slice(0, 400)}`));
  page.on('pageerror', (e) => receipt.console.push(`pageerror: ${String(e).slice(0, 400)}`));
  // Every Google call, host and path only (no query, no body), with its status.
  page.on('response', (r) => {
    const u = new URL(r.url());
    if (!/googleapis\.com$|google\.com$|gstatic\.com$/.test(u.hostname)) return;
    const call = { host: u.hostname, path: u.pathname.slice(0, 120), status: r.status() };
    receipt.calls.push(call);
    // A refused call keeps the start of its error body (the reason), never a token.
    if (r.status() >= 400) r.text().then((t) => { call.body = t.replace(/\s+/g, ' ').slice(0, 300); }).catch(() => {});
  });
  // Which credentials each model call carried: header names only, never their values.
  receipt.modelHeaders = [];
  receipt.sendOrder = [];
  page.on('request', (q) => {
    const m = /identitytoolkit\.googleapis\.com\/v1\/accounts:(\w+)|securetoken|generateContent|exchangeRecaptcha/.exec(q.url());
    if (m) receipt.sendOrder.push(`${new Date().toISOString().slice(17, 23)} ${m[1] ?? m[0]}`);
    if (!/generateContent/.test(q.url())) return;
    const h = q.headers();
    receipt.modelHeaders.push(['authorization', 'x-firebase-appcheck', 'x-goog-api-key'].filter((n) => h[n]).join(' + ') || 'none');
  });
  log('chrome', browser.version());
  if (!process.argv.includes('--keep-auth')) {
    // Wiped from a blank page, before the app runs: an open app can write its sign in back during the wipe.
    await page.goto('about:blank');
    const s = await ctx.newCDPSession(page);
    await s.send('Storage.clearDataForOrigin', { origin: new URL(BASE).origin, storageTypes: 'all' });
    // Hosting serves the page with max-age=3600: without this a run after a deploy can test the old build.
    await s.send('Network.clearBrowserCache');
    log('site data and cache wiped');
  }
  await page.goto(`${BASE}/`, { waitUntil: 'domcontentloaded' });
  if (process.argv.includes('--keep-auth')) {
    // A returning person: the Firebase sign in stays, the app's own data goes (its databases and storage).
    const gone = await page.evaluate(async () => {
      const dbs = (await indexedDB.databases()).map((d) => d.name).filter((n) => n && !/^firebase/.test(n));
      await Promise.all(dbs.map((n) => new Promise((r) => { const q = indexedDB.deleteDatabase(n); q.onsuccess = q.onerror = q.onblocked = () => r(null); })));
      localStorage.clear(); sessionStorage.clear();
      return dbs;
    });
    await page.reload({ waitUntil: 'domcontentloaded' });
    log('app data wiped, sign in kept:', JSON.stringify(gone));
  }

  const by = (name) => page.getByRole('button', { name, exact: true });
  await page.locator('main [data-screen]').first().waitFor();
  const first = await page.locator('main [data-screen]').first().getAttribute('data-screen');
  log('first screen', first);
  if (first === 'S1') { await by('Next').click(); await by('Next').click(); await by('Start').click(); }
  await page.locator('[data-screen="S2"]').waitFor();
  await page.getByRole('button', { name: 'Start my list' }).click();
  await page.locator('[data-screen="S3"]').waitFor();

  await page.goto(`${BASE}/#/booklet`, { waitUntil: 'domcontentloaded' });
  await page.locator('[data-screen="S13"]').waitFor();
  await page.locator('[data-screen="S13"] input[type=file]').setInputFiles(PDF);
  await page.locator('[data-step="pages"]').waitFor({ timeout: 60_000 });
  log('pages read on the device');
  await page.getByRole('button', { name: 'Make the send file' }).click();

  // S21 What goes up: cloud help on, the two questions, then Send.
  const dlg = page.getByRole('dialog').last();
  await dlg.waitFor();
  // Wait for the sheet's content, then: the cloud help switch when it is off, the two questions when asked, then Send.
  await dlg.locator('[data-questions], [data-preview], [data-blocked]').first().waitFor();
  const sw = dlg.getByRole('button', { name: 'Cloud help', exact: true });
  if (await sw.isVisible()) { await sw.click(); log('cloud help switched on'); }
  await dlg.locator('[data-questions], [data-preview]').first().waitFor();
  if (await dlg.locator('[data-questions]').isVisible()) {
    await dlg.getByRole('group', { name: 'Are you 18 or older?' }).getByRole('button', { name: 'Yes', exact: true }).click();
    await dlg.locator('#up-country').selectOption('CA');
    await dlg.getByRole('button', { name: 'Continue', exact: true }).click();
  }
  await dlg.locator('[data-preview]').waitFor();
  await dlg.getByRole('button', { name: 'Send', exact: true }).click();
  await page.locator('[data-step="sent"]').waitFor({ timeout: 30_000 });
  log('sent to the queue');

  await page.goto(`${BASE}/#/policy`, { waitUntil: 'domcontentloaded' });
  const line = page.locator('[data-card="booklet"] [data-booklet]');
  const t0 = Date.now();
  let last = '';
  while (Date.now() - t0 < 5 * 60_000) {
    const st = await line.getAttribute('data-booklet').catch(() => null);
    const tx = await line.innerText().catch(() => '');
    if (`${st} ${tx}` !== last) { last = `${st} ${tx}`; log('booklet line', st, JSON.stringify(tx)); }
    receipt.state = st; receipt.line = tx;
    if (st === 'done' || st === 'failed') break;
    await page.waitForTimeout(2000);
  }
  log('took', String(Math.round((Date.now() - t0) / 1000)), 's');
  // Sync is on: the saves made on the way must reach Firestore, so the top chip stops saying "waiting".
  const chip = page.locator('[data-chip="sync"], [data-chip="status"]').first();
  const t1 = Date.now();
  receipt.sync = await chip.innerText().catch(() => null);
  while (/waiting/.test(receipt.sync ?? '') && Date.now() - t1 < 30_000) { await page.waitForTimeout(1000); receipt.sync = await chip.innerText().catch(() => null); }
  log('sync chip', JSON.stringify(receipt.sync), 'after', String(Math.round((Date.now() - t1) / 1000)), 's');
  const appCheck = receipt.calls.filter((c) => /exchangeRecaptchaEnterpriseToken/.test(c.path));
  const model = receipt.calls.filter((c) => /generateContent|streamGenerateContent/.test(c.path));
  log('app check calls', JSON.stringify(appCheck.map((c) => c.status)), 'model calls', JSON.stringify(model.map((c) => c.status)), 'carrying', JSON.stringify(receipt.modelHeaders));
  receipt.pass = receipt.state === 'done' && appCheck.some((c) => c.status === 200) && model.some((c) => c.status === 200) && !/waiting/.test(receipt.sync ?? '') && !/^0 rules/.test(receipt.line ?? '');
  log(receipt.pass ? 'PASS' : 'FAIL');
} catch (e) {
  receipt.error = String(e?.message ?? e).split('\n')[0];
  log('FAIL', receipt.error);
} finally {
  if (page) await page.screenshot({ path: join(RECEIPTS, `${tag}.png`) }).catch(() => {});
  await browser?.close().catch(() => {});
  receipt.chromeStopped = await side.stop();
  writeFileSync(join(RECEIPTS, `${tag}.json`), JSON.stringify(receipt, null, 2));
  log('receipt', join(RECEIPTS, `${tag}.json`));
}
process.exitCode = receipt.pass ? 0 : 1;
