import { afterEach, describe, expect, it, vi } from 'vitest';
import { answerAsks, boot, openGate, stop } from './boot';
import { builtinBody } from '@shared/logic/letter';
import template from '@shared/tables/letter_builtin.txt?raw';

const input = { cause: 'flood', asks: ['adjuster_visit', 'more_time'], has_estimates: true, has_over_limit: false } as const;
const request = { ...input, asks: [...input.asks] };
const standard = builtinBody(template, { estimates: true, asks: request.asks });
const recorded = [
  'The inspection has been completed, and I want to provide a more detailed list of affected items.',
  'It details the damage to various parts of the house, including the kitchen, bathroom, and living room.',
  'The estimated cost of repairs is {{TOTAL_ESTIMATED}}, based on the initial assessments.',
  'There are {{ITEM_COUNT}} items listed, and of those, {{TOTAL_CONFIRMED}} are currently confirmed as damaged.',
  'I’m thankful that I’m safe, though the damage to my home has been significant.',
  'Currently, {{TOTAL_CONFIRMED}} items are confirmed damaged, and we anticipate needing to assess {{ROOM_COUNT}} rooms.',
];
let core: Awaited<ReturnType<typeof boot>>;
afterEach(async () => {
  vi.restoreAllMocks();
  await stop(core);
});

async function write(answer: string, source: 'device' | 'cloud', cause = 'flood') {
  core = await boot(source === 'device' ? '&device=available' : '&device=unavailable');
  await openGate(core);
  if (source === 'cloud') answerAsks(core, 'send');
  core.app.demo!.scripts.push({ match: 'F6_letter', steps: Array.from({ length: 3 }, () => ({ text: answer, source })) });
  return (await import('../../../src/ai/features')).writeLetter({ ...request, cause });
}

describe('new letters use the standard body', () => {
  it.each(recorded.map((answer, i) => [i + 1, answer] as const))('rejects recorded claim %i', async (_i, answer) => {
    expect(await write(answer, 'device')).toMatchObject({ body: standard, builtin: true, side: null });
  });
  it.each(['device', 'cloud'] as const)('rejects a full invented draft from %s', async (source) => {
    expect(await write(recorded.join(' '), source)).toMatchObject({ body: standard, builtin: true, side: null });
    expect(core.app.demo!.calls.some((call) => call.feature === 'F6_letter' && call.source === source)).toBe(true);
  });
  it.each(['device', 'cloud'] as const)('adds the checked opening from %s above the complete standard body', async (source) => {
    const opening = 'Please help me with my claim after the flood.';
    expect(await write(opening, source)).toMatchObject({ body: opening + '\n\n' + standard, builtin: false, side: source });
  });
  it('uses loss for other', async () => {
    const opening = 'Please help me with my claim after the loss.';
    expect(await write(opening, 'device', 'other')).toMatchObject({ body: opening + '\n\n' + standard, builtin: false });
    const prompt = (await import('../../../src/ai/features')).letterPrompt({ ...request, cause: 'other' });
    expect(prompt).toContain(opening);
    expect(prompt).not.toMatch(/[{}]|adjuster|estimate/i);
  });
  it.each(['timeout', 'app_check'] as const)('uses the standard body after %s without starting a text preview', async (reason) => {
    core = await boot('&device=available');
    const call = vi.spyOn(core.app.hybrid.router, 'runChecked').mockResolvedValueOnce({ ok: false, tries: 1, source: 'device', reason });
    expect(await (await import('../../../src/ai/features')).writeLetter(request)).toMatchObject({
      body: standard, builtin: true, side: null, why: reason === 'timeout' ? 'checks' : 'refused',
    });
    expect(call.mock.calls[0]?.[2]?.opts?.onText).toBeUndefined();
  });
  it('leaves a previously saved letter alone', async () => {
    core = await boot('&seed=walkthrough&device=available');
    const saved = { body: recorded.join(' '), builtin: false, side: 'device', asks: [], updated_at: '2026-11-25T00:00:00Z' };
    await core.app.store.put('private', 'letter', saved);
    await expect((await import('../../../src/app/letterData')).loadLetter()).resolves.toMatchObject({ letter: saved });
  });
});
