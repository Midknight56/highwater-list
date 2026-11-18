// S14 "Use this rule" (spec A S14 and 6d): a limit is used only with a real scope (Whole claim, or items), and a
// deadline only with a date rule (Calendar days or Exact date); "Words only" stays the quote, not in use. A card saved
// in use must pass the cloud schema, or it stays waiting and never reaches the account.
import { describe, it, expect } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020.js';
import addFormats from 'ajv-formats';
import { blankCard, type Card } from '../../src/data/repo';
import { useBlock, storedCard } from '../../src/logic/ruleCard';

const dir = join(__dirname, '../../../shared/schemas');
const ajv = new Ajv2020({ strict: false, allErrors: true });
addFormats(ajv);
(function walk(d: string) { for (const f of readdirSync(d)) { const p = join(d, f); if (statSync(p).isDirectory()) walk(p); else if (f.endsWith('.json')) ajv.addSchema(JSON.parse(readFileSync(p, 'utf8'))); } })(dir);
const ruleSchema = JSON.parse(readFileSync(join(dir, 'rule_card.schema.json'), 'utf8')).$id as string;
const problems = (c: Card) => { const v = ajv.getSchema(ruleSchema)!; return v(c) ? [] : (v.errors ?? []).map((e) => `${e.instancePath} ${e.message}`); };

const now = '2026-11-18T00:00:00.000Z';
const id = (n: number) => `00000000-0000-4000-8000-00000000000${n}`;
/** A card the booklet read made: cloud origin, scope quote_only, not in use (spec A 4e). */
const fromBooklet = (kind: Card['kind'], extra: Partial<Card> = {}): Card => ({
  ...blankCard(now, id(1), kind), title: kind === 'deadline' ? 'Proof of loss deadline' : 'Jewelry limit', origin: 'cloud',
  quote: 'We pay up to $1,500 for jewelry.', page: 14, source_id: id(2), quote_sha256: 'a'.repeat(64), source_sha256: 'b'.repeat(64), ...extra,
});
const ok = { readQuote: true, tick: true };

describe('a limit needs a real scope', () => {
  it('a booklet limit still on "quote only" cannot be used', () => {
    expect(useBlock(fromBooklet('sub_limit', { amount_minor: 150000 }), ok)).toBe('limit');
  });
  it('with Whole claim picked it can, and the saved card passes the schema', () => {
    const c = fromBooklet('sub_limit', { amount_minor: 150000, scope: 'whole_claim' });
    expect(useBlock(c, ok)).toBeNull();
    expect(problems(storedCard(c, { inUse: true, amountMinor: 150000, days: null }))).toEqual([]);
  });
});

describe('a deadline needs a date rule; Words only stays the quote', () => {
  it('Words only cannot be used', () => {
    expect(useBlock(fromBooklet('deadline', { date_mode: 'quote_only', deadline_task: 'proof_of_loss' }), ok)).toBe('date');
  });
  it('no date rule picked yet cannot be used', () => {
    expect(useBlock(fromBooklet('deadline', { deadline_task: 'proof_of_loss' }), ok)).toBe('date');
  });
  it('Words only can still be "Not mine", and that card passes the schema', () => {
    const c = fromBooklet('deadline', { date_mode: 'quote_only' });
    expect(problems(storedCard(c, { inUse: false, amountMinor: null, days: null }))).toEqual([]);
  });
  it('Calendar days with "What is due" left on its shown first choice saves that choice, and passes the schema', () => {
    // The select shows "Other" when deadline_task is null; the saved card must say the same, not null.
    const c = fromBooklet('deadline', { date_mode: 'calendar_days', counts_from: 'loss_date' });
    expect(useBlock(c, ok)).toBeNull();
    const saved = storedCard(c, { inUse: true, amountMinor: null, days: 60 });
    expect(saved.deadline_task).toBe('other');
    expect(problems(saved)).toEqual([]);
  });
});
