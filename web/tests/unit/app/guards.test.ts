/// <reference types="node" />
// T07 a fetched model name off the allow list is ignored, T12 the payload deny list, T32 the analytics wrapper,
// T36 contrast of the palette in use.
import { describe, it, expect, expectTypeOf, afterEach } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { boot, stop, openGate, answerAsks } from './boot';
import { createHybrid } from '../../../src/ai/hybrid';
import { createFakeBackend } from '../../../kit/fakeModel';
import { createMemoryStore, createManualSignal } from '../../../kit/index';
import type { LetterIn } from '../../../src/ai/features';

let core: Awaited<ReturnType<typeof boot>> | null = null;
afterEach(() => { if (core) stop(core); core = null; });
const features = () => import('../../../src/ai/features');

describe('T07 fetched name off the allow list', () => {
  it('Remote Config says gemini-4-carbon for the light list: the in app default is used and a log line is written', async () => {
    const backend = createFakeBackend();
    const source = { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_models_light' ? 'gemini-4-carbon' : k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true };
    const h = createHybrid({ backend, source, kv: createMemoryStore(), signal: createManualSignal(true), deviceId: 'd', ask: async () => 'send', isCloudOn: () => true, hasStandingYes: () => false, handlers: {}, languageModel: backend.languageModel });
    await h.config.fetch();
    expect(h.config.modelList('cloud_models_light')).toEqual(['gemini-3.5-flash-lite', 'gemini-3.8-flash']);
    expect(h.log.some((l) => l.includes('ignored cloud_models_light') && l.includes('gemini-4-carbon'))).toBe(true);
    backend.answer('', [{ text: 'A wet sofa.' }]);
    const r = await h.router.run<string>('F3_note', { prompt: 'Write one plain sentence. Item: sofa' }, { mode: 'ONLY_IN_CLOUD', consentGiven: true });
    expect(r.modelName).toBe('gemini-3.5-flash-lite');
    expect(backend.calls.map((c) => c.cloudModel)).toEqual(['gemini-3.5-flash-lite']);
  });
});

describe('T12 payload deny list', () => {
  const page = { schema_version: 1 as const, insured_name: 'Dana Whitfield', address: '14 Harbour Road', policy_number: 'HP-4471-22', claim_number: 'CL-9081', contents_limit_minor: 5000000, deductible_minor: 100000, period_start: null, period_end: null, updated_at: '2026-11-17T00:00:00Z' };
  const values = [page.insured_name, page.address, page.policy_number, page.claim_number];

  it('(a) every payload built with a personal page loaded holds none of its values', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    await core.savePersonal(page);
    const sent: string[] = [];
    core.app.subs.add((() => { const a = core!.app.state.ask; if (a && !sent.includes(a.desc.text)) { sent.push(a.desc.text); a.resolve('send'); } }) as never);
    const f = await features();
    const snap = core.app.state.snap;
    const room = snap.rooms[0]!;
    await f.readLine('two lamps and a kettle', snap.rooms);
    await f.writeNote(snap.items[0]!, 'soaked by the flood');
    await f.whatElse(room, snap.items.filter((i) => i.room_id === room.id).map((i) => i.name), []);
    await f.writeLetter({ cause: 'flood', asks: ['advance', 'adjuster_visit'], has_estimates: true, has_over_limit: false });
    await f.suggestPrices(snap.items.slice(0, 3), 'CA', 'CAD', 2);
    const built = [
      ...sent,
      f.letterPrompt({ cause: 'flood', asks: ['more_time'], has_estimates: false, has_over_limit: true }),
      f.pricePrompt(snap.items.map((i) => ({ name: i.name, category: i.category })), 'CA', 'CAD'),
      f.photoInput('AAAA', 3, room.kind).prompt,
    ];
    expect(sent.length).toBeGreaterThanOrEqual(5);
    for (const text of built) for (const v of values) expect(text).not.toContain(v);
  });

  it('(a) a typed line that holds the policy number never goes up', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    await core.savePersonal(page);
    const asks = answerAsks(core, 'send');
    const f = await features();
    const out = await f.readLine('policy HP-4471-22 sofa', core.app.state.snap.rooms);
    expect(out).toMatchObject({ plain: true, why: 'personal' });
    expect(asks.seen).toEqual([]);
    expect(core.app.demo!.calls).toHaveLength(0);
  });

  it('(b) F5 in any mode but ONLY_ON_DEVICE: the router throws before any call', async () => {
    core = await boot('&device=available');
    await openGate(core);
    for (const mode of ['PREFER_ON_DEVICE', 'PREFER_IN_CLOUD', 'ONLY_IN_CLOUD'] as const) {
      await expect(core.app.hybrid.router.run('F5_page', { prompt: 'Read this photo of the first page' }, { mode, consentGiven: true })).rejects.toThrow();
    }
    expect(core.app.demo!.calls).toHaveLength(0);
    expect(core.app.demo!.instances).toBe(0);
  });

  it('(c) the F6 builder input has exactly four fields, none of them personal', () => {
    expectTypeOf<keyof LetterIn>().toEqualTypeOf<'cause' | 'asks' | 'has_estimates' | 'has_over_limit'>();
  });
});

describe('T32 analytics wrapper', () => {
  it('a personal parameter and a made up event are both refused with an assert in debug builds; nothing is sent', async () => {
    core = await boot('');
    expect(import.meta.env.DEV).toBe(true);
    const before = core.app.telemetry.refused();
    expect(() => core!.app.telemetry.log('photo_read_end', { name: 'sofa' } as never)).toThrow(/no parameter "name"/);
    expect(() => core!.app.telemetry.log('made_up_event' as never)).toThrow(/not in the events table/);
    expect(core.app.telemetry.refused() - before).toBe(2);
  });
});

describe('T36 contrast', () => {
  const css = readFileSync(fileURLToPath(new URL('../../../src/ui/tokens.css', import.meta.url)), 'utf8');
  // The palette in use: the light block (the first `:root`) and the dark block (under prefers-color-scheme: dark) over it.
  const light = css.slice(css.indexOf('{') + 1, css.indexOf('}'));
  const darkStart = css.indexOf('prefers-color-scheme: dark');
  const dark = css.slice(css.indexOf('{', css.indexOf('{', darkStart) + 1) + 1, css.indexOf('}', darkStart));
  const read = (block: string) => { const tok: Record<string, string> = {}; for (const m of block.matchAll(/--([\w-]+):\s*(#[0-9A-Fa-f]{6})/g)) tok[m[1]!] = m[2]!; return tok; };
  const lum = (hex: string) => {
    const c = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255).map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
    return 0.2126 * c[0]! + 0.7152 * c[1]! + 0.0722 * c[2]!;
  };
  const ratio = (a: string, b: string) => { const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p); return (x! + 0.05) / (y! + 0.05); };
  // Words need 4.5 to 1. Outlines, the amber button's edge and the focus ring need 3 to 1 (the board's README).
  const WORDS: Array<[string, string]> = [
    ['text', 'bg'], ['text', 'surface'], ['text', 'raised'], ['text2', 'bg'], ['text2', 'surface'], ['second-on-raised', 'raised'],
    ['main-text', 'main'], ['device-text', 'device'], ['cloud-text', 'cloud'], ['wait-text', 'wait'],
    ['error', 'bg'], ['error', 'surface'], ['error-on-raised', 'raised'], ['link', 'bg'], ['link', 'surface'], ['ok', 'surface'], ['accent-text', 'surface'],
  ];
  const PARTS: Array<[string, string]> = [['line', 'bg'], ['line', 'surface'], ['main-edge', 'bg'], ['main-edge', 'surface'], ['focus', 'bg']];
  const check = (tok: Record<string, string>, pairs: Array<[string, string]>, min: number) =>
    pairs.filter(([f, b]) => !tok[f] || !tok[b] || ratio(tok[f]!, tok[b]!) < min).map(([f, b]) => `${f} on ${b}: ${tok[f] && tok[b] ? ratio(tok[f]!, tok[b]!).toFixed(2) : 'missing'}`);
  for (const [mode, tok] of [['light', read(light)], ['dark', { ...read(light), ...read(dark) }]] as const) {
    it(`${mode}: every text and background pair is 4.5 to 1 or more, every outline 3 to 1; a failing pair is named`, () => {
      expect([...check(tok, WORDS, 4.5), ...check(tok, PARTS, 3)]).toEqual([]);
    });
  }
});
