// The contents list PDF and the letter PDF (6m), made on the device with pdf-lib.
// Spec A 3545 and spec C R48: the app's licensed fonts (shared/fonts) are embedded, only the letters used. Text is
// Atkinson Hyperlegible Next and money is JetBrains Mono; a letter they lack comes from Noto Sans, and a letter no font
// has prints as a visible box. Long text wraps and is never cut; amount and count columns widen to their widest value.
// The same design as Android's ExportPdf.kt.
import { PDFDocument, rgb, type PDFFont, type PDFPage } from 'pdf-lib';
import strings from '@shared/tables/strings.en.json';
import { fill } from '@shared/logic/fill';

/** PDF words come from strings.en.json like every other line. */
const say = (key: string, vars: Record<string, string | number> = {}) => fill((strings as Record<string, string>)[key] ?? key, vars);
import { exportRows, priceIs, type CsvItem, type CsvRoom, type Labels } from '@shared/logic/csv';
import { plainAmount } from '@shared/logic/money';
import { rowValue, totals, mid } from '@shared/logic/totals';

export const PAPER = { a4: [595.28, 841.89] as [number, number], letter: [612, 792] as [number, number] };
export const paperFor = (lang = navigator.language): 'a4' | 'letter' => (/-(US|CA)$/i.test(lang) ? 'letter' : 'a4');

export interface ListPdfIn {
  appName: string; claim: { loss_date: string; currency: string; currency_places: number }; rooms: CsvRoom[]; items: CsvItem[];
  personal: { insured_name: string; address: string; policy_number: string; claim_number: string } | null;
  paper: 'a4' | 'letter'; labels: Labels; exportDate: string; money: (minor: number) => string;
  thumbs?: Map<string, Uint8Array>;
}

// Each URL is a literal, so the build ships the font files as assets.
const FONT_URLS = {
  text: new URL('../../../shared/fonts/AtkinsonHyperlegibleNext-Regular.ttf', import.meta.url),
  textBold: new URL('../../../shared/fonts/AtkinsonHyperlegibleNext-Bold.ttf', import.meta.url),
  mono: new URL('../../../shared/fonts/JetBrainsMono-Regular.ttf', import.meta.url),
  monoBold: new URL('../../../shared/fonts/JetBrainsMono-Bold.ttf', import.meta.url),
  noto: new URL('../../../shared/fonts/NotoSans-Regular.ttf', import.meta.url),
  notoBold: new URL('../../../shared/fonts/NotoSans-Bold.ttf', import.meta.url),
};
type FaceName = keyof typeof FONT_URLS;

let fontCache: Promise<Record<FaceName, Uint8Array>> | null = null;
async function fontBytes(u: URL): Promise<Uint8Array> {
  if (u.protocol === 'file:') {
    // Unit tests run in Node, where fetch cannot read a file URL. The name is a variable so the build leaves it alone.
    const fsName = 'node:fs/promises';
    const fs = (await import(/* @vite-ignore */ fsName)) as { readFile(p: URL): Promise<Uint8Array> };
    return new Uint8Array(await fs.readFile(u));
  }
  const r = await fetch(u);
  if (!r.ok) throw new Error(`pdf font ${u.pathname}: HTTP ${r.status}`);
  return new Uint8Array(await r.arrayBuffer());
}
function loadFonts(): Promise<Record<FaceName, Uint8Array>> {
  if (!fontCache) {
    fontCache = Promise.all((Object.keys(FONT_URLS) as FaceName[]).map(async (k) => [k, await fontBytes(FONT_URLS[k])] as const))
      .then((pairs) => Object.fromEntries(pairs) as Record<FaceName, Uint8Array>);
    fontCache.catch(() => { fontCache = null; });
  }
  return fontCache;
}

/** One embedded font and the letters it has. */
interface Face { pdf: PDFFont; has(cp: number): boolean }

/** The box a letter no font has prints as (JetBrains Mono has it). */
const BOX = 0x25a1;

class Writer {
  doc!: PDFDocument; page!: PDFPage; y = 0; size: [number, number];
  faces!: Record<FaceName, Face>;
  readonly m = 40;
  constructor(size: [number, number]) { this.size = size; }
  async init() {
    this.doc = await PDFDocument.create();
    // Loaded only when a PDF is made: fontkit is large and the first screen must stay small (T31).
    const fontkit = (await import('@pdf-lib/fontkit')).default;
    this.doc.registerFontkit(fontkit);
    const fixed = new Date('2026-01-01T00:00:00Z');
    this.doc.setTitle(''); this.doc.setAuthor(''); this.doc.setCreator(''); this.doc.setProducer(''); this.doc.setCreationDate(fixed); this.doc.setModificationDate(fixed);
    const bytes = await loadFonts();
    const faces = {} as Record<FaceName, Face>;
    for (const k of Object.keys(FONT_URLS) as FaceName[]) {
      const pdf = await this.doc.embedFont(bytes[k], { subset: true });
      const fk = fontkit.create(bytes[k]) as unknown as { hasGlyphForCodePoint(cp: number): boolean };
      const seen = new Map<number, boolean>();
      faces[k] = { pdf, has: (cp) => { let v = seen.get(cp); if (v === undefined) { v = fk.hasGlyphForCodePoint(cp); seen.set(cp, v); } return v; } };
    }
    this.faces = faces;
    this.newPage();
  }
  chain(bold: boolean, money: boolean): Face[] {
    const f = this.faces;
    if (money) return bold ? [f.monoBold, f.notoBold] : [f.mono, f.noto];
    return bold ? [f.textBold, f.notoBold, f.monoBold] : [f.text, f.noto, f.mono];
  }
  /** The text cut into runs, each in the first font of the chain that has its letters; never a "?" or a lost accent. */
  runs(s: string, chain: Face[]): Array<[Face, string]> {
    const out: Array<[Face, string]> = [];
    for (const ch of s.normalize('NFC')) {
      let cp = ch.codePointAt(0)!;
      if (cp < 0x20 || cp === 0x7f) cp = 0x20;
      let face = chain.find((f) => f.has(cp));
      if (!face) { face = this.faces.mono; cp = BOX; }
      const last = out[out.length - 1];
      if (last && last[0] === face) last[1] += String.fromCodePoint(cp); else out.push([face, String.fromCodePoint(cp)]);
    }
    return out;
  }
  width(s: string, size: number, bold = false, money = false): number {
    return this.runs(s, this.chain(bold, money)).reduce((n, [f, r]) => n + f.pdf.widthOfTextAtSize(r, size), 0);
  }
  /** s split into lines no wider than maxW: at spaces, and inside a word only when the word alone is too wide. */
  lines(s: string, size: number, maxW: number, bold = false, money = false): string[] {
    const out: string[] = [];
    for (const para of s.split(/\r?\n/)) {
      let cur = '';
      for (const word of para.split(/[ \t]+/).filter(Boolean)) {
        const next = cur ? `${cur} ${word}` : word;
        if (this.width(next, size, bold, money) <= maxW) { cur = next; continue; }
        if (cur) out.push(cur);
        let piece = '';
        for (const ch of word) {
          const more = piece + ch;
          if (piece && this.width(more, size, bold, money) > maxW) { out.push(piece); piece = ch; } else piece = more;
        }
        cur = piece;
      }
      out.push(cur);
    }
    return out.length ? out : [''];
  }
  newPage() { this.page = this.doc.addPage(this.size); this.y = this.size[1] - this.m; }
  need(h: number) { if (this.y - h < this.m + 24) this.newPage(); }
  /** One line of text at x, as written (no shortening). */
  draw(s: string, x: number, size = 10, bold = false, money = false, atY = this.y, page = this.page) {
    let at = x;
    for (const [f, r] of this.runs(s, this.chain(bold, money))) {
      page.drawText(r, { x: at, y: atY, size, font: f.pdf, color: rgb(0, 0, 0) });
      at += f.pdf.widthOfTextAtSize(r, size);
    }
  }
  /** A paragraph across the page: wrapped, never cut. */
  line(s: string, size = 10, bold = false) {
    for (const l of this.lines(s, size, this.size[0] - this.m * 2, bold)) { this.need(size + 6); this.draw(l, this.m, size, bold); this.y -= size + 6; }
  }
  wrap(s: string, size = 10.5) { this.line(s, size); }
  async finish(foot: string) {
    const pages = this.doc.getPages();
    pages.forEach((p, i) => {
      this.draw(say('pdf.page', { n: i + 1, total: pages.length }), this.m, 8, false, false, 20, p);
      this.draw(foot, this.size[0] - this.m - this.width(foot, 8), 8, false, false, 20, p);
    });
    return this.doc.save({ useObjectStreams: false });
  }
}

export async function buildListPdf(o: ListPdfIn): Promise<Uint8Array> {
  const w = new Writer(PAPER[o.paper]);
  await w.init();
  const places = o.claim.currency_places;
  w.line(o.appName, 16, true);
  if (o.personal) {
    for (const l of [o.personal.insured_name, ...o.personal.address.split(/\r?\n/), o.personal.policy_number && say('pdf.policy_number', { v: o.personal.policy_number }), o.personal.claim_number && say('pdf.claim_number', { v: o.personal.claim_number })]) if (l) w.line(l);
  }
  w.line(say('pdf.loss_date', { date: o.claim.loss_date }));
  const rows = exportRows(o.items, o.rooms);
  const tot = totals(rows);
  w.line(say('pdf.total_documented', { amount: o.money(tot.documented) }), 11, true);
  if (tot.estimated) w.line(say('pdf.total_estimated', { amount: o.money(tot.estimated) }), 11, true);
  w.y -= 6;
  w.line(say('pdf.by_room'), 12, true);
  for (const r of [...o.rooms].sort((a, b) => a.order - b.order)) {
    const its = rows.filter((i) => i.room_id === r.id);
    if (its.length) w.line(say('pdf.group_row', { name: r.name, n: its.length, amount: o.money(its.reduce((n, i) => n + rowValue(i), 0)) }));
  }
  w.y -= 6;
  w.line(say('pdf.by_category'), 12, true);
  const cats = new Map<string, { n: number; v: number }>();
  for (const i of rows) { const c = cats.get(i.category) ?? { n: 0, v: 0 }; c.n++; c.v += rowValue(i); cats.set(i.category, c); }
  for (const [k, c] of cats) w.line(say('pdf.group_row', { name: o.labels.category[k] ?? k, n: c.n, amount: o.money(c.v) }));

  // The table, on new pages.
  w.newPage();
  const W = w.size[0] - w.m * 2;
  const roomName = new Map(o.rooms.map((r) => [r.id, r.name]));
  const table = rows.map((i, n) => {
    const est = i.price_state === 'estimate';
    const each = i.price_state === 'confirmed' ? plainAmount(i.unit_price_minor!, places) : est ? say('pdf.each_estimate', { amount: plainAmount(mid(i.est_low_minor!, i.est_high_minor!), places) }) : '';
    const total = i.price_state === 'none' ? '' : plainAmount(rowValue(i), places);
    const cells = [String(n + 1), roomName.get(i.room_id) ?? '', i.name, i.brand_model, String(i.qty), i.age_years == null ? '' : String(i.age_years), i.condition ? o.labels.condition[i.condition]! : '', i.damage_state ? o.labels.damage_state[i.damage_state]! : '', each, total, priceIs(i, o.labels), i.damage_note];
    return { i, cells };
  });
  const heads = ['pdf.col_no', 'pdf.col_room', 'pdf.col_item', 'pdf.col_brand', 'pdf.col_qty', 'pdf.col_age', 'pdf.col_condition', 'pdf.col_state', 'pdf.col_each', 'pdf.col_total', 'pdf.col_price_is', 'pdf.col_what'].map((k) => say(k));
  const share = [0.04, 0.1, 0.17, 0.1, 0.04, 0.04, 0.07, 0.07, 0.08, 0.08, 0.09, 0.12];
  // The number, amount and count columns are never cut or broken: they widen to their widest value, taking the room
  // from the word columns (item, brand, what happened), which wrap instead.
  const money = new Set([0, 4, 5, 8, 9]);
  for (const k of money) {
    const need = table.reduce((m, t) => Math.max(m, w.width(t.cells[k]!, 7, false, true)), 0) + 4;
    const extra = need / W - share[k]!;
    if (extra > 0) { share[k]! += extra; for (const t of [2, 3, 11]) share[t]! -= extra / 3; }
  }
  const colW = share.map((s) => s * W - 2);
  const lineH = 8.5;
  const head = () => {
    const hl = heads.map((h, k) => w.lines(h, 7, colW[k]!, true));
    const h = Math.max(...hl.map((l) => l.length)) * lineH + 4;
    w.need(h);
    let x = w.m;
    hl.forEach((ls, k) => { ls.forEach((l, r) => w.draw(l, x, 7, true, false, w.y - r * lineH)); x += share[k]! * W; });
    w.y -= h;
  };
  head();
  for (const { i, cells } of table) {
    const thumb = o.thumbs?.get(i.id);
    const cl = cells.map((c, k) => (money.has(k) ? [c] : w.lines(c, 7, colW[k]!)));
    const h = Math.max(thumb ? 40 : 0, Math.max(...cl.map((l) => l.length)) * lineH + 3.5);
    if (w.y - h < w.m + 24) { w.newPage(); head(); }
    let x = w.m;
    cl.forEach((ls, k) => { ls.forEach((l, r) => w.draw(l, x, 7, false, money.has(k), w.y - r * lineH)); x += share[k]! * W; });
    if (thumb) {
      try { const img = await w.doc.embedJpg(thumb); w.page.drawImage(img, { x: w.m + share[0]! * W, y: w.y - 38, width: 34, height: 34 }); } catch { /* a bad thumbnail is left out */ }
    }
    w.y -= h;
  }
  return w.finish(say('pdf.made_with', { app: o.appName, date: o.exportDate }));
}

export async function buildLetterPdf(text: string, paper: 'a4' | 'letter', appName: string, exportDate: string): Promise<Uint8Array> {
  const w = new Writer(PAPER[paper]);
  await w.init();
  for (const block of text.split('\n\n')) { w.wrap(block); w.y -= 8; }
  return w.finish(say('pdf.made_with', { app: appName, date: exportDate }));
}
