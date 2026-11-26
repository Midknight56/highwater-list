// Phone models wrap their JSON in a code fence, sometimes with words around it, and answer a bare list where the shape
// wants an object with one list. Each read takes these shapes; the shape check and the app's checks still run. The
// same phone answer is scripted for every try, so the demo's own answers never stand in for it.
import { describe, expect, it, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

async function answer(feature: string, text: string) {
  core = await boot('&seed=walkthrough&device=available');
  await openGate(core);
  core.app.demo!.scripts.push({ match: feature, steps: Array.from({ length: 8 }, () => ({ text, source: 'device' as const })) });
  return import('../../../src/ai/features');
}
const row = '{"name":"kettle","qty":1,"cat":"other","age_years":null,"room":null}';

describe('real phone answer shapes are read', () => {
  it('Sweep 1: shows no proposal for the recorded non-item row', async () => {
    const f = await answer('F2_line', JSON.stringify({ items: [{ ...JSON.parse(row), name: 'nothing' }] }));
    const out = await f.readLine('nothing was damaged in the garage', core.app.state.snap.rooms);
    expect([out.rows, out.plain]).toEqual([[], false]);
  });
  it('Sweep 1: an empty list keeps the typed line as one row', async () => {
    const f = await answer('F2_line', '{"items":[]}');
    const out = await f.readLine('55 inch tv', core.app.state.snap.rooms);
    expect([out.rows.map((r) => r.name), out.plain]).toEqual([['55 inch tv'], true]);
  });
  it('a typed line in a fence with words around it', async () => {
    const f = await answer('F2_line', 'Here are the rows:\n```json\n{"items":[' + row + ']}\n```');
    const out = await f.readLine('a kettle', core.app.state.snap.rooms);
    expect([out.side, out.rows.map((r) => r.name)]).toEqual(['device', ['kettle']]);
  });
  it('a typed line as a bare list', async () => {
    const f = await answer('F2_line', '[' + row + ']');
    const out = await f.readLine('a kettle', core.app.state.snap.rooms);
    expect([out.side, out.rows.map((r) => r.name)]).toEqual(['device', ['kettle']]);
  });
  it('what else as a bare list in a fence', async () => {
    const f = await answer('F7_room', '```json\n["bath mat","shower curtain"]\n```');
    const out = await f.whatElse(core.app.state.snap.rooms[0]!, [], []);
    expect(out.pills.filter((p) => p.source === 'model').map((p) => p.name)).toEqual(['bath mat', 'shower curtain']);
  });
  it('a bad value in a fence is still refused', async () => {
    const f = await answer('F2_line', 'Rows:\n```json\n{"items":[{"name":"kettle","qty":0,"cat":"other","age_years":null,"room":null}]}\n```');
    const out = await f.readLine('a kettle', core.app.state.snap.rooms);
    expect([out.plain, out.rows.map((r) => r.name)]).toEqual([true, ['a kettle']]);
  });
});
