import { afterEach, expect, it } from 'vitest';
import notes from '@shared/fixtures/phone-bank/note.json';
import letters from '@shared/fixtures/phone-bank/letter.json';
import pages from '@shared/fixtures/phone-bank/page.json';
import { boot, stop } from './boot';

let core: Awaited<ReturnType<typeof boot>> | undefined;
afterEach(async () => {
  if (core) await stop(core);
});

async function replay(feature: string, raw: string[], refusal = false) {
  core = await boot('&seed=walkthrough&device=available&offline=1');
  const backend = core.app.demo!;
  backend.scripts.push({
    match: feature,
    steps: refusal
      ? [{ error: { code: 'response-error', message: 'The response was blocked due to SAFETY' } }]
      : raw.map((text) => ({ text, source: 'device' })),
  });
  const before = backend.calls.length;
  return {
    features: await import('../../../src/ai/features'),
    item: core.app.state.snap.items[0]!,
    checkCalls: (count: number) => {
      expect(backend.calls.slice(before).map(({ feature, mode }) => ({ feature, mode })))
        .toEqual(Array.from({ length: count }, () => ({ feature, mode: 'ONLY_ON_DEVICE' })));
    },
  };
}

it.each(notes.cases)('damage note $id, $raw', async ({ input, raw, calls, expect: expected }) => {
  const { features, item, checkCalls } = await replay('F3_note', raw);
  const out = await features.writeNote({ ...item, name: input.item, damage_state: null }, input.words);
  expect(out).toStrictEqual(expected);
  checkCalls(calls ?? raw.length);
});

it.each(letters.cases)('letter $id, $raw', async ({ input, raw, expect: expected }) => {
  const { features, checkCalls } = await replay('F6_letter', raw);
  expect(await features.writeLetter(input)).toStrictEqual(expected);
  checkCalls(raw.length);
});

it.each(pages.cases)('policy page $id, $raw', async ({ raw, error, expect: expected }) => {
  const { features, checkCalls } = await replay('F5_page', raw, error === 'policy_refusal');
  expect(await features.readPage('AA==', 1, 2)).toStrictEqual(expected);
  checkCalls(1);
});
