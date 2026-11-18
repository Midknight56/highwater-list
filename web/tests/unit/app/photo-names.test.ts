/// <reference types="node" />
// Photo file names follow the shared contract (local/photo.schema.json): originals/<id>.<ext>, photos/<id>.jpg,
// thumbs/<id>.jpg. Photos saved under the old names move once at start, crash safe, with equal bytes.
import { describe, it, expect, afterAll } from 'vitest';
import { boot, stop } from './boot';

const core = await boot('&device=available');
afterAll(() => stop(core));
const { app } = core;
const ID = 'aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee';
const bytes = new Uint8Array([9, 8, 7, 6, 5]);

async function plantOld() {
  const { sha256Hex } = await import('../../../src/data/journal');
  const { oldPhotoNames } = await import('../../../src/data/photos');
  const old = oldPhotoNames(ID);
  const meta = { id: ID, schema_version: 1, room_id: ID, ...old, original_mime: 'image/jpeg', original_bytes: bytes.length,
    original_sha256: await sha256Hex(bytes), width: 4, height: 4, taken_at: '2026-11-18T10:00:00.000Z', shared_crop: false };
  await app.store.tx(['blobs', 'private'], (t) => {
    t.put('blobs', old.original_file, new Blob([bytes]));
    t.put('blobs', old.file, new Blob([new Uint8Array([1])]));
    t.put('blobs', old.thumb_file, new Blob([new Uint8Array([2])]));
    t.put('private', `photo:${ID}`, meta);
  });
  return meta;
}
const read = async (k: string) => { const b = await app.store.get<Blob>('blobs', k); return b ? new Uint8Array(await b.arrayBuffer()) : null; };

describe('photo file names', () => {
  it('a new photo row passes the shared photo schema', async () => {
    const { photoNames } = await import('../../../src/data/photos');
    const row = { id: ID, schema_version: 1, room_id: ID, ...photoNames(ID, 'image/png'), original_mime: 'image/png', original_bytes: 5,
      original_sha256: 'a'.repeat(64), width: 4, height: 4, taken_at: '2026-11-18T10:00:00.000Z', shared_crop: false };
    expect(app.hybrid.guard.check('local/photo.schema.json', row).errors).toEqual([]);
    expect(row.original_file).toBe(`originals/${ID}.png`);
  });

  it('old names move at start: the files are found under the new names with equal bytes, and the old files go', async () => {
    const { movePhotoNames, listPhotos } = await import('../../../src/data/photos');
    await plantOld();
    expect(await movePhotoNames(app.store)).toBe(1);
    const m = (await listPhotos(app.store)).find((p) => p.id === ID)!;
    expect([m.original_file, m.file, m.thumb_file]).toEqual([`originals/${ID}.jpg`, `photos/${ID}.jpg`, `thumbs/${ID}.jpg`]);
    expect(app.hybrid.guard.check('local/photo.schema.json', m).errors).toEqual([]);
    expect(await read(m.original_file)).toEqual(bytes);
    expect(await read(m.thumb_file)).toEqual(new Uint8Array([2]));
    expect(await read(`photos/${ID}/original`)).toBeNull();
    expect(await movePhotoNames(app.store)).toBe(0);
  });

  it('a move cut short (new files written, row not yet changed) finishes on the next start', async () => {
    const { movePhotoNames, photoNames } = await import('../../../src/data/photos');
    await plantOld();
    const to = photoNames(ID, 'image/jpeg');
    await app.store.put('blobs', to.original_file, new Blob([bytes]));
    expect(await movePhotoNames(app.store)).toBe(1);
    expect(await read(to.original_file)).toEqual(bytes);
    expect(await read(`photos/${ID}/original`)).toBeNull();
  });

  it('a copy made with the old names still opens', async () => {
    const lists = await import('../../../src/app/lists');
    if (!app.repo.snap().claim) await app.repo.createClaim({ loss_date: '2026-11-01', cause: 'flood', currency: 'USD', currency_places: 2, home_kind: 'house' });
    const copy = await lists.buildCopy();
    const { oldPhotoNames } = await import('../../../src/data/photos');
    for (const p of copy.photos) Object.assign(p.meta, oldPhotoNames(p.meta.id));
    const r = await lists.restoreFromFile(new Blob([JSON.stringify(copy)]));
    expect(r.ok).toBe(true);
  });
});
