// Photo evidence (16.A8): the original bytes untouched with their hash, plus a display copy and a thumbnail.
import type { OwnerStore } from './ownerStore';
import { sha256Hex } from './journal';

export interface PhotoMeta {
  id: string; schema_version: 1; room_id: string; original_file: string; original_mime: 'image/jpeg' | 'image/png' | 'image/heic' | 'image/heif';
  original_bytes: number; original_sha256: string; file: string; thumb_file: string; width: number; height: number; taken_at: string; shared_crop: boolean;
}

export const PHOTO_TYPES = ['image/jpeg', 'image/png', 'image/heic', 'image/heif'];

const EXT: Record<PhotoMeta['original_mime'], string> = { 'image/jpeg': 'jpg', 'image/png': 'png', 'image/heic': 'heic', 'image/heif': 'heif' };

/** A photo's file names, as the shared photo schema names them (local/photo.schema.json, the same on every platform). */
export function photoNames(id: string, mime: PhotoMeta['original_mime']): Pick<PhotoMeta, 'original_file' | 'file' | 'thumb_file'> {
  return { original_file: `originals/${id}.${EXT[mime] ?? 'jpg'}`, file: `photos/${id}.jpg`, thumb_file: `thumbs/${id}.jpg` };
}

/** The names this app used before 18 Nov 2026; a copy or a store that still has them is moved (movePhotoNames). */
export function oldPhotoNames(id: string): Pick<PhotoMeta, 'original_file' | 'file' | 'thumb_file'> {
  return { original_file: `photos/${id}/original`, file: `photos/${id}/display.jpg`, thumb_file: `photos/${id}/thumb.jpg` };
}

const same = (a: Blob | undefined, b: Blob | undefined) =>
  !!a && !!b && a.size === b.size && Promise.all([a.arrayBuffer(), b.arrayBuffer()]).then(([x, y]) => {
    const u = new Uint8Array(x), v = new Uint8Array(y);
    return u.every((n, i) => n === v[i]);
  });

/**
 * One time, at start: photos saved under the old names move to the schema names. Crash safe: the files are copied,
 * read back and compared, then the row and the old files change in one transaction. A move cut short runs again on
 * the next start (the row still has the old names, and the copy is simply written again).
 */
export async function movePhotoNames(store: OwnerStore): Promise<number> {
  let moved = 0;
  for (const m of await listPhotos(store)) {
    const to = photoNames(m.id, m.original_mime);
    if (m.original_file === to.original_file && m.file === to.file && m.thumb_file === to.thumb_file) continue;
    const pairs = ([['original_file', 'original_file'], ['file', 'file'], ['thumb_file', 'thumb_file']] as const)
      .map(([k]) => [m[k], to[k]] as const).filter(([a, b]) => a !== b);
    const blobs = await Promise.all(pairs.map(([from]) => store.get<Blob>('blobs', from)));
    await store.tx(['blobs'], (t) => { pairs.forEach(([, dest], i) => { if (blobs[i]) t.put('blobs', dest, blobs[i]); }); });
    for (const [i, [, dest]] of pairs.entries()) {
      if (blobs[i] && !(await same(blobs[i], await store.get<Blob>('blobs', dest)))) return moved;
    }
    await store.tx(['blobs', 'private'], (t) => {
      t.put('private', `photo:${m.id}`, { ...m, ...to });
      for (const [i, [from]] of pairs.entries()) if (blobs[i]) t.del('blobs', from);
    });
    moved++;
  }
  return moved;
}

async function decode(blob: Blob): Promise<ImageBitmap> {
  return createImageBitmap(blob);
}

/** Re encodes to JPEG at most `max` px on the long side. A new canvas drops every metadata block. */
export async function jpegCopy(src: Blob | ImageBitmap, max: number, quality = 0.85): Promise<{ blob: Blob; width: number; height: number }> {
  const bmp = src instanceof Blob ? await decode(src) : src;
  const scale = Math.min(1, max / Math.max(bmp.width, bmp.height));
  const width = Math.max(1, Math.round(bmp.width * scale));
  const height = Math.max(1, Math.round(bmp.height * scale));
  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  canvas.getContext('2d')!.drawImage(bmp, 0, 0, width, height);
  const blob = await new Promise<Blob>((res, rej) => canvas.toBlob((b) => (b ? res(b) : rej(new Error('encode'))), 'image/jpeg', quality));
  return { blob, width, height };
}

export async function cropJpeg(src: Blob, box: { x: number; y: number; w: number; h: number }, max = 1024): Promise<{ blob: Blob; width: number; height: number }> {
  const bmp = await decode(src);
  const sx = Math.round(box.x * bmp.width), sy = Math.round(box.y * bmp.height);
  const sw = Math.max(1, Math.round(box.w * bmp.width)), sh = Math.max(1, Math.round(box.h * bmp.height));
  const scale = Math.min(1, max / Math.max(sw, sh));
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(sw * scale);
  canvas.height = Math.round(sh * scale);
  canvas.getContext('2d')!.drawImage(bmp, sx, sy, sw, sh, 0, 0, canvas.width, canvas.height);
  const blob = await new Promise<Blob>((res, rej) => canvas.toBlob((b) => (b ? res(b) : rej(new Error('encode'))), 'image/jpeg', 0.85));
  return { blob, width: canvas.width, height: canvas.height };
}

export async function savePhoto(store: OwnerStore, file: Blob, roomId: string, now: string): Promise<PhotoMeta> {
  const mime = (PHOTO_TYPES.includes(file.type) ? file.type : 'image/jpeg') as PhotoMeta['original_mime'];
  const bytes = new Uint8Array(await file.arrayBuffer());
  const id = crypto.randomUUID();
  const disp = await jpegCopy(file, 1600);
  const thumb = await jpegCopy(file, 240, 0.75);
  const meta: PhotoMeta = {
    id, schema_version: 1, room_id: roomId, ...photoNames(id, mime), original_mime: mime, original_bytes: bytes.length,
    original_sha256: await sha256Hex(bytes),
    width: disp.width, height: disp.height, taken_at: now, shared_crop: false,
  };
  await store.tx(['blobs', 'private'], (t) => {
    t.put('blobs', meta.original_file, new Blob([bytes], { type: mime }));
    t.put('blobs', meta.file, disp.blob);
    t.put('blobs', meta.thumb_file, thumb.blob);
    t.put('private', `photo:${id}`, meta);
  });
  return meta;
}

export async function listPhotos(store: OwnerStore): Promise<PhotoMeta[]> {
  return (await store.all<PhotoMeta>('private')).filter((r) => r.key.startsWith('photo:')).map((r) => r.value).sort((a, b) => (a.taken_at < b.taken_at ? -1 : 1));
}

export async function deletePhoto(store: OwnerStore, p: PhotoMeta): Promise<void> {
  await store.tx(['blobs', 'private'], (t) => {
    t.del('blobs', p.original_file); t.del('blobs', p.file); t.del('blobs', p.thumb_file); t.del('private', `photo:${p.id}`);
  });
}

/** "Add it here": only a file whose hash matches the missing original is taken. */
export async function addMissingOriginal(store: OwnerStore, p: PhotoMeta, file: Blob): Promise<boolean> {
  const bytes = new Uint8Array(await file.arrayBuffer());
  if ((await sha256Hex(bytes)) !== p.original_sha256) return false;
  const disp = await jpegCopy(file, 1600);
  const thumb = await jpegCopy(file, 240, 0.75);
  await store.tx(['blobs'], (t) => {
    t.put('blobs', p.original_file, new Blob([bytes], { type: p.original_mime }));
    t.put('blobs', p.file, disp.blob);
    t.put('blobs', p.thumb_file, thumb.blob);
  });
  return true;
}

const urls = new Map<string, string>();
/** An object URL for a stored blob, cached for the session. */
export async function blobUrl(store: OwnerStore, key: string): Promise<string | null> {
  const k = `${store.ownerKey}|${key}`;
  if (urls.has(k)) return urls.get(k)!;
  const b = await store.get<Blob>('blobs', key);
  if (!b) return null;
  const u = URL.createObjectURL(b);
  urls.set(k, u);
  return u;
}

export async function blobBase64(b: Blob): Promise<string> {
  const bytes = new Uint8Array(await b.arrayBuffer());
  let s = '';
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return btoa(s);
}
