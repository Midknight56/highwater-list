/// <reference types="node" />
// T21 PDF export: the walkthrough claim, text pulled back out of the made PDF. T29 a scan is stopped before S21.
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { PDFDocument, rgb } from 'pdf-lib';
import labels from '../../../../shared/tables/labels.json';
import { plainAmount } from '../../../../shared/logic/money';
import { buildListPdf } from '../../../src/logic/exportPdf';
import { readBooklet } from '../../../src/logic/pdfPages';

const walk = JSON.parse(readFileSync(fileURLToPath(new URL('../../../../shared/fixtures/walkthrough/claim.json', import.meta.url)), 'utf8'));

async function pdfText(bytes: Uint8Array): Promise<string> {
  const lib = await import('pdfjs-dist/legacy/build/pdf.mjs');
  const fonts = fileURLToPath(new URL('../../../node_modules/pdfjs-dist/standard_fonts/', import.meta.url)).split('\\').join('/');
  const task = lib.getDocument({ data: bytes.slice(), standardFontDataUrl: fonts });
  const doc = await task.promise;
  let out = '';
  for (let n = 1; n <= doc.numPages; n++) {
    const tc = await (await doc.getPage(n)).getTextContent();
    out += (tc.items as Array<{ str?: string; hasEOL?: boolean }>).map((i) => (i.str ?? '') + (i.hasEOL ? '\n' : ' ')).join('') + '\n';
  }
  await task.destroy();
  return out.replace(/[ \t]+/g, ' ');
}

describe('T21 PDF export', () => {
  it('the walkthrough list PDF holds every item name, both totals and "Page 1 of"', async () => {
    // One row as an estimate so both totals print (the walkthrough itself has none).
    const items = walk.items.map((i: Record<string, unknown>, n: number) => (n === 0 ? { ...i, price_state: 'estimate', unit_price_minor: null, est_low_minor: 30000, est_high_minor: 50000, price_checked: false } : i));
    const money = (m: number) => `$${plainAmount(m, 2)}`;
    const bytes = await buildListPdf({ appName: 'Highwater List', claim: walk.claim, rooms: walk.rooms, items, personal: null, paper: 'letter', labels: labels as never, exportDate: 'Nov 17, 2026', money });
    const text = await pdfText(bytes);
    const flat = text.replace(/\s+/g, ' ');
    const missing = items.map((i: { name: string }) => i.name).filter((nm: string) => !flat.includes(nm));
    expect(missing).toEqual([]);
    expect(flat).toMatch(/Total documented: \$[\d,]+\.\d\d/);
    expect(flat).toMatch(/Total estimated: \$[\d,]+\.\d\d/);
    expect(flat).toContain('Page 1 of');
  });
});

describe('T29 a scan is stopped', () => {
  it('a PDF with images only reads as a scan, so S13 stops before S21 and makes no job', async () => {
    const doc = await PDFDocument.create();
    for (let n = 0; n < 3; n++) doc.addPage([612, 792]).drawRectangle({ x: 60, y: 60, width: 400, height: 600, color: rgb(0.6, 0.6, 0.6) });
    const r = await readBooklet(await doc.save(), { insured_name: '', address: '', policy_number: '', claim_number: '' });
    expect(r).toMatchObject({ ok: true, scan: true });
    // S13: the scan check returns to the picker before any page choice, S21 ask or job.
    const s13 = readFileSync(fileURLToPath(new URL('../../../src/screens/S13Booklet.tsx', import.meta.url)), 'utf8');
    const stopAt = s13.indexOf("if (r.scan) { setErr(t('booklet.scan')); setStep('pick'); return; }");
    expect(stopAt).toBeGreaterThan(0);
    expect(s13.indexOf('askUp(')).toBeGreaterThan(stopAt);
    expect(s13.indexOf('enqueue(')).toBeGreaterThan(stopAt);
  });
});
