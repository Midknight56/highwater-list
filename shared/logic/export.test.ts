// T20 CSV golden, the walkthrough and journey fixtures against the schemas, the booklet cards, and the letter (6l).
import { describe, it, expect } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import Ajv2020 from 'ajv/dist/2020.js';
import addFormats from 'ajv-formats';
import { buildCsv, exportName, guard } from './csv';
import { totals } from './totals';
import { limitListed } from './limits';
import { offerSummary } from './offerCheck';
import { dueFor } from './dueDates';
import { findQuote, timingDays } from './quoteCheck';
import { parseMoney } from './money';
import { builtinBody, checkLetterDraft, fillSlots, composeLetter } from './letter';

const shared = fileURLToPath(new URL('..', import.meta.url));
const json = (p: string) => JSON.parse(readFileSync(join(shared, p), 'utf8'));
const labels = json('tables/labels.json');
const cases = (n: string) => json(`fixtures/logic/${n}.json`).cases as Array<{ name: string; input: any; expect: any }>;

function validator() {
  const ajv = new Ajv2020({ strict: true, allErrors: true });
  addFormats(ajv);
  const walk = (d: string): string[] =>
    readdirSync(d).flatMap((f) => (statSync(join(d, f)).isDirectory() ? walk(join(d, f)) : [join(d, f)]));
  for (const f of walk(join(shared, 'schemas'))) ajv.addSchema(JSON.parse(readFileSync(f, 'utf8')));
  return ajv;
}

describe('walkthrough claim', () => {
  const w = json('fixtures/walkthrough/claim.json');
  const ajv = validator();
  it('every record passes its schema', () => {
    expect(ajv.validate('claim.schema.json', w.claim), JSON.stringify(ajv.errors)).toBe(true);
    for (const r of w.rooms) expect(ajv.validate('room.schema.json', r), JSON.stringify(ajv.errors)).toBe(true);
    for (const i of w.items) expect(ajv.validate('item.schema.json', i), JSON.stringify(ajv.errors)).toBe(true);
  });
  it('totals match 467800, 24 rows, 47 units', () => {
    const t = totals(w.items);
    expect({ documented: t.documented, estimated: t.estimated, rows: t.items }).toEqual({ documented: 467800, estimated: 0, rows: 24 });
    expect(w.items.reduce((n: number, i: any) => n + i.qty, 0)).toBe(47);
  });
  it('T20: the CSV equals the golden byte for byte', () => {
    const golden = readFileSync(join(shared, 'fixtures/logic/walkthrough.csv'));
    const made = Buffer.from(buildCsv(w.items, w.rooms, w.claim.currency_places, labels), 'utf8');
    expect(made.equals(golden)).toBe(true);
  });
});

describe('journey fixture', () => {
  const j = json('fixtures/review/journey.json');
  const ajv = validator();
  it('passes the schemas', () => {
    for (const r of j.rooms) expect(ajv.validate('room.schema.json', r), JSON.stringify(ajv.errors)).toBe(true);
    for (const i of j.items) expect(ajv.validate('item.schema.json', i), JSON.stringify(ajv.errors)).toBe(true);
  });
  it('totals', () => {
    const t = totals(j.items);
    expect([t.documented, t.estimated, t.items]).toEqual([j.expect.documented, j.expect.estimated, j.expect.rows]);
  });
  it('sofa offer and no flat flag', () => {
    const o = offerSummary(j.items);
    const sofa = o.rows.find((r) => r.id === j.items[0].id)!;
    expect([sofa.cut, sofa.cutPctText, o.flat]).toEqual([15750, '35.0', false]);
  });
  it('furniture limit over by 950', () => {
    const l = j.expect.furniture_limit;
    const r = limitListed({ scope: 'selected_items', item_ids: l.item_ids, amount_minor: l.amount }, j.items)!;
    expect([r.listed, r.diff, r.status]).toEqual([51000, 950, 'over']);
  });
  it('proof of loss due 2026-12-27', () => {
    const d = dueFor({ date_mode: 'calendar_days', start: j.claim.loss_date, days: 60, exact_due_date: null }, '2026-11-17');
    expect(d.due).toBe(j.expect.proof_due);
  });
});

describe('booklet cards', () => {
  const b = json('fixtures/review/booklet.json');
  for (const c of b.cards) {
    it(c.quote.slice(0, 50), () => {
      const r = findQuote(b.pages, c.quote, { amountText: c.amount_text ?? null, timingText: c.timing_text ?? null });
      expect(r.found).toBe(c.expect.found);
      if (!r.found) return;
      expect(r.page).toBe(c.expect.page);
      if (c.amount_text) expect(parseMoney(c.amount_text, 2)).toEqual({ ok: true, minor: c.expect.amount_minor });
      if (c.timing_text) expect(timingDays(c.timing_text)).toEqual({ days: c.expect.days, date_mode: c.expect.date_mode });
    });
  }
});

describe('letter', () => {
  const tpl = readFileSync(join(shared, 'tables/letter_builtin.txt'), 'utf8');
  for (const c of cases('letter_builtin')) {
    it(c.name, () => {
      const body = builtinBody(tpl, c.input);
      for (const s of c.expect.has) expect(body).toContain(s);
      for (const s of c.expect.not) expect(body).not.toContain(s);
      expect(body.split('\n\n').length).toBe(c.expect.paragraphs);
    });
  }
  for (const c of cases('letter_check')) {
    it(`check: ${c.name}`, () => {
      const r = checkLetterDraft(c.input.text, { estimates: c.input.estimates });
      expect(r.ok ? 'ok' : r.reason).toBe(c.expect);
    });
  }
  it('fills slots and leaves no token, and a missing policy number shows as a bracket', () => {
    const body = builtinBody(tpl, { estimates: false, asks: [] });
    const filled = fillSlots(body, { LOSS_DATE: 'October 28, 2026', ITEM_COUNT: '24', ROOM_COUNT: '5', TOTAL_CONFIRMED: '$4,678.00' });
    expect(filled).not.toMatch(/\{\{/);
    expect(filled).toContain('The list has 24 items from 5 rooms.');
    expect(fillSlots('Policy {{POLICY_NUMBER}}', {})).toBe('Policy [policy number]');
  });
  it('the head block leaves empty lines out', () => {
    const l = composeLetter({ insured_name: '', address: '', policy_number: '', claim_number: '', today: 'November 17, 2026' }, 'Body.');
    expect(l).toBe('November 17, 2026\n\nDear Claims Team,\n\nBody.\n\nSincerely,');
  });
});

describe('export helpers', () => {
  it('formula guard', () => {
    expect(['=SUM(A1)', '+1', '-2', '@x', '\tx', 'Sofa'].map(guard)).toEqual(["'=SUM(A1)", "'+1", "'-2", "'@x", "'\tx", 'Sofa']);
  });
  it('file names', () => {
    expect(exportName('2026-11-17', 'csv')).toBe('highwater-list-2026-11-17.csv');
    expect(exportName('2026-11-17', 'letter')).toBe('highwater-list-2026-11-17-letter.pdf');
    expect(exportName('2026-11-17', 'pdf', ['highwater-list-2026-11-17.pdf', 'highwater-list-2026-11-17 (2).pdf'])).toBe(
      'highwater-list-2026-11-17 (3).pdf',
    );
  });
});
