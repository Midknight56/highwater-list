// The owner keyed device store (16.A4). One store per owner: `local/<install id>` before sign in, then
// `accounts/<uid>`. Every table lives in one IndexedDB database, so a record and its journal row commit together.

export const TABLES = ['records', 'changes', 'blobs', 'private', 'work', 'ledger', 'meta'] as const;
export type Table = (typeof TABLES)[number];

export interface Tx {
  get<T = unknown>(table: Table, key: string): Promise<T | undefined>;
  put(table: Table, key: string, value: unknown): void;
  del(table: Table, key: string): void;
}

export interface OwnerStore {
  readonly ownerKey: string;
  get<T = unknown>(table: Table, key: string): Promise<T | undefined>;
  all<T = unknown>(table: Table): Promise<Array<{ key: string; value: T }>>;
  put(table: Table, key: string, value: unknown): Promise<void>;
  del(table: Table, key: string): Promise<void>;
  /** One atomic transaction over the named tables. A throw inside rolls every write back. */
  tx<R>(tables: Table[], fn: (t: Tx) => Promise<R> | R): Promise<R>;
  clear(): Promise<void>;
  close(): void;
}

/** A store key may hold only these characters, so no path tricks reach a file name (16.A3). */
export function safeKey(k: string): string {
  if (!/^[A-Za-z0-9_:./-]{1,200}$/.test(k) || k.includes('..') || k.startsWith('/')) throw new Error(`store: bad key "${k}"`);
  return k;
}

export function dbName(ownerKey: string): string {
  return `hl-${ownerKey.replace(/[^A-Za-z0-9_-]/g, '_')}`;
}

export function createMemoryOwnerStore(ownerKey: string, opts: { failWrites?: () => boolean } = {}): OwnerStore {
  const data = new Map<Table, Map<string, unknown>>(TABLES.map((t) => [t, new Map()]));
  const clone = <T>(v: T): T => (v === undefined ? v : structuredClone(v));
  const check = () => {
    if (opts.failWrites?.()) throw new Error('QuotaExceededError');
  };
  return {
    ownerKey,
    async get(t, k) { return clone(data.get(t)!.get(k)) as never; },
    async all(t) { return [...data.get(t)!.entries()].map(([key, value]) => ({ key, value: clone(value) as never })); },
    async put(t, k, v) { check(); data.get(t)!.set(safeKey(k), clone(v)); },
    async del(t, k) { check(); data.get(t)!.delete(k); },
    async tx(tables, fn) {
      const writes: Array<[Table, string, unknown, boolean]> = [];
      const r = await fn({
        get: async (t, k) => {
          for (let i = writes.length - 1; i >= 0; i--) if (writes[i][0] === t && writes[i][1] === k) return (writes[i][3] ? undefined : clone(writes[i][2])) as never;
          return clone(data.get(t)!.get(k)) as never;
        },
        put: (t, k, v) => { if (!tables.includes(t)) throw new Error(`tx: ${t} not in this transaction`); writes.push([t, safeKey(k), clone(v), false]); },
        del: (t, k) => { writes.push([t, k, undefined, true]); },
      });
      check();
      for (const [t, k, v, d] of writes) d ? data.get(t)!.delete(k) : data.get(t)!.set(k, v);
      return r;
    },
    async clear() { for (const m of data.values()) m.clear(); },
    close() {},
  };
}

export function createIdbOwnerStore(ownerKey: string, idb: IDBFactory = globalThis.indexedDB): OwnerStore {
  let dbp: Promise<IDBDatabase> | null = null;
  const open = () =>
    (dbp ??= new Promise<IDBDatabase>((resolve, reject) => {
      const req = idb.open(dbName(ownerKey), 1);
      req.onupgradeneeded = () => { for (const t of TABLES) if (!req.result.objectStoreNames.contains(t)) req.result.createObjectStore(t); };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    }));
  const done = (tx: IDBTransaction) => new Promise<void>((res, rej) => {
    tx.oncomplete = () => res();
    tx.onerror = () => rej(tx.error);
    tx.onabort = () => rej(tx.error ?? new Error('aborted'));
  });
  const req = <T>(r: IDBRequest<T>) => new Promise<T>((res, rej) => { r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error); });

  return {
    ownerKey,
    async get(t, k) { const db = await open(); return req(db.transaction(t).objectStore(t).get(k)) as never; },
    async all(t) {
      const db = await open();
      const s = db.transaction(t).objectStore(t);
      const [keys, values] = await Promise.all([req(s.getAllKeys()), req(s.getAll())]);
      return keys.map((key, i) => ({ key: String(key), value: values[i] as never }));
    },
    async put(t, k, v) { const db = await open(); const tx = db.transaction(t, 'readwrite'); tx.objectStore(t).put(v, safeKey(k)); await done(tx); },
    async del(t, k) { const db = await open(); const tx = db.transaction(t, 'readwrite'); tx.objectStore(t).delete(k); await done(tx); },
    async tx(tables, fn) {
      // Reads first (inside fn, against a snapshot), then every write in one readwrite transaction.
      const db = await open();
      const writes: Array<[Table, string, unknown, boolean]> = [];
      const r = await fn({
        get: async (t, k) => {
          for (let i = writes.length - 1; i >= 0; i--) if (writes[i][0] === t && writes[i][1] === k) return (writes[i][3] ? undefined : writes[i][2]) as never;
          return req(db.transaction(t).objectStore(t).get(k)) as never;
        },
        put: (t, k, v) => { writes.push([t, safeKey(k), v, false]); },
        del: (t, k) => { writes.push([t, k, undefined, true]); },
      });
      if (!writes.length) return r;
      const tx = db.transaction(tables, 'readwrite');
      for (const [t, k, v, d] of writes) d ? tx.objectStore(t).delete(k) : tx.objectStore(t).put(v, k);
      await done(tx);
      return r;
    },
    async clear() {
      const db = await open();
      const tx = db.transaction([...TABLES], 'readwrite');
      for (const t of TABLES) tx.objectStore(t).clear();
      await done(tx);
    },
    close() { dbp?.then((d) => d.close()); dbp = null; },
  };
}

/** Deletes an owner's whole database (the last step of Delete my data). */
export function deleteOwnerDb(ownerKey: string, idb: IDBFactory = globalThis.indexedDB): Promise<void> {
  return new Promise((res, rej) => {
    const r = idb.deleteDatabase(dbName(ownerKey));
    r.onsuccess = () => res();
    r.onerror = () => rej(r.error);
    r.onblocked = () => res();
  });
}
