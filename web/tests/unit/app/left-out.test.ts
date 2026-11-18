/// <reference types="node" />
// A schema valid row may be dropped only if the person is shown it: the typed line's left out rows come back with
// their reasons, beside the rows that passed.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));
const answer = (items: unknown[]) => [{ text: JSON.stringify({ items }), source: 'device' as const }];
const row = (name: string, qty = 1, age_years: number | null = null) => ({ name, qty, cat: 'other', age_years, room: null });

describe('typed line: rows left out are returned with their reasons', () => {
  it('one row passes, one has a name not in the words, one a number not in the words, one an age not in the words', async () => {
    core = await boot('&device=available');
    await openGate(core);
    core.app.demo!.scripts.push({ match: 'F2_line', steps: answer([row('kettle'), row('toaster'), row('lamp', 4), row('chair', 1, 9)]) });
    const { readLine } = await import('../../../src/ai/features');
    const out = await readLine('kettle, lamp and a chair', core.app.state.snap.rooms);
    expect(out.plain).toBe(false);
    expect(out.rows.map((r) => r.name)).toEqual(['kettle']);
    expect(out.left).toEqual([
      { name: 'toaster', qty: 1, age_years: null, why: 'name' },
      { name: 'lamp', qty: 4, age_years: null, why: 'qty' },
      { name: 'chair', qty: 1, age_years: 9, why: 'age' },
    ]);
  });
  it('every row passes: nothing is left out', async () => {
    core = await boot('&device=available');
    await openGate(core);
    core.app.demo!.scripts.push({ match: 'F2_line', steps: answer([row('kettle'), row('lamp', 2)]) });
    const { readLine } = await import('../../../src/ai/features');
    const out = await readLine('kettle and 2 lamps', core.app.state.snap.rooms);
    expect(out.left).toEqual([]);
  });
});
