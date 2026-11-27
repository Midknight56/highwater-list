import { afterEach, expect, it } from 'vitest';
import notes from '@shared/fixtures/phone-bank/note.json';
import letters from '@shared/fixtures/phone-bank/letter.json';
import pages from '@shared/fixtures/phone-bank/page.json';
import lines from '@shared/fixtures/phone-bank/line.json';
import rooms from '@shared/fixtures/phone-bank/room.json';
import { normalizeF2, type PageAnswer } from '@shared/logic/aiChecks';
import { boot, stop } from './boot';

let core: Awaited<ReturnType<typeof boot>> | undefined;
afterEach(async () => {
  if (core) await stop(core);
});

const emptyPage: PageAnswer = {
  insured_name: null, address: null, policy_number: null, contents_limit_text: null,
  deductible_text: null, period_start: null, period_end: null,
};

function replayText(feature: string, text: string): string {
  // The fake model fills nullable fields omitted by logged phone objects before returning them to the browser.
  if (feature === 'F2_line') return JSON.stringify(normalizeF2(JSON.parse(text)));
  if (feature === 'F5_page') return JSON.stringify({ ...emptyPage, ...JSON.parse(text) });
  return text;
}

async function replay(feature: string, raw: string[], refusal = false, source: 'device' | 'cloud' = 'device') {
  core = await boot('&seed=walkthrough&device=available&offline=1');
  const backend = core.app.demo!;
  backend.scripts.push({
    match: feature,
    steps: refusal
      ? [{ error: { code: 'response-error', message: 'The response was blocked due to SAFETY' } }]
      : raw.map((text) => ({ text: replayText(feature, text), source })),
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

it.each(lines.cases)('item line $id', async ({ input, raw, expect: expected }) => {
  const { features, checkCalls } = await replay('F2_line', raw);
  expect(await features.readLine(input.line, [])).toEqual(expected);
  checkCalls(raw.length);
});

it('shows an item count for review when it is the only row', async () => {
  const { features, checkCalls } = await replay('F2_line', ['{"items":[{"name":"sillas","qty":1,"cat":"furniture"}]}']);
  expect(await features.readLine('dos sillas', [])).toEqual({
    rows: [], side: 'device', plain: false, left: [{ name: 'sillas', qty: 1, age_years: null, why: 'qty' }],
  });
  checkCalls(1);
});

it.each(['device', 'cloud'] as const)('an empty no-loss answer reports %s', async (source) => {
  const line = 'no losses in the attic';
  const { features, checkCalls } = await replay('F2_line', ['{"items":[]}'], false, source);
  const out = await features.readLine(line, []);
  if (source === 'device') {
    expect(out).toEqual({ rows: [], side: 'device', plain: false, left: [] });
  } else {
    expect(out).toMatchObject({ rows: [{ name: line }], side: null, plain: true, why: 'checks' });
  }
  checkCalls(1);
});

it.each(rooms.cases)('room reminders $id', async ({ input, raw, expect: expected }) => {
  const { features, checkCalls } = await replay('F7_room', raw);
  const room = { ...core!.app.state.snap.rooms[0]!, kind: input.room };
  const pills = expected.pills.map((p) => p.source === 'model' ? { ...p, side: expected.side } : p);
  expect(await features.whatElse(room, input.listed, [])).toStrictEqual({ pills });
  checkCalls(raw.length);
});

it.each(pages.cases)('policy page $id, $raw', async ({ raw, error, expect: expected }) => {
  const { features, checkCalls } = await replay('F5_page', raw, error === 'policy_refusal');
  expect(await features.readPage('AA==', 1, 2)).toStrictEqual(expected);
  checkCalls(1);
});
