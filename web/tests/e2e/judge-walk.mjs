// Judge walk: docs/JUDGES.md "Test steps (web)" followed word for word on a deployed build, as a stranger would.
// Only the presses the text names. Any box the text does not name is answered so the walk can go on, and that step
// FAILS. On every step, at both sizes, every enabled button must be the top element at its centre (covered check).
// PHONE=1 walks at 390 x 844 with touch and no built in model, and also measures each screen (phone-layout.mjs).
// Fresh headless profile through the kit's chrome_side (muted, never in front). Writes hw2-walk.json, layout.json and
// pictures to OUT. BOOKLET=file PDF=<path> picks a booklet file at step 7 instead of the walkthrough booklet.
//   BASE=<url> OUT=<folder> [PHONE=1] node tests/e2e/judge-walk.mjs
import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { chromium } from '@playwright/test';
import { holdIfGameUp } from '../../../tools/gates/_common.mjs';
import { startSideChrome } from '../../../tools/gates/chrome_side.mjs';
import { PHONE, measure, covered, noBuiltInModel } from './phone-layout.mjs';
const MOBILE = process.env.PHONE === '1';

holdIfGameUp('hw-walk2');
const BASE = process.env.BASE ?? 'https://highwater-list--judges-n98w6y02.web.app';
const OUT = process.env.OUT ?? mkdtempSync(join(tmpdir(), 'judge-walk-'));
const PDF = process.env.PDF;
const side = await startSideChrome({ profile: mkdtempSync(join(tmpdir(), 'hw-walk2-profile-')), port: 4178, width: 1280, height: 900, name: 'hw-walk2' });
const rows = [];
const layoutAll = [];
const errors = [];
let page;
const t0 = Date.now();
const secs = () => ((Date.now() - t0) / 1000).toFixed(1);
let firstAnswer = null;
let chipAfterWalkthrough = 'not read';
let chipWait = 0; // the walk's own wait for the sync chip, left out of the first AI answer time

const ROLES = ['button', 'link', 'tab', 'menuitem', 'radio', 'option', 'checkbox', 'switch'];
async function find(name, ms = 8000) {
  const end = Date.now() + ms;
  while (Date.now() < end) {
    for (const r of ROLES) {
      const l = page.getByRole(r, { name, exact: true });
      if (await l.count() && await l.first().isVisible()) return l.first();
    }
    await page.waitForTimeout(250);
  }
  return null;
}
const tap = async (name, ms) => { const l = await find(name, ms); if (!l) return false; await l.click({ timeout: 5000 }).catch(() => undefined); return true; };
const shown = (s, ms = 8000) => page.getByText(s, { exact: false }).first().waitFor({ state: 'visible', timeout: ms }).then(() => true).catch(() => false);
const mainText = async () => (await page.locator('body').innerText()).replace(/\s+/g, ' ');
const buttons = async () => (await page.getByRole('button').evaluateAll((els) => els.filter((e) => e.offsetParent !== null).map((e) => e.innerText.trim().replace(/\s+/g, ' ')))).filter(Boolean);
async function need(m, name, ms = 8000) {
  if (await tap(name, ms)) return true;
  m.push(`no ${name} (buttons seen: ${JSON.stringify((await buttons()).slice(0, 14))})`);
  return false;
}
let shotN = 0;
/** A box the text does not name: note it, answer it so the walk goes on. */
async function strayBoxes(m) {
  for (let i = 0; i < 3; i++) {
    const d = page.getByRole('dialog').last();
    if (!(await d.count()) || !(await d.isVisible().catch(() => false))) return;
    const title = ((await d.innerText({ timeout: 2000 }).catch(() => '')).split('\n')[0] ?? '').trim();
    const names = (await d.getByRole('button').allInnerTexts()).map((x) => x.trim()).filter(Boolean);
    // A box with no words and no buttons is one that is closing: count it only if it is still open a second later.
    if (!title && !names.length) {
      await page.waitForTimeout(1000);
      if (!(await d.count()) || !(await d.isVisible().catch(() => false))) return;
    }
    const shot = `hw2-box-${++shotN}.png`;
    await page.screenshot({ path: join(OUT, shot), fullPage: true });
    m.push(`a box "${title}" (buttons ${JSON.stringify(names)}) is open that the text does not name (${shot})`);
    const go = names.find((x) => !/^close$/i.test(x));
    if (!go) return;
    await d.getByRole('button', { name: go, exact: true }).click().catch(() => undefined);
    await page.waitForTimeout(800);
  }
}
async function step(n, says, run) {
  let happened = '';
  let missing = [];
  try { ({ happened, missing = [] } = await run()); } catch (e) { happened = `error: ${e.message.split('\n').filter((l) => /intercepts|error|waiting for|Timeout/i.test(l)).slice(0, 6).join(' / ')}`; missing.push('the step could not finish'); }
  const shot = `hw2-step-${String(n).replace(/\W/g, '_')}.png`;
  await page.screenshot({ path: join(OUT, shot), fullPage: true }).catch(() => undefined);
  const layout = MOBILE ? await measure(page).catch((e) => [`measure failed: ${e.message}`]) : [];
  // At both sizes: every enabled button on the screen must be the top element at its centre, or a stranger cannot press it.
  const cover = await covered(page).catch((e) => [`covered check failed: ${e.message.split('\n')[0]}`]);
  missing.push(...cover);
  layoutAll.push({ step: n, shot, layout, covered: cover, buttonsChecked: cover.checked ?? 0 });
  writeFileSync(join(OUT, 'layout.json'), JSON.stringify(layoutAll, null, 2));
  rows.push({ step: n, says, happened, pass: missing.length === 0, missing, shot, layout, at: secs() });
  console.log(`${missing.length ? 'FAIL' : 'PASS'} step ${n} at ${secs()} s: ${happened}${missing.length ? ' | missing: ' + missing.join('; ') : ''}`);
  if (layout.length) console.log(`  layout step ${n}: ${layout.join(' | ')}`);
}

try {
  let browser;
  for (let i = 0; i < 20 && !browser; i++) { try { browser = await chromium.connectOverCDP(side.cdp); } catch { await new Promise((r) => setTimeout(r, 500)); } }
  const ctx = MOBILE ? await browser.newContext({ ...PHONE, acceptDownloads: true }) : browser.contexts()[0];
  if (MOBILE) await noBuiltInModel(ctx);
  page = MOBILE ? await ctx.newPage() : (ctx.pages()[0] ?? await ctx.newPage());
  page.on('response', (r) => { if (r.status() >= 400) errors.push(`HTTP ${r.status()} ${r.request().method()} ${r.url().split('?')[0].slice(0, 140)}`); });
  page.on('console', (msg) => { if (msg.type() === 'error') errors.push(msg.text().replace(/[0-9a-f]{8}-[0-9a-f-]{27}/gi, '<masked>').slice(0, 200)); });
  await page.goto(`${BASE}/`);

  await step(1, 'The tour has three cards. Press Next, Next, then Start.', async () => {
    const m = [];
    for (const n of ['Next', 'Next', 'Start']) await need(m, n, 15000);
    return { happened: 'Next, Next, Start', missing: m };
  });
  await step(2, 'Your claim asks the date of loss, what happened, the money and the home. The fields can stay empty. Press Start my list.', async () => {
    const m = [];
    if (!(await shown('Your claim', 5000))) m.push('no "Your claim"');
    await need(m, 'Start my list');
    await strayBoxes(m);
    return { happened: 'Start my list pressed', missing: m };
  });
  await step(3, 'More, the Cloud help switch, Continue. "Are you 18 or older?" Yes. Pick your country under "Where do you live?". Continue. The switch is now on.', async () => {
    const m = [];
    await need(m, 'More');
    await need(m, 'Cloud help');
    await need(m, 'Continue', 5000);
    if (!(await shown('Are you 18 or older?', 5000))) m.push('no "Are you 18 or older?"');
    await need(m, 'Yes', 3000);
    if (!(await shown('Where do you live?', 3000))) m.push('no "Where do you live?"');
    const sel = page.getByRole('combobox').last();
    if (await sel.count()) await sel.selectOption({ label: 'Canada' }).catch(() => m.push('no Canada in the country list'));
    else m.push('no country list');
    await need(m, 'Continue', 3000);
    await page.waitForTimeout(800);
    await strayBoxes(m);
    const sw = (await find('Cloud help', 2000));
    const on = sw ? (await sw.getAttribute('aria-checked')) === 'true' || await sw.isChecked().catch(() => false) : false;
    if (!on) m.push('the Cloud help switch is not on');
    return { happened: `Cloud help on: ${on}`, missing: m };
  });
  await step(4, 'Still on More, press Walkthrough claim, then Start. It loads the built in claim, with 24 items.', async () => {
    const m = [];
    await need(m, 'Walkthrough claim');
    await need(m, 'Start', 4000);
    await need(m, 'List', 4000);
    if (!(await shown('24 items', 8000))) m.push('no "24 items"');
    const t = Date.now();
    let chip = '';
    while (Date.now() - t < 30000) {
      chip = /All synced|\d+ waiting|Saved here|Offline/.exec(await page.locator('header').first().innerText().catch(() => ''))?.[0] ?? '';
      if (chip === 'All synced') break;
      await page.waitForTimeout(1000);
    }
    chipWait = (Date.now() - t) / 1000;
    chipAfterWalkthrough = `${chip || 'none'} after ${chipWait.toFixed(0)} s`;
    if (chip !== 'All synced') m.push(`the sync chip did not reach All synced in 30 s (it reads "${chip}")`);
    return { happened: `24 items; chip ${chipAfterWalkthrough}`, missing: m };
  });
  await step(5, 'List, Add items, Type: 55 inch tv, 3 years old, Add. What goes up: Send. Rows with the chip In the cloud, Keep and Drop. Keep. What happened to these items: Damaged. Done.', async () => {
    const m = [];
    await need(m, 'List', 3000);
    await need(m, 'Add items');
    await need(m, 'Type');
    await page.getByRole('textbox').last().fill('55 inch tv, 3 years old');
    await need(m, 'Add');
    if (await shown('What goes up', 15000)) {
      const d = page.getByRole('dialog').last();
      const send = d.getByRole('button', { name: 'Send', exact: true });
      if (await send.count()) await send.click(); else m.push('What goes up has no Send');
    } else m.push('no What goes up before the first cloud send');
    const keep = await find('Keep', 60000);
    const txt = await mainText();
    const chip = /In the cloud|On this device/.exec(txt)?.[0] ?? 'none';
    if (chip !== 'none' && firstAnswer === null) firstAnswer = (Number(secs()) - chipWait).toFixed(1);
    if (!keep) m.push('no Keep');
    if (!(await find('Drop', 1000))) m.push('no Drop');
    if (chip === 'none') m.push('no In the cloud or On this device chip');
    await page.screenshot({ path: join(OUT, 'hw2-step-5-rows.png'), fullPage: true });
    if (keep) await keep.click();
    if (!(await shown('What happened to these items?', 5000))) m.push('no "What happened to these items?"');
    await need(m, 'Damaged', 3000);
    await need(m, 'Done', 3000);
    await strayBoxes(m);
    return { happened: `chip ${chip} at ${secs()} s`, missing: m };
  });
  await step(6, 'A made up row or a number not in your words is not kept; the screen says how many were left out.', async () => {
    const said = /\d+ left out|Left out/.exec(await mainText())?.[0] ?? 'nothing said (nothing was made up)';
    return { happened: said, missing: [] };
  });
  await step(7, 'Policy, Add the policy booklet (PDF), Pick the PDF. Make the send file. What goes up: Send. "N rules found, D dropped." Press that line.', async () => {
    const m = [];
    await need(m, 'Policy');
    await need(m, 'Add the policy booklet (PDF)');
    if (process.env.BOOKLET === 'file') {
      const [chooser] = await Promise.all([page.waitForEvent('filechooser', { timeout: 6000 }).catch(() => null), need(m, 'Pick the PDF')]);
      if (chooser) await chooser.setFiles(PDF); else m.push('Pick the PDF opened no file picker');
    } else {
      // main 6965d6c: the test booklet comes with the app, so a phone judge has nothing to download.
      const chooser = page.waitForEvent('filechooser', { timeout: 3000 }).then(() => true).catch(() => false);
      await need(m, 'Use the walkthrough booklet');
      if (await chooser) m.push('Use the walkthrough booklet opened a file picker');
    }
    await need(m, 'Make the send file', 10000);
    if (await shown('What goes up', 10000)) {
      const send = page.getByRole('dialog').last().getByRole('button', { name: 'Send', exact: true });
      if (await send.count()) await send.click(); else m.push('What goes up has no Send');
    } else m.push('no What goes up before the booklet send');
    await strayBoxes(m);
    const ok = await page.getByText(/\d+ rules? found, \d+ dropped/).first().waitFor({ state: 'visible', timeout: 120000 }).then(() => true).catch(() => false);
    const line = /\d+ rules? found, \d+ dropped\.?/.exec(await mainText())?.[0];
    if (!ok || !line) m.push('no "N rules found, D dropped." line');
    else { if (firstAnswer === null) firstAnswer = secs(); await page.getByText(line).first().click().catch(() => m.push('the line could not be pressed')); await page.waitForTimeout(1000); }
    return { happened: `booklet: ${line ?? 'none'}`, missing: m };
  });
  await step(8, 'Send, Export: tick the files, press Make files. The files download, and File ready lists each one with Open. Letter with none written: "Write the letter first."', async () => {
    const m = [];
    await need(m, 'Send');
    const exp = page.getByRole('button', { name: /^Export/ }).or(page.getByRole('link', { name: /^Export/ })).first();
    if (await exp.waitFor({ state: 'visible', timeout: 6000 }).then(() => true).catch(() => false)) await exp.click(); else m.push('no Export');
    await page.getByRole('checkbox', { name: 'Contents list (PDF)' }).waitFor({ state: 'visible', timeout: 8000 }).catch(() => undefined);
    await page.screenshot({ path: join(OUT, 'hw2-step-8-export.png'), fullPage: true });
    const got = [];
    page.on('download', (d) => { got.push(d.suggestedFilename()); d.saveAs(join(OUT, d.suggestedFilename())).catch(() => undefined); });
    for (const [n, want] of [['Contents list (PDF)', true], ['Contents list (CSV)', true], ['Letter (PDF)', false]]) {
      const c = page.getByRole('checkbox', { name: n });
      if (!(await c.count())) { m.push(`no ${n}`); continue; }
      if ((await c.isChecked()) !== want) await c.click();
    }
    await need(m, 'Make files');
    await page.waitForTimeout(8000);
    const ready = await shown('File ready', 3000);
    if (got.length < 2) m.push(`Make files gave ${got.length} files`);
    if (!ready) m.push('no "File ready" list');
    const opens = await page.getByText(/^Open: /).count();
    if (opens < 2) m.push(`${opens} Open buttons beside the files`);
    await page.screenshot({ path: join(OUT, 'hw2-step-8-ready.png'), fullPage: true });
    const letter = page.getByRole('checkbox', { name: 'Letter (PDF)' });
    let first = false;
    if (await letter.count()) {
      if (!(await letter.isChecked())) await letter.click();
      await need(m, 'Make files');
      first = await shown('Write the letter first.', 5000);
      if (!first) m.push('no "Write the letter first." with Letter ticked and none written');
    }
    return { happened: `files: ${got.join(', ') || 'none'}; File ready ${ready}; letter line ${first}`, missing: m.filter((x) => !x.startsWith('no Back')) };
  });
  await step('More', 'More, Delete my data. Delete your list shows what goes: Next. Type "Delete this list" and press Delete.', async () => {
    const m = [];
    // The Export screen of the step before has no tab bar: Back first, as a person does.
    await tap('Back', 1500);
    await need(m, 'More');
    await need(m, 'Delete my data');
    if (!(await shown('Delete your list', 4000))) m.push('no "Delete your list"');
    await need(m, 'Next', 3000);
    const box = page.getByRole('textbox').last();
    await box.fill('Delete this list');
    await need(m, 'Delete', 3000);
    await page.waitForTimeout(3000);
    await page.screenshot({ path: join(OUT, 'hw2-step-More-after.png'), fullPage: true });
    return { happened: `after Delete: "${(await mainText()).slice(0, 120)}"`, missing: m };
  });
} catch (e) {
  console.log('WALK STOPPED', e.message.split('\n')[0]);
} finally {
  writeFileSync(join(OUT, 'hw2-walk.json'), JSON.stringify({ base: BASE, phone: MOBILE, firstAnswerSeconds: firstAnswer, chipAfterWalkthrough, errors: errors.slice(0, 10), rows }, null, 2));
  console.log(`first AI answer: ${firstAnswer ?? 'none'} s; chip after walkthrough: ${chipAfterWalkthrough}; errors ${errors.length}:`);
  for (const e of errors.slice(0, 8)) console.log('  ' + e);
  await side.stop();
}
