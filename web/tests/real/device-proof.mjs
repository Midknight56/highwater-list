// PW2 device proof: a real Chrome (tools/gates/chrome_side.mjs, headless, never in front of his game) reads a typed
// line on the device with the network off, and every row chip must read "On this device".
//
// Usage (from web/):
//   npx vite build --mode proof --outDir dist-proof
//   node tests/real/device-proof.mjs --profile <test profile dir> [--state reused|clean|fresh] [--runs 5] [--url https://...]
// --url runs on a deployed build (a Hosting preview channel) instead of a local preview of dist-proof.
// reused: the profile and the app's saved data as they are. clean: the same Chrome profile (model kept), the app's
// site data wiped first. fresh: a new empty Chrome profile each run (Chrome downloads the model again).
// Every run, pass or fail, writes a receipt to tests/real/.receipts/ (git ignored): the raw model answers and router
// calls from the proof build's trace (src/ai/trace.ts), the page console, the focus samples and a picture.
// Exit 0 only when every run passes.
import { spawn, execFileSync } from 'node:child_process';
import { mkdirSync, writeFileSync, rmSync } from 'node:fs';
import { join, dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';
import { startSideChrome } from '../../../tools/gates/chrome_side.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const WEB = resolve(here, '../..');
const flag = (n, d) => { const i = process.argv.indexOf(`--${n}`); return i > 0 ? process.argv[i + 1] : d; };
const PROFILE = resolve(flag('profile', join(here, '.receipts', 'profile')));
const STATE = flag('state', 'reused');
const RUNS = Number(flag('runs', '1'));
const PORT_APP = 4194;
const PORT_CDP = 4195;
const URL_FLAG = flag('url', null);
const BASE = (URL_FLAG ?? `http://127.0.0.1:${PORT_APP}`).replace(/\/$/, '');
const LINE = '55 inch tv, 3 years old';
const RECEIPTS = join(here, '.receipts');
mkdirSync(RECEIPTS, { recursive: true });

const stamp = () => new Date().toTimeString().slice(0, 8);
const fgNow = () => execFileSync('powershell', ['-NoProfile', '-Command',
  'Add-Type -Name F -Namespace U -MemberDefinition \'[DllImport("user32.dll")] public static extern System.IntPtr GetForegroundWindow(); [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(System.IntPtr h, out uint p);\'; $p=0; [void][U.F]::GetWindowThreadProcessId([U.F]::GetForegroundWindow(), [ref]$p); (Get-Process -Id $p).ProcessName'],
  { encoding: 'utf8' }).trim();

async function serve() {
  const child = spawn(process.execPath, [join(WEB, 'node_modules/vite/bin/vite.js'), 'preview', '--outDir', 'dist-proof', '--port', String(PORT_APP), '--strictPort', '--host', '127.0.0.1'], { cwd: WEB, stdio: 'ignore' });
  for (let i = 0; i < 40; i++) {
    try { if ((await fetch(`http://127.0.0.1:${PORT_APP}/`)).ok) return child; } catch { /* not yet */ }
    await new Promise((r) => setTimeout(r, 250));
  }
  child.kill();
  throw new Error(`preview did not answer on ${PORT_APP}`);
}

async function oneRun(n) {
  const tag = `${new Date().toISOString().replace(/[:.]/g, '-')}-${STATE}-${n}`;
  const notes = [];
  const log = (...a) => { const l = `${stamp()} ${a.join(' ')}`; console.log(l); notes.push(l); };
  const receipt = { state: STATE, run: n, line: LINE, pass: false, steps: notes, console: [], focus: [], trace: null, rows: [], chips: [], error: null };
  const profile = STATE === 'fresh' ? `${PROFILE}-fresh-${n}` : PROFILE;
  if (STATE === 'fresh') rmSync(profile, { recursive: true, force: true });
  const side = await startSideChrome({ profile, port: PORT_CDP, method: 'headless', name: 'device-proof' });
  const watch = setInterval(() => { try { receipt.focus.push(fgNow()); } catch { /* skip one sample */ } }, 1000);
  let browser; let page;
  try {
    browser = await chromium.connectOverCDP(side.cdp);
    const ctx = browser.contexts()[0];
    page = ctx.pages()[0] ?? (await ctx.newPage());
    page.on('console', (m) => receipt.console.push(`${m.type()}: ${m.text().slice(0, 400)}`));
    page.on('pageerror', (e) => receipt.console.push(`pageerror: ${String(e).slice(0, 400)}`));
    log('chrome', browser.version(), 'profile', STATE);
    if (STATE === 'clean') {
      // Wiped from a blank page before the app runs (an open app can write back during the wipe), cache too (a
      // deployed page can be cached).
      await page.goto('about:blank');
      const s = await ctx.newCDPSession(page);
      await s.send('Storage.clearDataForOrigin', { origin: new URL(BASE).origin, storageTypes: 'all' });
      await s.send('Network.clearBrowserCache');
      log('site data and cache wiped');
    }
    await page.goto(`${BASE}/`, { waitUntil: 'domcontentloaded' });
    const lm = () => page.evaluate(async () => (globalThis.LanguageModel ? LanguageModel.availability({ expectedInputs: [{ type: 'image' }] }) : 'no api'));
    let avail = await lm();
    log('model', avail);
    if (avail === 'downloadable' || avail === 'downloading') {
      // A fresh profile: start the download with a real click, as the app's Get the model button does.
      await page.evaluate(() => { const b = document.createElement('button'); b.id = '__dl'; b.style.cssText = 'position:fixed;top:0;left:0;width:40px;height:40px;z-index:99999'; b.onclick = () => { LanguageModel.create({ expectedInputs: [{ type: 'text' }, { type: 'image' }] }).catch(() => {}); }; document.body.appendChild(b); });
      await page.click('#__dl');
      const end = Date.now() + 20 * 60_000;
      while (avail !== 'available' && Date.now() < end) { await page.waitForTimeout(10_000); avail = await lm(); }
      log('model after download', avail);
      await page.reload({ waitUntil: 'domcontentloaded' });
    }
    const by = (name) => page.getByRole('button', { name, exact: true });
    await page.locator('main [data-screen]').first().waitFor();
    const first = await page.locator('main [data-screen]').first().getAttribute('data-screen');
    log('first screen', first);
    if (first === 'S1') { await by('Next').click(); await by('Next').click(); await by('Start').click(); }
    if (first === 'S1' || first === 'S2') { await page.locator('[data-screen="S2"]').waitFor(); await page.getByRole('button', { name: 'Start my list' }).click(); }
    if (first !== 'S1' && first !== 'S2' && first !== 'S3') await page.goto(`${BASE}/#/list`, { waitUntil: 'domcontentloaded' });
    await page.locator('[data-screen="S3"]').waitFor();
    await ctx.setOffline(true);
    await page.waitForTimeout(1000);
    log('navigator.onLine', String(await page.evaluate(() => navigator.onLine)));
    log(await page.evaluate(() => fetch('https://firestore.googleapis.com/', { mode: 'no-cors' }).then(() => 'fetch reached the network', (e) => `fetch failed: ${e.message}`)));
    await page.locator('[data-room]').first().click();
    await page.locator('[data-screen="S4"]').getByRole('button', { name: 'Type', exact: true }).click();
    const sheet = page.locator('[role=dialog][data-screen="S6"]');
    await sheet.waitFor();
    await sheet.getByPlaceholder(LINE).fill(LINE);
    const t0 = Date.now();
    await sheet.getByRole('button', { name: 'Add', exact: true }).click();
    // Done when a row shows, or the line ends some other way (plain row, a message, the input enabled again).
    await sheet.locator('[data-proposal]').first().waitFor({ timeout: 120_000 });
    log('read took', String(Date.now() - t0), 'ms');
    receipt.rows = await sheet.locator('[data-proposal]').evaluateAll((els) => els.map((e) => e.getAttribute('data-proposal')));
    receipt.chips = await sheet.locator('[data-proposal] [data-chip]').allTextContents();
    log('rows', JSON.stringify(receipt.rows), 'chips', JSON.stringify(receipt.chips));
    const front = receipt.focus.filter((p) => /chrome/i.test(p));
    log('focus samples', String(receipt.focus.length), 'chrome in front', String(front.length));
    receipt.pass = receipt.chips.length > 0 && receipt.chips.every((c) => c === 'On this device') && front.length === 0;
    log(receipt.pass ? 'PASS' : 'FAIL');
  } catch (e) {
    receipt.error = String(e?.message ?? e).split('\n')[0];
    log('FAIL', receipt.error);
  } finally {
    clearInterval(watch);
    if (page) {
      receipt.trace = await page.evaluate(() => globalThis.__modelTrace ?? null).catch(() => null);
      receipt.screen = await page.evaluate(() => document.body.innerText.replace(/\s+/g, ' ').slice(0, 2000)).catch(() => '');
      await page.screenshot({ path: join(RECEIPTS, `${tag}.png`) }).catch(() => {});
    }
    await browser?.close().catch(() => {});
    receipt.chromeStopped = await side.stop();
    // A fresh profile holds its own copy of the model (about 4 GB): removed after its run.
    if (STATE === 'fresh' && receipt.chromeStopped) rmSync(profile, { recursive: true, force: true });
    writeFileSync(join(RECEIPTS, `${tag}.json`), JSON.stringify(receipt, null, 2));
    log('receipt', join(RECEIPTS, `${tag}.json`), 'trace', receipt.trace ? `${receipt.trace.answers.length} answers, ${receipt.trace.calls.length} calls` : 'none');
  }
  return receipt.pass;
}

const server = URL_FLAG ? null : await serve();
console.log('app at', BASE);
let passed = 0;
try {
  for (let n = 1; n <= RUNS; n++) { if (await oneRun(n)) passed++; }
} finally {
  server?.kill();
}
console.log(`device-proof [${STATE}]: ${passed} of ${RUNS} pass`);
process.exitCode = passed === RUNS ? 0 : 1;
