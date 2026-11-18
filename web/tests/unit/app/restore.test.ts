/// <reference types="node" />
// 16.A8 "Save a copy" and "Open a saved copy": the copy carries the records, the personal page and the photos with
// their hashes; it lands as a new older list; opening it keeps the list in use as an older list; a changed, foreign or
// too big file changes nothing; consent and preferences stay with the device.
import { describe, it, expect, afterAll } from 'vitest';
import { boot, stop } from './boot';

const core = await boot('&device=available');
afterAll(() => stop(core));
const { app } = core;

const PHOTO_ID = '11111111-2222-4333-8444-555555555555';
const bytes = new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8, 9]);

async function seed() {
  const { sha256Hex } = await import('../../../src/data/journal');
  if (!app.repo.snap().claim) await app.repo.createClaim({ loss_date: '2026-11-01', cause: 'flood', currency: 'USD', currency_places: 2, home_kind: 'house' });
  const room = app.repo.snap().rooms[0]!;
  await app.repo.addItem({ room_id: room.id, name: 'Lamp', qty: 1, damage_state: 'damaged' } as never);
  const meta = {
    id: PHOTO_ID, schema_version: 1, room_id: room.id, original_file: `photos/${PHOTO_ID}/original`, original_mime: 'image/jpeg',
    original_bytes: bytes.length, original_sha256: await sha256Hex(bytes), file: `photos/${PHOTO_ID}/display.jpg`,
    thumb_file: `photos/${PHOTO_ID}/thumb.jpg`, width: 10, height: 10, taken_at: '2026-11-18T10:00:00.000Z', shared_crop: false,
  };
  await app.store.tx(['blobs', 'private'], (t) => {
    t.put('blobs', meta.original_file, new Blob([bytes], { type: 'image/jpeg' }));
    t.put('blobs', meta.file, new Blob([new Uint8Array([7])], { type: 'image/jpeg' }));
    t.put('blobs', meta.thumb_file, new Blob([new Uint8Array([8])], { type: 'image/jpeg' }));
    t.put('private', `photo:${PHOTO_ID}`, meta);
  });
}

const file = (o: unknown) => new Blob([JSON.stringify(o)], { type: 'application/json' });
const names = () => app.repo.snap().items.map((i) => i.name).sort();

describe('16.A8 restore', () => {
  it('round trip: save a copy, clear the list, open the copy; records and photo bytes are equal', async () => {
    const lists = await import('../../../src/app/lists');
    await seed();
    const before = { claim: app.repo.snap().claim, rooms: app.repo.snap().rooms, items: app.repo.snap().items };
    const copy = await lists.buildCopy();
    expect(copy.photos).toHaveLength(1);
    expect(copy.photos[0]!.meta.original_file).toBe(`originals/${PHOTO_ID}.jpg`);
    expect(JSON.stringify(copy)).not.toContain('"consent"');

    // The list goes (as after Delete my data, the list in use is empty).
    for (const i of app.repo.snap().items) await app.repo.deleteItem(i.id);
    expect(names()).toEqual([]);

    const r = await lists.restoreFromFile(file(copy));
    expect(r.ok).toBe(true);
    expect(core.app.events.filter((e) => e.name === 'restore_end').at(-1)?.params).toEqual({ ok: '1' });
    // It lands as an older list; the list in use is not touched yet.
    expect(names()).toEqual([]);
    const older = await lists.olderLists();
    expect(older.map((o) => o.key)).toContain((r as { key: string }).key);

    await core.saveConsent({ text_features: ['F2_line'] });
    expect(await lists.openOlderList((r as { key: string }).key)).toBe(true);
    const after = app.repo.snap();
    expect(after.items.map((i) => ({ ...i }))).toEqual(before.items);
    expect(after.rooms).toEqual(before.rooms);
    expect(after.claim?.loss_date).toBe(before.claim?.loss_date);
    const blob = await app.store.get<Blob>('blobs', `photos/${PHOTO_ID}/original`);
    expect(new Uint8Array(await blob!.arrayBuffer())).toEqual(bytes);
    // The device's yes stays; the copy brought none.
    expect(app.state.consent.text_features).toEqual(['F2_line']);
    // The emptied list in use was kept as an older list, not overwritten.
    expect((await lists.olderLists()).some((o) => o.items === 0)).toBe(true);
  });

  it('opening an older list keeps the list in use as an older list', async () => {
    const lists = await import('../../../src/app/lists');
    const now = names();
    const empty = (await lists.olderLists()).find((o) => o.items === 0)!;
    expect(await lists.openOlderList(empty.key)).toBe(true);
    expect(names()).toEqual([]);
    const back = (await lists.olderLists()).find((o) => o.items === now.length)!;
    expect(await lists.openOlderList(back.key)).toBe(true);
    expect(names()).toEqual(now);
  });

  it('a changed photo, a path trick, a foreign file and a too big file change nothing', async () => {
    const lists = await import('../../../src/app/lists');
    const good = await lists.buildCopy();
    const count = (await lists.olderLists()).length;
    const changed = structuredClone(good); changed.photos[0]!.original = btoa('other bytes');
    const trick = structuredClone(good); trick.photos[0]!.meta.original_file = `originals/../local/${PHOTO_ID}.jpg`;
    const consent = { ...structuredClone(good), version: 1 };
    for (const bad of [changed, trick, consent, { format: 'something-else' }]) {
      const r = await lists.restoreFromFile(file(bad));
      expect(r).toEqual({ ok: false, why: 'bad' });
    }
    expect(await lists.restoreFromFile(new Blob(['{not json']))).toEqual({ ok: false, why: 'bad' });
    const huge = { size: lists.COPY_MAX_BYTES + 1, text: () => { throw new Error('read a too big file'); } } as unknown as Blob;
    expect(await lists.restoreFromFile(huge)).toEqual({ ok: false, why: 'too_big' });
    expect((await lists.olderLists()).length).toBe(count);
    expect(core.app.events.filter((e) => e.name === 'restore_end').at(-1)?.params).toEqual({ ok: '0' });
  });
});
