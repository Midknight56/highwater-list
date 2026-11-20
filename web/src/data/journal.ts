// The durable journal (16.A4). Every edit is a change row saved with its record in one local transaction.
// Replay sends the rows in order, each in a Firestore transaction that compares the cloud record to base_sha256.
import type { OwnerStore, Tx } from './ownerStore';

export type ChangeState = 'pending' | 'sending' | 'acknowledged' | 'conflict' | 'rejected';
export interface Change {
  schema_version: 1;
  id: string;
  owner_key: string;
  /** `claims/<id>` or `claims/<id>/<rooms|items|cards|jobs>/<id>`, under `users/<uid>/`. */
  path: string;
  base_sha256: string | null;
  after: Record<string, unknown> | null;
  state: ChangeState;
}

const PATH = /^claims\/[a-f0-9-]{36}(\/(rooms|items|cards|jobs)\/[a-f0-9-]{36})?$/;

/** Canonical JSON: object keys sorted at every depth, arrays kept in order. */
export function canonical(v: unknown): string {
  if (v === null || typeof v !== 'object') return JSON.stringify(v);
  if (Array.isArray(v)) return `[${v.map(canonical).join(',')}]`;
  const o = v as Record<string, unknown>;
  return `{${Object.keys(o).filter((k) => o[k] !== undefined).sort().map((k) => `${JSON.stringify(k)}:${canonical(o[k])}`).join(',')}}`;
}

export async function sha256Hex(data: string | Uint8Array | ArrayBuffer): Promise<string> {
  const bytes = typeof data === 'string' ? new TextEncoder().encode(data) : data instanceof Uint8Array ? data : new Uint8Array(data);
  const h = await crypto.subtle.digest('SHA-256', bytes as BufferSource);
  return [...new Uint8Array(h)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

export const recordHash = async (r: unknown | null | undefined): Promise<string | null> => (r == null ? null : sha256Hex(canonical(r)));

/** What the cloud side of replay must do. The Firestore form is in syncRemote.ts. */
export interface SyncRemote {
  /** In one transaction: cloud hash == afterHash -> 'same'; cloud hash == base -> write `after` (null deletes) -> 'ok';
   * else 'conflict'. A rules refusal -> 'denied'. No signal throws. */
  apply(path: string, base: string | null, after: Record<string, unknown> | null, afterHash: string | null): Promise<'ok' | 'same' | 'conflict' | 'denied'>;
  read(path: string): Promise<Record<string, unknown> | null>;
}

const key = (seq: number) => `c:${String(seq).padStart(10, '0')}`;

/** Saves a record and its change row in one transaction. Returns the change. */
export async function writeWithChange(
  store: OwnerStore,
  path: string,
  after: Record<string, unknown> | null,
  newId: () => string,
  o: { ifAbsent?: () => Error } = {},
): Promise<Change> {
  if (!PATH.test(path)) throw new Error(`journal: bad path ${path}`);
  return store.tx(['records', 'changes', 'meta'], async (t: Tx) => {
    const before = await t.get<Record<string, unknown>>('records', path);
    // A create that must not land on a saved record (the claim): refused inside the same transaction.
    if (before && o.ifAbsent) throw o.ifAbsent();
    const seq = ((await t.get<number>('meta', 'seq')) ?? 0) + 1;
    const change: Change = { schema_version: 1, id: newId(), owner_key: store.ownerKey, path, base_sha256: await recordHash(before), after, state: 'pending' };
    t.put('meta', 'seq', seq);
    t.put('changes', key(seq), change);
    if (after) t.put('records', path, after); else t.del('records', path);
    return change;
  });
}

export async function changes(store: OwnerStore): Promise<Array<{ key: string; value: Change }>> {
  return (await store.all<Change>('changes')).sort((a, b) => (a.key < b.key ? -1 : 1));
}

export async function waitingCount(store: OwnerStore): Promise<number> {
  return (await changes(store)).filter((c) => c.value.state !== 'acknowledged').length;
}

export interface ReplayResult { sent: number; same: number; conflicts: number; denied: number; offline: boolean }

/** Sends waiting rows in order. A conflict holds later rows of the same path and of its children. A refusal holds
 *  only later rows of the same path: the refused row stays waiting with its reason, and one bad record cannot keep
 *  the rest of the list from the account (judge walk H0, 18 Nov). A child the rules truly need the parent for is
 *  refused on its own, and shows as refused too. */
export async function replay(store: OwnerStore, remote: SyncRemote, o: { canSync: () => boolean }): Promise<ReplayResult> {
  const res: ReplayResult = { sent: 0, same: 0, conflicts: 0, denied: 0, offline: false };
  const held = new Set<string>();
  const heldSelf = new Set<string>();
  for (const { key: k, value: c } of await changes(store)) {
    if (!o.canSync()) break;
    if (c.state === 'acknowledged') { await store.del('changes', k); continue; }
    if (c.state === 'rejected' || heldSelf.has(c.path)) {
      heldSelf.add(c.path);
      continue;
    }
    if (c.state === 'conflict' || [...held].some((h) => c.path === h || c.path.startsWith(`${h}/`))) {
      held.add(c.path);
      continue;
    }
    await store.put('changes', k, { ...c, state: 'sending' });
    let out: Awaited<ReturnType<SyncRemote['apply']>>;
    try {
      out = await remote.apply(c.path, c.base_sha256, c.after, await recordHash(c.after));
    } catch {
      await store.put('changes', k, { ...c, state: 'pending' });
      res.offline = true;
      break;
    }
    if (out === 'ok' || out === 'same') {
      await store.del('changes', k);
      out === 'ok' ? res.sent++ : res.same++;
    } else {
      await store.put('changes', k, { ...c, state: out === 'conflict' ? 'conflict' : 'rejected' });
      (out === 'conflict' ? held : heldSelf).add(c.path);
      out === 'conflict' ? res.conflicts++ : res.denied++;
    }
  }
  return res;
}

/** "Use this version": the local record wins. The change is rebuilt on the cloud record's hash. */
export async function keepLocal(store: OwnerStore, changeKey: string, remote: SyncRemote, bump: (r: Record<string, unknown>, cloud: Record<string, unknown> | null) => Record<string, unknown>): Promise<void> {
  const c = await store.get<Change>('changes', changeKey);
  if (!c) return;
  const cloud = await remote.read(c.path);
  const after = c.after ? bump(c.after, cloud) : null;
  await store.tx(['changes', 'records'], async (t) => {
    t.put('changes', changeKey, { ...c, after, base_sha256: await recordHash(cloud), state: 'pending' });
    if (after) t.put('records', c.path, after);
  });
}

/** "Use account version": the cloud record replaces the local one; the change row goes. */
export async function takeCloud(store: OwnerStore, changeKey: string, remote: SyncRemote): Promise<void> {
  const c = await store.get<Change>('changes', changeKey);
  if (!c) return;
  const cloud = await remote.read(c.path);
  await store.tx(['changes', 'records'], (t) => {
    t.del('changes', changeKey);
    if (cloud) t.put('records', c.path, cloud); else t.del('records', c.path);
  });
}
