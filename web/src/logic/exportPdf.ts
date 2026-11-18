// The contents list PDF and the letter PDF (6m), made on the device with pdf-lib.
import { PDFDocument, StandardFonts, rgb, type PDFFont, type PDFPage } from 'pdf-lib';
import strings from '@shared/tables/strings.en.json';
import { fill } from '@shared/logic/fill';

/** PDF words come from strings.en.json like every other line. */
const say = (key: string, vars: Record<string, string | number> = {}) => fill((strings as Record<string, string>)[key] ?? key, vars);
import { exportRows, priceIs, type CsvItem, type CsvRoom, type Labels } from '@shared/logic/csv';
import { plainAmount } from '@shared/logic/money';
import { rowValue, totals, mid } from '@shared/logic/totals';
import { winAnsi } from './pdfPages';

export const PAPER = { a4: [595.28, 841.89] as [number, number], letter: [612, 792] as [number, number] };
export const paperFor = (lang = navigator.language): 'a4' | 'letter' => (/-(US|CA)$/i.test(lang) ? 'letter' : 'a4');

export interface ListPdfIn {
  appName: string; claim: { loss_date: string; currency: string; currency_places: number }; rooms: CsvRoom[]; items: CsvItem[];
  personal: { insured_name: string; address: string; policy_number: string; claim_number: string } | null;
  paper: 'a4' | 'letter'; labels: Labels; exportDate: string; money: (minor: number) => string;
  thumbs?: Map<string, Uint8Array>;
}

class Writer {
  doc!: PDFDocument; page!: PDFPage; font!: PDFFont; bold!: PDFFont; y = 0; size: [number, number];
  readonly m = 40;
  constructor(size: [number, number]) { this.size = size; }
  async init() {
    this.doc = await PDFDocument.create();
    const fixed = new Date('2026-01-01T00:00:00Z');
    this.doc.setTitle(''); this.doc.setAuthor(''); this.doc.setCreator(''); this.doc.setProducer(''); this.doc.setCreationDate(fixed); this.doc.setModificationDate(fixed);
    this.font = await this.doc.embedFont(StandardFonts.Helvetica);
    this.bold = await this.doc.embedFont(StandardFonts.HelveticaBold);
    this.newPage();
  }
  newPage() { this.page = this.doc.addPage(this.size); this.y = this.size[1] - this.m; }
  need(h: number) { if (this.y - h < this.m + 24) this.newPage(); }
  text(s: string, x: number, size = 10, bold = false, maxW?: number) {
    let v = winAnsi(s);
    const f = bold ? this.bold : this.font;
    if (maxW) while (v.length > 1 && f.widthOfTextAtSize(v, size) > maxW) v = v.slice(0, -2) + '.';
    this.page.drawText(v, { x, y: this.y, size, font: f, color: rgb(0, 0, 0) });
  }
  line(s: string, size = 10, bold = false) { this.need(size + 6); this.text(s, this.m, size, bold, this.size[0] - this.m * 2); this.y -= size + 6; }
  wrap(s: string, size = 10.5) {
    for (const para of s.split('\n')) {
      let cur = '';
      for (const w of para.split(/\s+/).filter(Boolean)) {
        const next = cur ? `${cur} ${w}` : w;
        if (this.font.widthOfTextAtSize(winAnsi(next), size) > this.size[0] - this.m * 2 && cur) { this.line(cur, size); cur = w; } else cur = next;
      }
      this.line(cur, size);
    }
  }
  async finish(foot: string) {
    const pages = this.doc.getPages();
    pages.forEach((p, i) => {
      p.drawText(winAnsi(say('pdf.page', { n: i + 1, total: pages.length })), { x: this.m, y: 20, size: 8, font: this.font });
      const w = this.font.widthOfTextAtSize(winAnsi(foot), 8);
      p.drawText(winAnsi(foot), { x: this.size[0] - this.m - w, y: 20, size: 8, font: this.font });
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
  const cols: Array<[string, number]> = [[say('pdf.col_no'), 0.04], [say('pdf.col_room'), 0.1], [say('pdf.col_item'), 0.17], [say('pdf.col_brand'), 0.1], [say('pdf.col_qty'), 0.04], [say('pdf.col_age'), 0.04], [say('pdf.col_condition'), 0.07], [say('pdf.col_state'), 0.07], [say('pdf.col_each'), 0.08], [say('pdf.col_total'), 0.08], [say('pdf.col_price_is'), 0.09], [say('pdf.col_what'), 0.12]];
  const head = () => { let x = w.m; w.need(14); for (const [h, f] of cols) { w.text(h, x, 7, true, f * W - 2); x += f * W; } w.y -= 12; };
  head();
  const roomName = new Map(o.rooms.map((r) => [r.id, r.name]));
  for (const [n, i] of rows.entries()) {
    const thumb = o.thumbs?.get(i.id);
    const h = thumb ? 40 : 12;
    if (w.y - h < w.m + 24) { w.newPage(); head(); }
    const est = i.price_state === 'estimate';
    const each = i.price_state === 'confirmed' ? plainAmount(i.unit_price_minor!, places) : est ? say('pdf.each_estimate', { amount: plainAmount(mid(i.est_low_minor!, i.est_high_minor!), places) }) : '';
    const total = i.price_state === 'none' ? '' : plainAmount(rowValue(i), places);
    const cells = [String(n + 1), roomName.get(i.room_id) ?? '', i.name, i.brand_model, String(i.qty), i.age_years == null ? '' : String(i.age_years), i.condition ? o.labels.condition[i.condition]! : '', i.damage_state ? o.labels.damage_state[i.damage_state]! : '', each, total, priceIs(i, o.labels), i.damage_note];
    let x = w.m;
    cells.forEach((c, k) => { w.text(c, x, 7, false, cols[k]![1] * W - 2); x += cols[k]![1] * W; });
    if (thumb) {
      try { const img = await w.doc.embedJpg(thumb); w.page.drawImage(img, { x: w.m + 0.04 * W, y: w.y - 38, width: 34, height: 34 }); } catch { /* a bad thumbnail is left out */ }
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
