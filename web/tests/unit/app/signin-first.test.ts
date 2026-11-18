// A cloud model call waits for a Firebase user. AI Logic refuses a call with no signed in user: HTTP 401
// "Request is missing required authentication credential", seen on the judges preview on 17 Nov in 3 of 4 runs,
// each time the call left before the anonymous sign up finished. With sync off nothing else signs in, so every
// cloud read would fail. Two sign ups at once would make two users, so there is one at a time.
import { describe, it, expect, afterEach, vi } from 'vitest';
import { boot, stop, openGate } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(async () => { await stop(core); vi.resetModules(); });

/** A stand in Firebase whose quiet sign in takes 50 ms, and a log of "was there a user" at each model call. */
function slowFirebase() {
  let user: { uid: string } | null = null;
  const f = { signIns: 0, userAtCall: [] as boolean[] };
  core.app.fb = { kit: {
    currentUser: () => user,
    signInQuietly: async () => { f.signIns++; await new Promise((r) => setTimeout(r, 50)); user = { uid: 'u1' }; return 'signed_in' as const; },
  } } as never;
  const calls = core.app.demo!.calls;
  const push = calls.push.bind(calls);
  calls.push = (...c: Parameters<typeof push>) => { f.userAtCall.push(user !== null); return push(...c); };
  return f;
}

const note = (source: 'cloud' | 'device') => {
  core.app.demo!.scripts.push({ match: 'F3_note', steps: [{ text: 'The sofa is soaked.', source }] });
  return core.app.hybrid.router.run<string>('F3_note', { prompt: 'Write one plain sentence for an insurance contents list. Item: sofa' }, { mode: 'PREFER_ON_DEVICE', consentGiven: true });
};

describe('a Firebase user before a cloud call', () => {
  it('two cloud reads at once with no user yet: both wait for one sign in', async () => {
    core = await boot('');
    await core.saveConsent({ sync_on: false });
    await openGate(core);
    const f = slowFirebase();
    const r = await Promise.all([note('cloud'), note('cloud')]);
    expect(r.map((x) => x.source)).toEqual(['cloud', 'cloud']);
    expect(f.userAtCall).toEqual([true, true]);
    expect(f.signIns).toBe(1);
  });

  it('offline, an on device read does not wait for a sign in', async () => {
    core = await boot('&device=available&offline=1');
    await core.saveConsent({ sync_on: false, cloud_help_on: true, adult: 'yes', current_country: 'CA', text_features: [] });
    const f = slowFirebase();
    const r = await note('device');
    expect(r.source).toBe('device');
    expect(f.userAtCall).toEqual([false]);
    expect(f.signIns).toBe(0);
  });
});
