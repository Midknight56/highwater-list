import { afterEach, expect, it } from 'vitest';
import sweep from '@shared/fixtures/sweep/highwater-raw.json';
import { boot, stop } from './boot';

let core: Awaited<ReturnType<typeof boot>> | undefined;
afterEach(async () => {
  if (core) await stop(core);
});

async function replay(feature: string, raw: string) {
  core = await boot('&seed=walkthrough&device=available');
  core.app.demo!.scripts.push({ match: feature, steps: [{ text: raw, source: 'device' }] });
  return { core, features: await import('../../../src/ai/features') };
}

it.each(sweep.notes)('replays the recorded note $id', async ({ item, words, raw, refused }) => {
  const { core, features } = await replay('F3_note', raw ?? '');
  const input = { ...core.app.state.snap.items[0]!, name: item, damage_state: null };
  const out = await features.writeNote(input, words);
  const calls = core.app.demo!.calls.filter((call) => call.feature === 'F3_note');
  if (raw === null) {
    expect(out).toEqual({ text: words, side: null });
    expect(calls).toHaveLength(0);
  } else {
    expect(out).toEqual(refused ? { text: words, side: null, why: 'checks' } : { text: raw, side: 'device' });
    expect(calls).toHaveLength(1);
  }
});

it.each(sweep.letters)('replays the recorded letter opening $id', async ({ cause, raw }) => {
  const { features } = await replay('F6_letter', raw);
  const out = await features.writeLetter({ cause, asks: [], has_estimates: false, has_over_limit: false });
  expect(out).toEqual({
    body: raw + '\n\n' + features.standardLetter(false, []),
    side: 'device',
    builtin: false,
  });
});
