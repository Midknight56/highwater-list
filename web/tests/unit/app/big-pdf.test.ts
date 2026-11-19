/// <reference types="node" />
// Spec C R48, web half (Android: BigPdfTest, the same rows). A 2,000 row list PDF with long names and text outside plain
// English: no row is lost, no amount is cut short, no letter is lost or turned into "?", a letter no font has shows as
// a visible box, and the page count in the footer is the real one. The amounts are R17's: unit 99999999 minor units,
// quantity 999, 2,000 rows, total exactly 199799998002000 minor units.
import { describe, it, expect } from 'vitest';
import { fileURLToPath } from 'node:url';
import labels from '../../../../shared/tables/labels.json';
import strings from '../../../../shared/tables/strings.en.json';
import { plainAmount } from '../../../../shared/logic/money';
import { fill } from '../../../../shared/logic/fill';
import { buildListPdf } from '../../../src/logic/exportPdf';

const S = (k: string, v: Record<string, string | number>) => fill((strings as Record<string, string>)[k]!, v);

async function pdfPages(bytes: Uint8Array): Promise<string[]> {
  const lib = await import('pdfjs-dist/legacy/build/pdf.mjs');
  const fonts = fileURLToPath(new URL('../../../node_modules/pdfjs-dist/standard_fonts/', import.meta.url)).split('\\').join('/');
  const task = lib.getDocument({ data: bytes.slice(), standardFontDataUrl: fonts });
  const doc = await task.promise;
  const out: string[] = [];
  for (let n = 1; n <= doc.numPages; n++) {
    const tc = await (await doc.getPage(n)).getTextContent();
    out.push((tc.items as Array<{ str?: string }>).map((i) => i.str ?? '').join(''));
  }
  await task.destroy();
  return out;
}

describe('R48 a big PDF', () => {
  it('2,000 rows with long names and other alphabets lose nothing', async () => {
    const rooms = [{ id: 'r1', name: 'Łazienka', order: 0 }, { id: 'r2', name: 'Кухня', order: 1 }, { id: 'r3', name: 'Σαλόνι', order: 2 }];
    const items = Array.from({ length: 2000 }, (_, k) => {
      const n = k + 1;
      const tag = `Lamp${String(n).padStart(4, '0')}`;
      return {
        id: `i${n}`, room_id: rooms[n % 3]!.id, name: `${tag} Café łóżko Ελληνικά Кухня 中 a very long name that does not fit its column`,
        brand_model: 'Żółć Ёлка', qty: 999, category: 'furniture', age_years: null, condition: null, damage_state: null,
        unit_price_minor: 99_999_999, est_low_minor: null, est_high_minor: null, price_state: 'confirmed', price_checked: true,
        confirmed: true, damage_note: 'Wasser über alles, ñandú', created_at: `2026-11-17T00:00:00.${String(n % 1000).padStart(3, '0')}Z`,
      };
    });
    const bytes = await buildListPdf({
      appName: 'Highwater List', claim: { loss_date: '2026-11-10', currency: 'USD', currency_places: 2 }, rooms: rooms as never, items: items as never,
      personal: null, paper: 'letter', labels: labels as never, exportDate: 'Nov 18, 2026', money: (m) => `$${plainAmount(m, 2)}`,
    });
    const pages = await pdfPages(bytes);
    const text = pages.join('\n');
    const flat = text.replace(/\s+/g, '');

    const lost = items.map((_, k) => `Lamp${String(k + 1).padStart(4, '0')}`).filter((t) => !text.includes(t));
    expect(lost.slice(0, 5), `rows lost: ${lost.length}`).toEqual([]);
    for (const word of ['Café', 'łóżko', 'Ελληνικά', 'Кухня', 'Łazienka', 'Σαλόνι', 'Żółć', 'Ёлка', 'über', 'ñandú']) expect(flat, `the PDF holds ${word}`).toContain(word);
    expect(text.includes('?'), 'no letter became ?').toBe(false);
    expect(text.includes('□'), 'a letter no font has is a visible box').toBe(true);
    const rowTotal = plainAmount(999 * 99_999_999, 2);
    expect(text.split(rowTotal).length - 1, `every row total is whole (${rowTotal})`).toBe(2000);
    expect(text).toContain(plainAmount(99_999_999, 2));
    expect(flat).toContain(S('pdf.total_documented', { amount: `$${plainAmount(199_799_998_002_000, 2)}` }).replace(/\s+/g, ''));
    expect(pages[pages.length - 1]!.replace(/\s+/g, '')).toContain(S('pdf.page', { n: pages.length, total: pages.length }).replace(/\s+/g, ''));
  }, 120_000);
});
