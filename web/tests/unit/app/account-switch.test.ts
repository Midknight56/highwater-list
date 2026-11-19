/// <reference types="node" />
// Spec C R29, web half (Android: MoreTest). A Google sign in that already has its own list: "Use account list"
// (account.ts useAccountList, which calls adoptAccount(uid, { copyLocal: false })) loads the account's list with nothing
// of this device's list merged into it and nothing sent back up, and keeps this device's list whole as an archive.
// "Keep this" changes nothing: S19 only closes the choice.
import { describe, it, expect, afterEach } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { boot, stop } from './boot';
import { waitingCount } from '../../../src/data/journal';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

describe('R29 a sign in that already has a list', () => {
  it('Use account list loads the account list, merges nothing, sends nothing up, and keeps the old list whole', async () => {
    core = await boot('&seed=walkthrough');
    const app = core.app;
    const old = app.store;
    const oldKey = old.ownerKey;
    const oldItems = app.state.snap.items.map((i) => i.id).sort();
    expect(oldItems.length).toBeGreaterThan(1);
    const oldRecords = (await old.all('records')).length;

    // The account's own list in the cloud: the same claim, one item, a piano.
    const claim = app.state.snap.claim!;
    const piano = { ...app.state.snap.items[0]!, id: '00000000-0000-4000-8000-0000000002a9', name: 'Piano' };
    const before = app.remote.tree.bind(app.remote);
    app.remote.tree = async () => ({ claim, rooms: app.state.snap.rooms, items: [piano], cards: [] }) as never;
    try {
      await core.adoptAccount('uid-other', { copyLocal: false });
    } finally {
      app.remote.tree = before;
    }

    expect(app.store.ownerKey).toBe('accounts/uid-other');
    expect(app.state.snap.items.map((i) => i.id)).toEqual([piano.id]);
    expect(await waitingCount(app.store), 'the account list is not sent back up').toBe(0);
    const keptIn = (await app.store.all('records')).map((r) => JSON.stringify(r.value));
    for (const id of oldItems) expect(keptIn.some((v) => v.includes(id)), `old item ${id} is not merged into the account`).toBe(false);
    expect(await app.boot.get<string[]>('archives')).toContain(oldKey);
    expect((await old.all('records')).length, 'the old list is kept whole').toBe(oldRecords);
  });

  it('Keep this only closes the choice: S19 writes nothing for it', () => {
    const src = readFileSync(fileURLToPath(new URL('../../../src/screens/S19More.tsx', import.meta.url)), 'utf8');
    const keep = src.split('\n').find((l) => l.includes("t('more.keep_this')"))!;
    expect(keep).toContain('setLink(null)');
    expect(keep).not.toMatch(/adoptAccount|useAccountList|app\.store|app\.repo|put\(/);
  });
});
