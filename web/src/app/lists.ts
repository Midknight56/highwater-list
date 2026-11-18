// "Save a copy" and "Open a saved copy" (16.A8), and the older lists kept on this device.
// A copy holds the validated records, the personal page and each photo (the original with its hash, the display copy
// and the thumbnail). It never holds consent or preferences: those stay with the device, so a copy never brings a yes.
// Opening a copy or an older list replaces the list in use through the journal; the list in use first becomes an older
// list, so nothing is overwritten. Delete my data removes every older list (16.A4).
import appInfo from '@shared/tables/app.json';
import { app, copyStore, loadPrivate, openOwner, refreshWaiting, set, type PersonalPage } from './core';
import { CLAIM_ID, createRepo, type Snapshot } from '../data/repo';
import { blobBase64, deletePhoto, listPhotos, type PhotoMeta } from '../data/photos';
import { sha256Hex } from '../data/journal';
import { todayIso } from './format';

export const COPY_FORMAT = 'highwater-list-copy';
/** The largest copy this app opens; a bigger file is refused before it is read. */
export const COPY_MAX_BYTES = 200 * 1024 * 1024;

export interface CopyPhoto { meta: PhotoMeta; original: string; display: string; thumb: string }
export interface CopyFile {
  format: typeof COPY_FORMAT; version: 2; app_version: string; made_on: string;
  claim: Snapshot['claim']; rooms: Snapshot['rooms']; items: Snapshot['items']; cards: Snapshot['cards'];
  personal: PersonalPage | null; photos: CopyPhoto[];
}
export type ReadCopy = { ok: true; copy: CopyFile } | { ok: false; why: 'bad' | 'too_big' };

const ID = /^[A-Za-z0-9-]{1,64}$/;

// Test and demo builds keep each list in memory: the same store comes back for the same key.
const memory = new Map<string, Awaited<ReturnType<typeof openOwner>>>();
async function openList(key: string) {
  if (!app.state.fake) return openOwner(key, false);
  let s = memory.get(key);
  if (!s) { s = await openOwner(key, true); memory.set(key, s); }
  return s;
}

async function blobOf(store: { get<T>(t: 'blobs', k: string): Promise<T | undefined> }, key: string): Promise<string> {
  const b = await store.get<Blob>('blobs', key);
  return b ? blobBase64(b) : '';
}

const EXT: Record<PhotoMeta['original_mime'], string> = { 'image/jpeg': 'jpg', 'image/png': 'png', 'image/heic': 'heic', 'image/heif': 'heif' };
/** A photo row as the shared photo schema names its files (the same on every platform). */
const toCopyMeta = (m: PhotoMeta): PhotoMeta => ({ ...m, original_file: `originals/${m.id}.${EXT[m.original_mime]}`, file: `photos/${m.id}.jpg`, thumb_file: `thumbs/${m.id}.jpg` });
/** The same photo row with this app's own file names. */
const toStoreMeta = (m: PhotoMeta): PhotoMeta => ({ ...m, original_file: `photos/${m.id}/original`, file: `photos/${m.id}/display.jpg`, thumb_file: `photos/${m.id}/thumb.jpg` });

async function photosOf(store: Awaited<ReturnType<typeof openOwner>>): Promise<CopyPhoto[]> {
  const out: CopyPhoto[] = [];
  for (const m of await listPhotos(store)) {
    out.push({ meta: toCopyMeta(m), original: await blobOf(store, m.original_file), display: await blobOf(store, m.file), thumb: await blobOf(store, m.thumb_file) });
  }
  return out;
}

async function putPhotos(store: Awaited<ReturnType<typeof openOwner>>, photos: CopyPhoto[]) {
  for (const p of photos) {
    const m = toStoreMeta(p.meta);
    await store.tx(['blobs', 'private'], (t) => {
      t.put('blobs', m.original_file, new Blob([bytesOf(p.original)! as BlobPart], { type: m.original_mime }));
      t.put('blobs', m.file, new Blob([bytesOf(p.display)! as BlobPart], { type: 'image/jpeg' }));
      t.put('blobs', m.thumb_file, new Blob([bytesOf(p.thumb)! as BlobPart], { type: 'image/jpeg' }));
      t.put('private', `photo:${m.id}`, m);
    });
  }
}

/** The copy of the list in use. */
export async function buildCopy(): Promise<CopyFile> {
  const s = app.state.snap;
  const photos = await photosOf(app.store);
  return {
    format: COPY_FORMAT, version: 2, app_version: appInfo.version, made_on: todayIso(),
    claim: s.claim, rooms: s.rooms, items: s.items, cards: s.cards, personal: app.state.personal, photos,
  };
}

function bytesOf(b64: string): Uint8Array | null {
  try {
    const s = atob(b64);
    const out = new Uint8Array(s.length);
    for (let i = 0; i < s.length; i++) out[i] = s.charCodeAt(i);
    return out;
  } catch { return null; }
}

/** Every check before a copy may land: shape, schemas, safe file names, and each original against its hash. */
export async function checkCopy(raw: unknown): Promise<CopyFile | null> {
  const c = raw as Partial<CopyFile> | null;
  if (!c || typeof c !== 'object' || c.format !== COPY_FORMAT || c.version !== 2) return null;
  if (!Array.isArray(c.rooms) || !Array.isArray(c.items) || !Array.isArray(c.cards) || !Array.isArray(c.photos)) return null;
  const g = app.hybrid.guard;
  const ok = (schema: string, v: unknown) => g.check(schema, v).ok;
  if (c.claim !== null && !ok('claim.schema.json', c.claim)) return null;
  if (c.claim && c.claim.id !== CLAIM_ID) return null;
  if (!c.rooms.every((r) => ok('room.schema.json', r) && ID.test(r.id))) return null;
  if (!c.items.every((i) => ok('item.schema.json', i) && ID.test(i.id))) return null;
  if (!c.cards.every((k) => ok('rule_card.schema.json', k) && ID.test(k.id))) return null;
  if (c.personal != null && !ok('local/personal_page.schema.json', c.personal)) return null;
  for (const p of c.photos) {
    const m = p?.meta;
    if (!m || !ok('local/photo.schema.json', m) || !ID.test(m.id)) return null;
    // Only the app's own file names: no folder of the copy's choosing, no "..".
    const named = toCopyMeta(m);
    if (m.original_file !== named.original_file || m.file !== named.file || m.thumb_file !== named.thumb_file) return null;
    const bytes = typeof p.original === 'string' ? bytesOf(p.original) : null;
    if (!bytes || bytes.length !== m.original_bytes || (await sha256Hex(bytes)) !== m.original_sha256) return null;
    if (typeof p.display !== 'string' || typeof p.thumb !== 'string' || !bytesOf(p.display) || !bytesOf(p.thumb)) return null;
  }
  return c as CopyFile;
}

/** Reads a picked file: the size first, then the text, then every check. */
export async function readCopyFile(file: Blob): Promise<ReadCopy> {
  if (file.size > COPY_MAX_BYTES) return { ok: false, why: 'too_big' };
  let raw: unknown;
  try { raw = JSON.parse(await file.text()); } catch { return { ok: false, why: 'bad' }; }
  const copy = await checkCopy(raw);
  return copy ? { ok: true, copy } : { ok: false, why: 'bad' };
}

/** S19 "Open a saved copy": reads and checks the file, then keeps it as a new older list (restore_start, restore_end). */
export async function restoreFromFile(file: Blob): Promise<{ ok: true; key: string; copy: CopyFile } | { ok: false; why: 'bad' | 'too_big' }> {
  app.telemetry.log('restore_start');
  const r = await readCopyFile(file);
  if (!r.ok) { app.telemetry.log('restore_end', { ok: '0' }); return r; }
  const key = await restoreCopy(r.copy);
  app.telemetry.log('restore_end', { ok: '1' });
  return { ok: true, key, copy: r.copy };
}

// ---------- older lists ----------

async function archiveKeys(): Promise<string[]> {
  return ((await app.boot.get<string[]>('archives')) ?? []).filter((k) => k !== app.store.ownerKey);
}

async function addArchive(key: string) {
  await app.boot.set('archives', [...((await app.boot.get<string[]>('archives')) ?? []), key]);
}

async function writeList(store: Awaited<ReturnType<typeof openOwner>>, copy: CopyFile) {
  const repo = createRepo({ store });
  await repo.load();
  if (copy.claim) await repo.putRecords({ claim: copy.claim as never, rooms: copy.rooms, items: copy.items, cards: copy.cards });
  if (copy.personal) await store.put('private', 'personal', copy.personal);
  await putPhotos(store, copy.photos);
  await store.put('meta', 'kept_on', todayIso());
}

/** A checked copy lands as a new older list. The list in use is not touched. Returns its key. */
export async function restoreCopy(copy: CopyFile): Promise<string> {
  const key = `copies/${crypto.randomUUID()}`;
  const store = await openList(key);
  await writeList(store, copy);
  store.close();
  await addArchive(key);
  return key;
}

export interface OlderList { key: string; date: string; items: number }

/** The older lists on this device, newest first. */
export async function olderLists(): Promise<OlderList[]> {
  const out: OlderList[] = [];
  for (const key of await archiveKeys()) {
    const store = await openList(key);
    const repo = createRepo({ store });
    await repo.load();
    const s = repo.snap();
    const kept = await store.get<string>('meta', 'kept_on');
    store.close();
    out.push({ key, date: kept ?? s.claim?.updated_at?.slice(0, 10) ?? '', items: s.items.length });
  }
  return out.sort((a, b) => (a.date < b.date ? 1 : -1));
}

/**
 * Opens an older list (a restored copy is one): the list in use is kept first as a new older list, then the chosen
 * list replaces it through the journal, then the chosen older list goes. Consent and preferences stay as they are.
 */
export async function openOlderList(key: string): Promise<boolean> {
  if (!(await archiveKeys()).includes(key)) return false;
  // 1. Keep the list in use.
  const keepKey = `copies/${crypto.randomUUID()}`;
  const keep = await openList(keepKey);
  await copyStore(app.store, keep);
  await keep.del('private', 'consent');
  await keep.del('private', 'prefs');
  await keep.put('meta', 'kept_on', todayIso());
  keep.close();
  await addArchive(keepKey);
  // 2. Read the chosen list.
  const from = await openList(key);
  const repo = createRepo({ store: from });
  await repo.load();
  const t = repo.snap();
  const personal = (await from.get<PersonalPage>('private', 'personal')) ?? null;
  const photos = await photosOf(from);
  from.close();
  // 3. Replace the list in use. The claim is an update of the claim here (same created_at, revision one up).
  const s = app.repo.snap();
  for (const i of s.items) await app.repo.deleteItem(i.id);
  for (const c of s.cards) await app.repo.deleteCard(c.id);
  for (const r of s.rooms) await app.repo.deleteRoom(r.id);
  for (const p of await listPhotos(app.store)) await deletePhoto(app.store, p);
  const claim = t.claim && s.claim ? { ...t.claim, created_at: s.claim.created_at, revision: s.claim.revision + 1 } : t.claim;
  if (claim) await app.repo.putRecords({ claim: claim as never, rooms: t.rooms, items: t.items, cards: t.cards });
  if (personal) await app.store.put('private', 'personal', personal); else await app.store.del('private', 'personal');
  await putPhotos(app.store, photos);
  // 4. The chosen older list is now the list in use.
  await app.boot.set('archives', ((await app.boot.get<string[]>('archives')) ?? []).filter((k) => k !== key));
  memory.delete(key);
  if (!app.state.fake) {
    const { deleteOwnerDb } = await import('../data/ownerStore');
    await deleteOwnerDb(key).catch(() => undefined);
  }
  await loadPrivate();
  set({ snap: app.repo.snap() });
  await refreshWaiting();
  return true;
}
