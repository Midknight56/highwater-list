// T01: the schema guard rejects a row with no name; one retry is asked; then the plain code row; the ledger shows 2 rejected.
import { describe, it, expect, afterAll } from 'vitest';
import { boot, stop } from './boot';

const core = await boot('&device=available');
afterAll(() => stop(core));

describe('T01 schema guard', () => {
  it('a row with no name is rejected twice, then the plain row is kept', async () => {
    const bad = '{"items":[{"qty":1,"cat":"furniture","age_years":null,"room":null}]}';
    core.app.demo!.scripts.push({ match: 'F2_line', steps: [{ text: bad }, { text: bad }] });
    const { readLine } = await import('../../../src/ai/features');
    const out = await readLine('sofa', []);
    expect(out.plain).toBe(true);
    expect(out.rows.map((r) => r.name)).toEqual(['sofa']);
    const f2 = core.app.demo!.calls.filter((c) => c.feature === 'F2_line');
    expect(f2).toHaveLength(2);
    const rejected = (await core.app.hybrid.ledger.list()).filter((e) => e.feature === 'F2_line' && !e.ok);
    expect(rejected).toHaveLength(2);
    expect(rejected.every((e) => e.rejectReason === 'schema')).toBe(true);
  });
});
