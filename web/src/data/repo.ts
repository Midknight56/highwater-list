// The repository every screen uses. Records live in the owner store; each write goes through the journal.
import type { OwnerStore } from './ownerStore';
import { writeWithChange } from './journal';

export const CLAIM_ID = '00000000-0000-4000-8000-000000000001';

export type Cause = 'hurricane' | 'flood' | 'wind' | 'fire' | 'other';
export type HomeKind = 'house' | 'apartment' | 'other';
export type PriceState = 'none' | 'estimate' | 'confirmed';
export type PriceOrigin = 'none' | 'typed' | 'device_estimate' | 'cloud_estimate';
export type Source = 'device' | 'cloud' | 'builtin' | 'typed';

export interface Claim {
  id: string; schema_version: 1; loss_date: string; cause: Cause; currency: string; currency_places: number;
  home_kind: HomeKind; country: string | null; revision: number; created_at: string; updated_at: string;
}
export interface Room { id: string; schema_version: 1; name: string; kind: string; order: number; revision: number; created_at: string; updated_at: string }
export interface Item {
  id: string; schema_version: 1; room_id: string; name: string; brand_model: string; qty: number; category: string;
  age_years: number | null; condition: 'new' | 'good' | 'worn' | null; damage_state: 'destroyed' | 'damaged' | 'missing' | null;
  damage_note: string; unit_price_minor: number | null; price_state: PriceState; est_low_minor: number | null;
  est_high_minor: number | null; price_origin: PriceOrigin; price_checked: boolean; source: Source;
  made_by: 'photo' | 'line' | 'prompt' | 'manual' | 'walkthrough'; confirmed: boolean; photo_ids: string[];
  not_double_of: string[]; insurer_paid_minor: number | null; original_words: string; revision: number;
  created_at: string; updated_at: string;
}
export interface Card {
  id: string; schema_version: 1; kind: 'sub_limit' | 'deadline' | 'deductible' | 'valuation' | 'duty'; title: string;
  quote: string | null; page: number | null; end_page: number | null; origin: 'cloud' | 'typed'; source_id: string | null;
  source_sha256: string | null; quote_sha256: string | null; amount_text: string | null; timing_text: string | null;
  amount_minor: number | null; scope: 'quote_only' | 'selected_items' | 'whole_claim'; item_ids: string[];
  scope_confirmed: boolean; deadline_task: 'proof_of_loss' | 'inventory' | 'repair' | 'other' | null;
  date_mode: 'calendar_days' | 'exact_date' | 'quote_only' | null; days: number | null;
  counts_from: 'loss_date' | 'insurer_request' | 'payment' | 'other' | null; start_date: string | null;
  exact_due_date: string | null; in_use: boolean; edited: boolean; model: string | null; revision: number;
  created_at: string; updated_at: string;
}
export interface JobDoc {
  id: string; schema_version: 1; kind: 'booklet' | 'prices' | 'photo_read';
  state: 'queued' | 'running' | 'waiting_quota' | 'paused' | 'done' | 'failed' | 'cancelled'; device_id: string;
  payload_ref: string; payload_bytes: number; attempts: number; model_index: number; next_try_at: string | null;
  last_error: 'offline' | 'http_429' | 'http_503' | 'http_401' | 'http_403' | 'http_413' | 'check_failed' | 'unknown' | null;
  created_at: string; updated_at: string;
}

export interface Snapshot { claim: Claim | null; rooms: Room[]; items: Item[]; cards: Card[]; jobs: JobDoc[] }

export const DEFAULT_ROOMS: Array<[string, string]> = [
  ['Living room', 'living_room'], ['Kitchen', 'kitchen'], ['Bedroom', 'bedroom'],
  ['Bathroom', 'bathroom'], ['Garage', 'garage'], ['Other', 'other'],
];

export function blankItem(roomId: string, now: string, id: string): Item {
  return {
    id, schema_version: 1, room_id: roomId, name: '', brand_model: '', qty: 1, category: 'other', age_years: null,
    condition: null, damage_state: null, damage_note: '', unit_price_minor: null, price_state: 'none', est_low_minor: null,
    est_high_minor: null, price_origin: 'none', price_checked: false, source: 'typed', made_by: 'manual', confirmed: true,
    photo_ids: [], not_double_of: [], insurer_paid_minor: null, original_words: '', revision: 1, created_at: now, updated_at: now,
  };
}

export function blankCard(now: string, id: string, kind: Card['kind']): Card {
  return {
    id, schema_version: 1, kind, title: '', quote: null, page: null, end_page: null, origin: 'typed', source_id: null,
    source_sha256: null, quote_sha256: null, amount_text: null, timing_text: null, amount_minor: null, scope: 'quote_only',
    item_ids: [], scope_confirmed: false, deadline_task: null, date_mode: null, days: null, counts_from: null, start_date: null,
    exact_due_date: null, in_use: false, edited: false, model: null, revision: 1, created_at: now, updated_at: now,
  };
}

type Kind = 'rooms' | 'items' | 'cards' | 'jobs';

export interface Repo {
  load(): Promise<void>;
  snap(): Snapshot;
  subscribe(cb: (s: Snapshot) => void): () => void;
  createClaim(f: Pick<Claim, 'loss_date' | 'cause' | 'currency' | 'currency_places' | 'home_kind'>, rooms?: Array<[string, string]>): Promise<Claim>;
  updateClaim(patch: Partial<Claim>): Promise<void>;
  addRoom(name: string, kind: string): Promise<Room>;
  updateRoom(id: string, patch: Partial<Room>): Promise<void>;
  deleteRoom(id: string): Promise<'ok' | { has: number }>;
  /** Move a room one place up (-1) or down (+1); nothing at the ends (spec A 16.A9, as iPhone moveRoom). */
  moveRoom(id: string, step: -1 | 1): Promise<void>;
  addItem(fields: Partial<Item> & { room_id: string }): Promise<Item>;
  updateItem(id: string, patch: Partial<Item>): Promise<void>;
  deleteItem(id: string): Promise<void>;
  putCard(card: Card): Promise<void>;
  deleteCard(id: string): Promise<void>;
  putJob(job: JobDoc): Promise<void>;
  /** Puts whole records as they are (the walkthrough claim, a pulled account list). */
  putRecords(r: { claim: Claim; rooms: Room[]; items: Item[]; cards?: Card[] }): Promise<void>;
}

/** Start my list ran while a claim is saved. Nothing was written: a second claim at revision 1 would be refused by the
 *  rules for good (stepped) and would bring six more rooms. */
export class ClaimExistsError extends Error {
  constructor() { super('a claim is already saved'); this.name = 'ClaimExistsError'; }
}

/** The saved list could not be read. Nothing was written; start up shows err.load (src/app/startMessage.ts). */
export class LoadError extends Error {
  constructor(readonly cause: unknown) { super('the saved list could not be read'); this.name = 'LoadError'; }
}

export function createRepo(o: { store: OwnerStore; now?: () => string; newId?: () => string; onWrite?: () => void }): Repo {
  const now = o.now ?? (() => new Date().toISOString());
  const newId = o.newId ?? (() => crypto.randomUUID());
  let s: Snapshot = { claim: null, rooms: [], items: [], cards: [], jobs: [] };
  const subs = new Set<(s: Snapshot) => void>();
  const emit = () => { subs.forEach((cb) => cb(s)); o.onWrite?.(); };
  const base = () => `claims/${CLAIM_ID}`;
  const path = (kind: Kind, id: string) => `${base()}/${kind}/${id}`;

  async function write(p: string, after: Record<string, unknown> | null) {
    await writeWithChange(o.store, p, after, newId);
  }
  function setLocal<K extends Kind>(kind: K, rec: Snapshot[K][number] | null, id: string) {
    const list = (s[kind] as Array<{ id: string }>).filter((r) => r.id !== id);
    if (rec) list.push(rec as { id: string });
    s = { ...s, [kind]: list };
  }
  const bump = <T extends { revision: number; updated_at: string }>(r: T, patch: Partial<T>): T => ({ ...r, ...patch, revision: r.revision + 1, updated_at: now() });

  return {
    async load() {
      const next: Snapshot = { claim: null, rooms: [], items: [], cards: [], jobs: [] };
      let all: Array<{ key: string; value: Record<string, unknown> }>;
      try { all = await o.store.all<Record<string, unknown>>('records'); } catch (e) { throw new LoadError(e); }
      for (const { key, value } of all) {
        const parts = key.split('/');
        if (parts.length === 2) next.claim = value as unknown as Claim;
        else (next[parts[2] as Kind] as unknown[]).push(value);
      }
      next.rooms.sort((a, b) => a.order - b.order);
      s = next;
      emit();
    },
    snap: () => s,
    subscribe(cb) { subs.add(cb); return () => subs.delete(cb); },
    async createClaim(f, rooms = DEFAULT_ROOMS) {
      const t = now();
      const claim: Claim = { id: CLAIM_ID, schema_version: 1, ...f, country: null, revision: 1, created_at: t, updated_at: t };
      await writeWithChange(o.store, base(), claim as never, newId, { ifAbsent: () => new ClaimExistsError() });
      s = { ...s, claim };
      for (const [i, [name, kind]] of rooms.entries()) {
        const room: Room = { id: newId(), schema_version: 1, name, kind, order: i, revision: 1, created_at: t, updated_at: t };
        await write(path('rooms', room.id), room as never);
        setLocal('rooms', room, room.id);
      }
      emit();
      return claim;
    },
    async updateClaim(patch) {
      if (!s.claim) return;
      const next = bump(s.claim, patch);
      await write(base(), next as never);
      s = { ...s, claim: next };
      emit();
    },
    async addRoom(name, kind) {
      const t = now();
      const order = s.rooms.reduce((m, r) => Math.max(m, r.order + 1), 0);
      const room: Room = { id: newId(), schema_version: 1, name: name.trim().slice(0, 40), kind, order: Math.min(order, 999), revision: 1, created_at: t, updated_at: t };
      await write(path('rooms', room.id), room as never);
      setLocal('rooms', room, room.id);
      s = { ...s, rooms: [...s.rooms].sort((a, b) => a.order - b.order) };
      emit();
      return room;
    },
    async updateRoom(id, patch) {
      const r = s.rooms.find((x) => x.id === id);
      if (!r) return;
      const next = bump(r, patch);
      await write(path('rooms', id), next as never);
      setLocal('rooms', next, id);
      s = { ...s, rooms: [...s.rooms].sort((a, b) => a.order - b.order) };
      emit();
    },
    async moveRoom(id, step) {
      const list = [...s.rooms];
      const i = list.findIndex((r) => r.id === id);
      const j = i + step;
      if (i < 0 || j < 0 || j >= list.length) return;
      [list[i], list[j]] = [list[j]!, list[i]!];
      for (const [n, r] of list.entries()) {
        if (r.order === n) continue;
        const next = bump(r, { order: n });
        await write(path('rooms', r.id), next as never);
        setLocal('rooms', next, r.id);
      }
      s = { ...s, rooms: [...s.rooms].sort((a, b) => a.order - b.order) };
      emit();
    },
    async deleteRoom(id) {
      const has = s.items.filter((i) => i.room_id === id).length;
      if (has) return { has };
      await write(path('rooms', id), null);
      setLocal('rooms', null, id);
      emit();
      return 'ok';
    },
    async addItem(fields) {
      const t = now();
      const item: Item = { ...blankItem(fields.room_id, t, newId()), ...fields, revision: 1, created_at: t, updated_at: t };
      await write(path('items', item.id), item as never);
      setLocal('items', item, item.id);
      emit();
      return item;
    },
    async updateItem(id, patch) {
      const r = s.items.find((x) => x.id === id);
      if (!r) return;
      const next = bump(r, patch);
      await write(path('items', id), next as never);
      setLocal('items', next, id);
      emit();
    },
    async deleteItem(id) {
      await write(path('items', id), null);
      setLocal('items', null, id);
      emit();
    },
    async putCard(card) {
      const prev = s.cards.find((c) => c.id === card.id);
      const next = prev ? { ...card, revision: prev.revision + 1, created_at: prev.created_at, updated_at: now() } : card;
      await write(path('cards', card.id), next as never);
      setLocal('cards', next, card.id);
      emit();
    },
    async deleteCard(id) {
      await write(path('cards', id), null);
      setLocal('cards', null, id);
      emit();
    },
    async putJob(job) {
      await write(path('jobs', job.id), job as never);
      setLocal('jobs', job, job.id);
      emit();
    },
    async putRecords(r) {
      await write(base(), r.claim as never);
      s = { ...s, claim: r.claim };
      for (const room of r.rooms) { await write(path('rooms', room.id), room as never); setLocal('rooms', room, room.id); }
      for (const it of r.items) { await write(path('items', it.id), it as never); setLocal('items', it, it.id); }
      for (const c of r.cards ?? []) { await write(path('cards', c.id), c as never); setLocal('cards', c, c.id); }
      s = { ...s, rooms: [...s.rooms].sort((a, b) => a.order - b.order) };
      emit();
    },
  };
}

/** The Walkthrough claim's records, as loadWalkthrough puts them. Over a claim already on this device (JUDGES.md
 *  step 2, "Start my list", then step 3) the claim is written as an update of that claim: same created_at, revision
 *  one up, as the rules want of every update. Written as a new claim, the account refused it (judge walk H0). */
export function walkthroughRecords(w: { claim: Claim; rooms: Room[]; items: Item[]; cards?: Card[] }, existing: Claim | null, now: string) {
  const claim = existing && existing.id === w.claim.id
    ? { ...w.claim, created_at: existing.created_at, revision: existing.revision + 1, updated_at: now }
    : w.claim;
  return { claim, rooms: w.rooms, items: w.items, cards: w.cards ?? [] };
}
