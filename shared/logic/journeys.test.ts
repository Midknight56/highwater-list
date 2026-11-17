// T42: the journeys of 16.A12. Logic cases run here on their data; the other layers name the test that proves them.
import { describe, it, expect } from 'vitest';
import { readFileSync, readdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { join } from 'node:path';
import { personalHit } from './personalScan';
import { normalizeF2, checkF2, checkF8 } from './aiChecks';
import { parseMoney, CLAIM_MAX, UNIT_MAX, QTY_MAX, ROWS_MAX } from './money';
import { amountInQuote, findQuote } from './quoteCheck';
import { totals } from './totals';
import { flatFlag } from './offerCheck';
import { guard, exportRows } from './csv';
import { readyCheck } from './readyCheck';

const dir = fileURLToPath(new URL('../fixtures/journeys/', import.meta.url));
const all = readdirSync(dir).filter((f) => f.endsWith('.json')).map((f) => JSON.parse(readFileSync(join(dir, f), 'utf8')));

const run: Record<string, (d: any) => void> = {
  personal_scan: (d) => expect(d.texts.map((t: string) => personalHit(t, d.values))).toEqual(d.expect),
  normalize_f2: (d) => expect(normalizeF2(d.input)).toEqual(d.expect),
  f2: (d) => expect(d.answers.map((a: any) => { const r = checkF2(d.line, a, []); return r.ok ? 'ok' : r.reason; })).toEqual(d.expect),
  caps: (d) => {
    const total = d.rows * d.qty * d.unit;
    expect(total).toBe(d.expect);
    expect(Number.isSafeInteger(total)).toBe(true);
    expect([UNIT_MAX, QTY_MAX, ROWS_MAX, CLAIM_MAX]).toEqual([d.unit, d.qty, d.rows, d.expect]);
    expect(parseMoney(String(d.unit + 1), 0).ok).toBe(false);
  },
  money: (d) => {
    for (const [t, p, m] of d.cases) { const r = parseMoney(t, p); expect(r.ok ? r.minor : null).toBe(m); }
    for (const [a, q, e] of d.amount_in_quote ?? []) expect(amountInQuote(a, q)).toBe(e);
  },
  totals: (d) => expect(totals(d.rows).estimated).toBe(d.expect.estimated),
  offer_flat: (d) => expect(flatFlag(d.rows)).toBe(d.expect),
  quote: (d) => expect(findQuote(d.pages, d.quote).found).toBe(d.expect.found),
  proof_due: (d) => expect(d.cards.filter((c: any) => c.deadline_task === 'proof_of_loss').map((c: any) => c.due).sort()[0]).toBe(d.expect),
  csv_guard: (d) => expect(`"${guard(d.name).replace(/"/g, '""')}"`).toBe(d.expect_cell),
  csv_order: (d) => expect(exportRows(d.items, d.rooms).map((i: any) => i.name)).toEqual(d.expect_names),
  ready: (d) => expect(readyCheck(d.items, d.pairs)).toMatchObject(d.expect),
  f8: (d) => expect(d.answers.map((a: any) => { const r = checkF8(d.sent, a, 2); return r.ok ? 'ok' : r.reason; })).toEqual(d.expect),
};

describe('T42 journeys', () => {
  it('there are 48, R01 to R48, each with a layer', () => {
    expect(all.map((j) => j.id).sort()).toEqual(Array.from({ length: 48 }, (_, i) => `R${String(i + 1).padStart(2, '0')}`));
    for (const j of all) expect(['logic', 'rules', 'app', 'platform']).toContain(j.layer);
  });
  for (const j of all.filter((x) => x.layer === 'logic')) {
    it(`${j.id} ${j.trigger}`, () => run[j.data.check](j.data));
  }
});
