// T33 cloud help off, T35 the chip tells the truth, T37 consent before any cloud instance, T38 cloud gate checks.
import { describe, it, expect, afterEach } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { boot, stop, answerAsks, until, openGate } from './boot';
import { CLOSED_WORDS, cloudClosed, defaultConsent, REGION_CODES, type Closed } from '../../../src/ai/consent';
import strings from '../../../../shared/tables/strings.en.json';

const S = strings as Record<string, string>;
let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));
const features = () => import('../../../src/ai/features');
const cloudCalls = () => core.app.demo!.calls.filter((c) => c.source === 'cloud');

describe('T33 cloud help off', () => {
  it('F2 plain row, F6 built in letter, F4 says "Cloud help is off", zero cloud calls', async () => {
    core = await boot('');
    await until(() => core.app.state.freshFetch);
    await core.saveConsent({ cloud_help_on: false, adult: 'yes', current_country: 'CA' });
    const asks = answerAsks(core, 'send');
    const { readLine, writeLetter } = await features();
    expect(await readLine('sofa', [])).toMatchObject({ plain: true, why: 'closed' });
    const letter = await writeLetter({ cause: 'flood', asks: ['advance'], has_estimates: false, has_over_limit: false });
    expect(letter.builtin).toBe(true);
    expect(core.closedReason()).toBe('off');
    expect(S[CLOSED_WORDS.off]).toMatch(/^Cloud help is off/);
    expect(cloudCalls()).toHaveLength(0);
    expect(core.app.demo!.instances).toBe(0);
    expect(asks.seen).toEqual([]);
    expect(await core.app.hybrid.jobs.list()).toHaveLength(0);
  });
});

describe('T35 the chip tells the truth', () => {
  it('a PREFER_ON_DEVICE call the SDK answers IN_CLOUD shows "In the cloud" and counts as cloud', async () => {
    core = await boot('&device=available');
    await openGate(core);
    core.app.demo!.scripts.push({ match: 'F3_note', steps: [{ text: 'The sofa is soaked.', source: 'cloud' }] });
    const r = await core.app.hybrid.router.run<string>('F3_note', { prompt: 'Write one plain sentence for an insurance contents list. Item: sofa' }, { mode: 'PREFER_ON_DEVICE', consentGiven: true });
    expect(r.source).toBe('cloud');
    const parts = readFileSync(fileURLToPath(new URL('../../../src/ui/parts.tsx', import.meta.url)), 'utf8');
    expect(parts).toContain(`if (source === 'cloud') return <span class="chip cloud" data-chip="cloud">{t('chip.cloud')}</span>`);
    expect(S['chip.cloud']).toBe('In the cloud');
    const counts = await core.app.hybrid.ledger.counts();
    expect(counts.F3_note).toMatchObject({ cloud: 1, device: 0 });
  });
});

describe('T37 consent before any cloud instance', () => {
  const run = async (decision: 'not_now' | 'send') => {
    core = await boot('');
    await openGate(core);
    let atAsk = -1;
    core.app.subs.add((() => {
      const a = core.app.state.ask;
      if (a && atAsk < 0) { atAsk = core.app.demo!.instances; a.resolve(decision); }
    }) as never);
    const { readLine } = await features();
    return { out: await readLine('two lamps', []), atAsk };
  };
  it('no device model, F2: "Not now" builds no instance and makes no call', async () => {
    const { out, atAsk } = await run('not_now');
    expect(atAsk).toBe(0);
    expect(out).toMatchObject({ plain: true, why: 'declined' });
    expect(core.app.demo!.instances).toBe(0);
    expect(core.app.demo!.calls).toHaveLength(0);
  });
  it('"Send": nothing was built before the yes; then one PREFER_ON_DEVICE call; the yes is saved', async () => {
    const { out, atAsk } = await run('send');
    expect(atAsk).toBe(0);
    expect(out.plain).toBe(false);
    expect(core.app.demo!.calls.map((c) => c.mode)).toEqual(['PREFER_ON_DEVICE']);
    expect(core.app.state.consent.text_features).toContain('F2_line');
  });
});

describe('T38 cloud gate checks', () => {
  const base = () => ({
    ownerKey: 'o', activeOwner: 'o',
    consent: { ...defaultConsent('o', '2026-11-17T00:00:00Z'), cloud_help_on: true, adult: 'yes' as 'yes' | 'no', current_country: 'CA' },
    freshFetch: true, cloudEnabled: true, allowedRaw: JSON.stringify(REGION_CODES) as string | undefined,
  });
  it('the open case is open', () => expect(cloudClosed(base())).toBeNull());
  it('India and Japan are open (Gemini API regions read 27 Nov 2026)', () => {
    for (const c of ['IN', 'JP']) { const g = base(); g.consent.current_country = c; expect(cloudClosed(g), c).toBeNull(); }
  });
  const cases: Array<[string, (g: ReturnType<typeof base>) => void, Closed]> = [
    ['18+ "no"', (g) => { g.consent.adult = 'no'; }, 'age'],
    ['GB', (g) => { g.consent.current_country = 'GB'; }, 'country'],
    ['DE', (g) => { g.consent.current_country = 'DE'; }, 'country'],
    ['CH', (g) => { g.consent.current_country = 'CH'; }, 'country'],
    ['no fresh fetch', (g) => { g.freshFetch = false; }, 'fetch'],
    ['cloud_enabled false', (g) => { g.cloudEnabled = false; }, 'release_off'],
    ['fetched list differs', (g) => { g.allowedRaw = '["US","CA"]'; }, 'allowed_list'],
    ['fetched list does not parse', (g) => { g.allowedRaw = '[US'; }, 'allowed_list'],
  ];
  for (const [name, change, why] of cases) {
    it(`${name} alone closes the gate (${why}) and S21 has words for it`, () => {
      const g = base();
      change(g);
      expect(cloudClosed(g)).toBe(why);
      expect(S[CLOSED_WORDS[why]]).toBeTruthy();
    });
  }
  it('in the app, cloud_enabled false keeps F2 off the cloud and says why', async () => {
    core = await boot('&cloud=0');
    await openGate(core);
    answerAsks(core, 'send');
    const { readLine } = await features();
    expect(await readLine('sofa', [])).toMatchObject({ plain: true, why: 'closed' });
    expect(core.closedReason()).toBe('release_off');
    expect(cloudCalls()).toHaveLength(0);
  });
  it('in the app, a GB answer keeps F2 off the cloud', async () => {
    core = await boot('');
    await openGate(core);
    await core.saveConsent({ current_country: 'GB' });
    answerAsks(core, 'send');
    const { readLine } = await features();
    expect(await readLine('sofa', [])).toMatchObject({ plain: true, why: 'closed' });
    expect(cloudCalls()).toHaveLength(0);
  });
});
