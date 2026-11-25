// Cover picture (3:2) and gallery pictures, made from the live app.
// 1. Walks the live site with the app's own judge walk at phone size (PHONE=1), pictures into a fresh folder.
// 2. Opens the live site again and reads its own colours and fonts from the page, so the pictures use today's look.
// 3. Builds, inside that page, a 1800 x 1200 thumbnail (app name, the answer as large type, two phone screens)
//    and one 1800 x 1200 gallery picture per chosen step (caption beside a phone 900 px wide), in judge walk order.
// Redo after a redesign: from the repo root, `node docs/submission/make-pictures.mjs`
// (SHOTS=<folder> reuses the pictures of an earlier walk instead of walking again).
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(HERE, '..', '..');
const cfg = JSON.parse(readFileSync(join(HERE, 'pictures.json'), 'utf8'));
// Playwright from this repo's web/node_modules; PLAYWRIGHT_DIR points elsewhere (a worktree with no install).
const pwDir = process.env.PLAYWRIGHT_DIR ?? join(ROOT, 'web', 'node_modules', 'playwright');
const { chromium } = await import(pathToFileURL(join(pwDir, 'index.mjs')).href);

let shots = process.env.SHOTS;
if (!shots) {
  shots = mkdtempSync(join(tmpdir(), 'walk-pictures-'));
  const r = spawnSync(process.execPath, [cfg.walk], {
    cwd: join(ROOT, 'web'), stdio: 'inherit', timeout: 900_000,
    env: { ...process.env, BASE: cfg.base, OUT: shots, PHONE: '1', GAME_GUARD_ALLOW: process.env.GAME_GUARD_ALLOW ?? '1' },
  });
  if (r.status !== 0) console.log(`walk exit ${r.status}: pictures may be missing; each one is checked below`);
}

const VIEW_H = cfg.phoneHeight ?? 844; // CSS px of the phone screen the walk used
const screen = (file) => {
  const p = join(shots, file);
  return `data:image/png;base64,${readFileSync(p).toString('base64')}`;
};
const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;');

const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
const page = await browser.newPage({ viewport: { width: 1800, height: 1200 }, deviceScaleFactor: 1 });
await page.goto(cfg.base, { waitUntil: 'load' });
await page.waitForTimeout(4000);
const look = await page.evaluate((accentText) => {
  const cs = (el) => (el ? getComputedStyle(el) : null);
  const body = cs(document.body);
  const title = cs(document.querySelector('h1, h2, .title')) ?? body;
  let accent = null;
  for (const b of document.querySelectorAll('button, a')) {
    const bg = cs(b).backgroundColor;
    if ((accentText && b.textContent.trim() === accentText) || (!accentText && bg && !/rgba?\(0, 0, 0, 0\)|transparent/.test(bg) && bg !== body.backgroundColor)) { accent = bg; break; }
  }
  return { bg: body.backgroundColor, text: body.color, font: body.fontFamily, titleFont: title.fontFamily, accent };
}, cfg.accentButton ?? null);
if (cfg.colors) Object.assign(look, cfg.colors);
// The cover line and step numbers are text: they need 4.5 to 1 on the background (frames are decoration).
const light = (c) => {
  const v = c.startsWith('#') ? [1, 3, 5].map((i) => parseInt(c.slice(i, i + 2), 16)) : c.match(/\d+/g).slice(0, 3).map(Number);
  const [r, g, b] = v.map((x) => { const y = x / 255; return y <= 0.03928 ? y / 12.92 : ((y + 0.055) / 1.055) ** 2.4; });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const ratio = (Math.max(light(look.accent), light(look.bg)) + 0.05) / (Math.min(light(look.accent), light(look.bg)) + 0.05);
if (ratio < 4.5) throw new Error(`accent ${look.accent} is ${ratio.toFixed(2)} to 1 on ${look.bg} (needs 4.5): set colors.accent in pictures.json`);
console.log('look read from the live page:', JSON.stringify(look));

// Crop each walk picture to the phone screen the person saw (the walk saves the whole page).
async function screenShot(file) {
  const meta = await page.evaluate(async (src) => { const i = new Image(); i.src = src; await i.decode(); return { w: i.naturalWidth, h: i.naturalHeight }; }, screen(file));
  return { src: screen(file), w: meta.w, h: Math.min(meta.h, Math.round(VIEW_H * meta.w / 390)) };
}
async function phoneShot(file) {
  // The phone screen the person saw, cut just below its last content (a short screen does not leave a tall empty phone).
  const meta = await page.evaluate(async ({ src, viewH }) => {
    const i = new Image(); i.src = src; await i.decode();
    const w = i.naturalWidth; const full = Math.min(i.naturalHeight, Math.round(viewH * w / 390));
    const c = Object.assign(document.createElement('canvas'), { width: w, height: full });
    const g = c.getContext('2d'); g.drawImage(i, 0, 0);
    const px = g.getImageData(0, 0, w, full).data;
    const at = (x, y) => (y * w + x) * 4;
    const base = [px[at(2, full - 2)], px[at(2, full - 2) + 1], px[at(2, full - 2) + 2]];
    let last = 0;
    for (let y = full - 1; y >= 0 && !last; y--) {
      for (let x = 0; x < w; x += 2) {
        const k = at(x, y);
        if (Math.abs(px[k] - base[0]) + Math.abs(px[k + 1] - base[1]) + Math.abs(px[k + 2] - base[2]) > 24) { last = y; break; }
      }
    }
    return { w, h: Math.min(full, last + Math.round(28 * w / 390)) };
  }, { src: screen(file), viewH: VIEW_H });
  return { src: screen(file), w: meta.w, h: meta.h };
}
/**
 * A gallery phone drawn [maxW] wide and at most [maxH] tall, so its words read at thumbnail size. A screen taller than
 * that shows its top part (where each step's point is), with a fade at the cut so it does not end in a hard edge.
 */
const bigPhone = (s, maxH, maxW) => {
  const h = Math.min(maxH, Math.round(maxW * s.h / s.w));
  const cut = Math.round(maxW * s.h / s.w) > maxH;
  return `<div class="phone big${cut ? ' cut' : ''}" style="width:${maxW}px;height:${h}px"><img src="${s.src}" style="width:${maxW}px"></div>`;
};
const phone = (s, height) => {
  const w = Math.round(s.w * height / s.h);
  return `<div class="phone" style="width:${w}px;height:${height}px"><img src="${s.src}" style="width:${w}px"></div>`;
};
const css = `
  * { box-sizing: border-box; margin: 0; }
  html, body { margin: 0 !important; padding: 0 !important; max-width: none !important; width: 1800px; height: 1200px; overflow: hidden; background: ${look.bg}; color: ${look.text}; font-family: ${look.font}; }
  .wrap { position: absolute; inset: 0; display: flex; align-items: center; gap: 44px; padding: 24px 40px 24px 64px; }
  .words { flex: 1; min-width: 0; }
  h1 { font-family: ${look.titleFont}; font-size: 100px; line-height: 1.02; font-weight: 700; }
  .answer { font-family: ${look.titleFont}; font-size: 76px; line-height: 1.12; font-weight: 700; margin-top: 44px; color: ${look.accent ?? look.text}; }
  .sub { font-size: 40px; line-height: 1.35; margin-top: 36px; opacity: .88; }
  .phones { display: flex; gap: 36px; }
  .phone { box-sizing: content-box; overflow: hidden; border-radius: 40px; border: 8px solid ${look.frame ?? look.accent ?? look.text}; background: ${look.bg}; flex: none; }
  .phone img { display: block; }
  .phone.big { position: relative; }
  .phone.cut::after { content: ""; position: absolute; left: 0; right: 0; bottom: 0; height: 120px; background: linear-gradient(to bottom, transparent, ${look.bg}); }
  .g { display: flex; align-items: center; gap: 70px; height: 100%; padding: 50px 70px; }
  .g .cap { flex: 1; min-width: 0; }
  .g .n { font-family: ${look.titleFont}; font-size: 40px; font-weight: 700; color: ${look.accent ?? look.text}; }
  .g .t { font-family: ${look.titleFont}; font-size: 76px; line-height: 1.08; font-weight: 700; margin-top: 18px; }
  .g .d { font-size: 40px; line-height: 1.35; margin-top: 26px; opacity: .88; }
  .g .app { font-family: ${look.titleFont}; font-size: 34px; font-weight: 700; margin-bottom: 40px; opacity: .8; }
`;
async function render(html, out) {
  // Keep the live page's head (its font files and rules); replace only the body, so the app's own fonts draw it.
  await page.evaluate(({ css, html }) => {
    let s = document.getElementById('pictures-style');
    if (!s) { s = document.createElement('style'); s.id = 'pictures-style'; document.head.appendChild(s); }
    s.textContent = css;
    document.body.replaceWith(Object.assign(document.createElement('body'), { innerHTML: html }));
  }, { css, html });
  await page.evaluate(async () => { for (const f of document.fonts) if (f.status !== 'loaded') await f.load().catch(() => {}); });
  await page.evaluate(() => Promise.all([...document.images].map((i) => i.decode())));
  await page.evaluate(() => document.fonts.ready);
  // A phone shows its whole width: the screen inside the frame is never trimmed by the frame.
  const trimmed = await page.evaluate(() => [...document.querySelectorAll('.phone')]
    .map((p) => p.querySelector('img').getBoundingClientRect().width - p.clientWidth).filter((over) => over > 0.5));
  if (trimmed.length) throw new Error(`${out}: ${trimmed.length} phone screens trimmed at the right by ${trimmed[0].toFixed(0)} px`);
  await page.screenshot({ path: out, type: 'png' });
  console.log('wrote', out);
}

const outDir = join(ROOT, cfg.out ?? 'docs/submission');
mkdirSync(outDir, { recursive: true });
const thumbs = [];
for (const f of cfg.thumbnail.screens) thumbs.push(await screenShot(f));
// The words at the left, large; the phones fill the picture's height.
await render(`<div class="wrap"><div class="words"><h1>${esc(cfg.app)}</h1><div class="answer">${esc(cfg.thumbnail.answer)}</div>`
  + (cfg.thumbnail.sub ? `<div class="sub">${esc(cfg.thumbnail.sub)}</div>` : '')
  + `</div><div class="phones">${thumbs.map((s) => phone(s, 1152)).join('')}</div></div>`, join(outDir, 'thumbnail-3x2.png'));

const list = [];
for (const [i, g] of cfg.gallery.entries()) {
  const s = await phoneShot(g.screen);
  const name = `gallery-${String(i + 1).padStart(2, '0')}.png`;
  await render(`<div class="g"><div class="cap"><div class="app">${esc(cfg.app)}</div><div class="n">${i + 1} of ${cfg.gallery.length}</div>`
    + `<div class="t">${esc(g.title)}</div>${g.detail ? `<div class="d">${esc(g.detail)}</div>` : ''}</div>${bigPhone(s, 1100, 900)}</div>`, join(outDir, name));
  list.push({ file: name, from: g.screen, title: g.title });
}
writeFileSync(join(outDir, 'pictures.made.json'), JSON.stringify({ base: cfg.base, colors: { bg: look.bg, text: look.text, accent: look.accent }, thumbnail: cfg.thumbnail.screens, gallery: list }, null, 2) + '\n');
await browser.close();
