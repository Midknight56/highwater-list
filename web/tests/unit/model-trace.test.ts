// Device proof receipt: dev and test builds keep the last 20 raw model answers and the last 20 router calls in
// memory, so a failed proof run shows whether the model hung, answered empty, or a check refused the answer.
import { it, expect, beforeEach } from 'vitest';
import { traceBackend, traceRouter, modelTrace } from '../../src/ai/trace';
import type { AiBackend, Router } from '../../kit/interfaces';

beforeEach(() => { modelTrace.answers.length = 0; modelTrace.calls.length = 0; });

const backendOf = (gen: () => Promise<{ text: string; source: 'device' | 'cloud' }>) => ({
  model: () => ({ generate: gen, stream: gen }),
  initializeDeviceModel: async () => {},
}) as unknown as AiBackend;

it('keeps each raw answer with its side and time taken, at most 20', async () => {
  let n = 0;
  const b = traceBackend(backendOf(async () => ({ text: `{"rows":[${n++}]}`, source: 'device' })));
  for (let i = 0; i < 25; i++) await b.model({} as never).generate({ prompt: 'x' } as never);
  expect(modelTrace.answers).toHaveLength(20);
  expect(modelTrace.answers[0]).toMatchObject({ source: 'device', text: '{"rows":[5]}', state: 'done' });
  expect(modelTrace.answers[19]!.text).toBe('{"rows":[24]}');
  expect(typeof modelTrace.answers[0]!.ms).toBe('number');
});

it('a call that never answers stays "running", and an error is kept with its words', async () => {
  const hang = traceBackend(backendOf(() => new Promise(() => {})));
  void hang.model({} as never).generate({ prompt: 'x' } as never);
  await Promise.resolve();
  expect(modelTrace.answers.at(-1)).toMatchObject({ state: 'running', text: null });
  const bad = traceBackend(backendOf(async () => { throw new Error('model crashed'); }));
  await expect(bad.model({} as never).generate({ prompt: 'x' } as never)).rejects.toThrow('model crashed');
  expect(modelTrace.answers.at(-1)).toMatchObject({ state: 'error', error: 'Error: model crashed' });
});

it('keeps each router call: feature, side, ok, and the reason a check refused it', async () => {
  const base = {
    runChecked: async (f: string) => (f === 'F2_line'
      ? { ok: false, tries: 2, reason: 'quote', source: 'device' }
      : { ok: true, tries: 1, text: '{}', source: 'cloud', modelName: 'gemini-3.5-flash-lite', modelIndex: 0, ms: 5, mode: 'ONLY_IN_CLOUD', bytesUp: 3 }),
    run: async () => ({ text: 'hi', source: 'device', modelName: null, modelIndex: null, ms: 1, mode: 'ONLY_ON_DEVICE', bytesUp: 0 }),
  } as unknown as Router;
  const r = traceRouter(base);
  await r.runChecked('F2_line', { prompt: 'x' } as never);
  await r.runChecked('F8_price', { prompt: 'x' } as never);
  await r.run('F6_letter', { prompt: 'x' } as never);
  expect(modelTrace.calls).toEqual([
    expect.objectContaining({ feature: 'F2_line', ok: false, side: 'device', reason: 'quote', tries: 2 }),
    expect.objectContaining({ feature: 'F8_price', ok: true, side: 'cloud', model: 'gemini-3.5-flash-lite' }),
    expect.objectContaining({ feature: 'F6_letter', ok: true, side: 'device' }),
  ]);
});
