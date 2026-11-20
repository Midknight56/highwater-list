/// <reference types="node" />
// Link Google says what happened when it does not link. On 20 Nov a try on the judges preview closed the Google popup
// and showed nothing at all: a closed popup was silent, and every other refusal said the cloud refused a request.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

async function tryLink(answer: unknown) {
  core = await boot();
  const app = core.app;
  app.state = { ...app.state, fake: false, account: 'anonymous' };
  app.fb = { kit: { linkGoogle: async () => answer } } as never;
  const { linkGoogle, linkLineKey } = await import('../../../src/app/account');
  const r = await linkGoogle();
  const ends = app.events.filter((e) => e.name === 'link_end').map((e) => e.params);
  return { r, key: linkLineKey(r), ends };
}

describe('Link Google that does not link', () => {
  it('a closed popup says the sign in did not finish, and logs the reason only', async () => {
    const { r, key, ends } = await tryLink({ linked: false, reason: 'cancelled', code: 'auth/popup-closed-by-user' });
    expect(r.kind).toBe('cancelled');
    expect(key).toBe('more.link_cancelled');
    expect(ends.at(-1)).toEqual({ provider: 'google', ok: '0', reason: 'cancelled' });
  });

  it('any other refusal says the sign in did not work, never that the cloud refused', async () => {
    const { r, key, ends } = await tryLink({ linked: false, reason: 'other', code: 'auth/unauthorized-domain' });
    expect(r.kind).toBe('failed');
    expect(key).toBe('more.link_failed');
    expect(ends.at(-1)).toEqual({ provider: 'google', ok: '0', reason: 'failed' });
    expect(JSON.stringify(ends)).not.toContain('auth/');
  });

  // 20 Nov, his Chrome: a pop-up blocker extension shut the Google window about 2 s after the click (kit reason blocked).
  it('a window the browser blocked or shut at once says to allow pop-ups, and logs the reason only', async () => {
    const { r, key, ends } = await tryLink({ linked: false, reason: 'blocked', code: 'auth/popup-closed-by-user' });
    expect(r.kind).toBe('blocked');
    expect(key).toBe('more.link_blocked');
    expect(ends.at(-1)).toEqual({ provider: 'google', ok: '0', reason: 'blocked' });
  });

  it('a link that works shows no line', async () => {
    const { r, key } = await tryLink({ linked: true });
    expect(r.kind).toBe('linked');
    expect(key).toBeNull();
  });
});
