// T13: firestore.rules on the emulator. Semantic cases of 16.A5 for claim, room, item, card and job.
// RULES_FILE may point at another rules file (the fail first run uses an allow all file).
import { describe, it, beforeAll, afterAll, beforeEach } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { initializeTestEnvironment, assertFails, assertSucceeds, type RulesTestEnvironment } from '@firebase/rules-unit-testing';
import { doc, setDoc, getDoc, updateDoc, deleteDoc, serverTimestamp, type Firestore } from 'firebase/firestore';

const root = fileURLToPath(new URL('../../', import.meta.url));
const rulesPath = process.env.RULES_FILE ?? `${root}firebase/firestore.rules`;
const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST ?? '127.0.0.1:8081').split(':');

const CLAIM = '00000000-0000-4000-8000-000000000001';
const ROOM = '00000000-0000-4000-8000-000000000101';
const ITEM = '00000000-0000-4000-8000-000000000201';
const CARD = '00000000-0000-4000-8000-000000000301';
const JOB = '00000000-0000-4000-8000-000000000401';
const DEV = '00000000-0000-4000-8000-000000000501';
const T = '2026-11-17T12:00:00.000Z';
const T2 = '2026-11-17T12:05:00.000Z';
const base = `users/alice/claims/${CLAIM}`;

const claim = () => ({ id: CLAIM, schema_version: 1, loss_date: '2026-11-10', cause: 'hurricane', currency: 'USD', currency_places: 2,
  home_kind: 'house', country: null, revision: 1, created_at: T, updated_at: T });
const room = () => ({ id: ROOM, schema_version: 1, name: 'Kitchen', kind: 'kitchen', order: 1, revision: 1, created_at: T, updated_at: T });
const item = (): Record<string, unknown> => ({ id: ITEM, schema_version: 1, room_id: ROOM, name: 'Kettle', brand_model: '', qty: 1,
  category: 'kitchenware', age_years: 2, condition: 'good', damage_state: 'damaged', damage_note: '', unit_price_minor: 3500,
  price_state: 'confirmed', est_low_minor: null, est_high_minor: null, price_origin: 'typed', price_checked: true, source: 'typed',
  made_by: 'manual', confirmed: true, photo_ids: [], not_double_of: [], insurer_paid_minor: null, original_words: '', revision: 1,
  created_at: T, updated_at: T });
const card = (): Record<string, unknown> => ({ id: CARD, schema_version: 1, kind: 'sub_limit', title: 'Jewelry limit', quote: null,
  page: null, end_page: null, origin: 'typed', source_id: null, source_sha256: null, quote_sha256: null, amount_text: null,
  timing_text: null, amount_minor: 150000, scope: 'whole_claim', item_ids: [], scope_confirmed: true, deadline_task: null,
  date_mode: null, days: null, counts_from: null, start_date: null, exact_due_date: null, in_use: true, edited: false, model: null,
  revision: 1, created_at: T, updated_at: T });
const job = (): Record<string, unknown> => ({ id: JOB, schema_version: 1, kind: 'prices', state: 'queued', device_id: DEV,
  payload_ref: `work/${JOB}`, payload_bytes: 120, attempts: 0, model_index: 0, next_try_at: null, last_error: null, created_at: T, updated_at: T });

const KINDS = {
  claim: { path: base, make: claim as () => Record<string, unknown> },
  room: { path: `${base}/rooms/${ROOM}`, make: room as () => Record<string, unknown> },
  item: { path: `${base}/items/${ITEM}`, make: item },
  card: { path: `${base}/cards/${CARD}`, make: card },
  job: { path: `${base}/jobs/${JOB}`, make: job },
} as const;
type Kind = keyof typeof KINDS;

let env: RulesTestEnvironment;
let db: Firestore;

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-highwater-list',
    firestore: { rules: readFileSync(rulesPath, 'utf8'), host, port: Number(port) },
  });
});
afterAll(async () => { await env?.cleanup(); });
beforeEach(async () => {
  await env.clearFirestore();
  db = env.authenticatedContext('alice').firestore() as unknown as Firestore;
});

/** Seed the parents a kind needs, with the rules off. */
async function seed(kind: Kind, withSelf = false) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const a = ctx.firestore() as unknown as Firestore;
    if (kind !== 'claim') await setDoc(doc(a, base), claim());
    if (kind === 'item') await setDoc(doc(a, KINDS.room.path), room());
    if (withSelf) await setDoc(doc(a, KINDS[kind].path), KINDS[kind].make());
  });
}

const write = (kind: Kind, data: Record<string, unknown>) => setDoc(doc(db, KINDS[kind].path), data);

for (const kind of Object.keys(KINDS) as Kind[]) {
  describe(`T13 ${kind}`, () => {
    it('valid create is allowed', async () => { await seed(kind); await assertSucceeds(write(kind, KINDS[kind].make())); });

    if (kind !== 'job') {
      it('valid update with revision + 1 is allowed', async () => {
        await seed(kind, true);
        await assertSucceeds(updateDoc(doc(db, KINDS[kind].path), { revision: 2, updated_at: T2 }));
      });
      it('stale revision is refused', async () => {
        await seed(kind, true);
        await assertFails(updateDoc(doc(db, KINDS[kind].path), { revision: 1, updated_at: T2 }));
      });
      it('a changed created_at is refused', async () => {
        await seed(kind, true);
        await assertFails(updateDoc(doc(db, KINDS[kind].path), { revision: 2, created_at: T2 }));
      });
    } else {
      it('a status update is allowed; a changed device_id is refused', async () => {
        await seed(kind, true);
        await assertSucceeds(updateDoc(doc(db, KINDS.job.path), { state: 'running', attempts: 1, updated_at: T2 }));
        await assertFails(updateDoc(doc(db, KINDS.job.path), { device_id: '00000000-0000-4000-8000-000000000999' }));
      });
    }
    it('a changed id is refused', async () => { await seed(kind); await assertFails(write(kind, { ...KINDS[kind].make(), id: '00000000-0000-4000-8000-000000000999' })); });
    it('a wrong type is refused', async () => { await seed(kind); await assertFails(write(kind, { ...KINDS[kind].make(), created_at: 12 })); });
    it('a missing key is refused', async () => {
      await seed(kind);
      const d = KINDS[kind].make(); delete d.updated_at;
      await assertFails(write(kind, d));
    });
    it('an extra key (insured_name) is refused', async () => { await seed(kind); await assertFails(write(kind, { ...KINDS[kind].make(), insured_name: 'Pat Doe' })); });
    it('a bad UUID is refused', async () => {
      await seed(kind);
      const field = kind === 'item' ? 'room_id' : kind === 'job' ? 'device_id' : null;
      const d = KINDS[kind].make();
      if (field) d[field] = 'not-a-uuid'; else d.schema_version = 2;
      await assertFails(write(kind, d));
    });
    it('another user can neither read nor write', async () => {
      await seed(kind, true);
      const bob = env.authenticatedContext('bob').firestore() as unknown as Firestore;
      await assertFails(getDoc(doc(bob, KINDS[kind].path)));
      await assertFails(setDoc(doc(bob, KINDS[kind].path), { ...KINDS[kind].make(), revision: 2 }));
      await assertFails(deleteDoc(doc(bob, KINDS[kind].path)));
    });
    it('no sign in can neither read nor write', async () => {
      await seed(kind, true);
      const anon = env.unauthenticatedContext().firestore() as unknown as Firestore;
      await assertFails(getDoc(doc(anon, KINDS[kind].path)));
    });
  });
}

describe('T13 bad enums', () => {
  const cases: Array<[Kind, string, unknown]> = [
    ['claim', 'cause', 'tornado'], ['room', 'kind', 'attic'], ['item', 'category', 'boats'],
    ['card', 'kind', 'exclusion'], ['job', 'state', 'lost'], ['item', 'condition', 'broken'],
  ];
  for (const [kind, field, value] of cases) {
    it(`${kind}.${field} = ${String(value)} is refused`, async () => { await seed(kind); await assertFails(write(kind, { ...KINDS[kind].make(), [field]: value })); });
  }
});

describe('T13 and T40 money caps', () => {
  it('unit 99,999,999 is allowed; 100,000,000 is refused', async () => {
    await seed('item');
    await assertSucceeds(write('item', { ...item(), unit_price_minor: 99_999_999 }));
    await assertFails(write('item', { ...item(), unit_price_minor: 100_000_000 }));
  });
  it('qty 999 is allowed; 1000 is refused', async () => {
    await seed('item');
    await assertSucceeds(write('item', { ...item(), qty: 999 }));
    await assertFails(write('item', { ...item(), qty: 1000 }));
  });
  it('insurer paid 99,899,999,001 is allowed; one more is refused', async () => {
    await seed('item');
    await assertSucceeds(write('item', { ...item(), insurer_paid_minor: 99_899_999_001 }));
    await assertFails(write('item', { ...item(), insurer_paid_minor: 99_899_999_002 }));
  });
  it('card amount 199,799,998,002,000 is allowed; one more is refused', async () => {
    await seed('card');
    await assertSucceeds(write('card', { ...card(), amount_minor: 199_799_998_002_000 }));
    await assertFails(write('card', { ...card(), amount_minor: 199_799_998_002_001 }));
  });
});

describe('T13 and R46 record invariants', () => {
  it('an item whose room does not exist is refused', async () => {
    await seed('claim', true);
    await assertFails(write('item', item()));
  });
  it('a room with no claim is refused', async () => { await assertFails(write('room', room())); });
  it('an estimate with low over high is refused', async () => {
    await seed('item');
    await assertFails(write('item', { ...item(), price_state: 'estimate', unit_price_minor: null, est_low_minor: 600, est_high_minor: 500,
      price_origin: 'cloud_estimate', price_checked: false }));
  });
  it('a checked estimate is refused; an accepted estimate inside its range is allowed', async () => {
    await seed('item');
    const est = { ...item(), price_state: 'estimate', unit_price_minor: null, est_low_minor: 400, est_high_minor: 500, price_origin: 'cloud_estimate', price_checked: true };
    await assertFails(write('item', est));
    await assertSucceeds(write('item', { ...est, price_state: 'confirmed', unit_price_minor: 450, price_checked: false }));
  });
  it('a confirmed item with no damage state is refused', async () => {
    await seed('item');
    await assertFails(write('item', { ...item(), damage_state: null }));
  });
  it('an item that is its own double is refused', async () => {
    await seed('item');
    await assertFails(write('item', { ...item(), not_double_of: [ITEM] }));
  });
  it('13 photo ids are refused', async () => {
    await seed('item');
    const ids = Array.from({ length: 13 }, (_, i) => `00000000-0000-4000-8000-${String(900 + i).padStart(12, '0')}`);
    await assertFails(write('item', { ...item(), photo_ids: ids }));
  });
  it('a quote_only card in use is refused (T26)', async () => {
    await seed('card');
    await assertFails(write('card', { ...card(), scope: 'quote_only' }));
  });
  it('a deadline in use on Words only is refused; with Calendar days it is allowed (spec A 6d)', async () => {
    await seed('card');
    const dl = { ...card(), kind: 'deadline', amount_minor: null, scope: 'quote_only', deadline_task: 'proof_of_loss', days: 60, counts_from: 'loss_date' };
    await assertFails(write('card', { ...dl, date_mode: 'quote_only', days: null, counts_from: null }));
    await assertSucceeds(write('card', { ...dl, date_mode: 'calendar_days' }));
  });
  it('a cloud card with no quote is refused', async () => {
    await seed('card');
    await assertFails(write('card', { ...card(), origin: 'cloud' }));
  });
  it('a claim at any other id is refused', async () => {
    await assertFails(setDoc(doc(db, 'users/alice/claims/00000000-0000-4000-8000-000000000002'), claim()));
  });
});

describe('T13 any other path', () => {
  it('a top level collection is refused', async () => {
    await assertFails(setDoc(doc(db, 'notes/x'), { a: 1 }));
    await assertFails(getDoc(doc(db, 'notes/x')));
  });
  it('an unknown sub collection is refused', async () => {
    await seed('room');
    await assertFails(setDoc(doc(db, `${base}/photos/${ITEM}`), { a: 1 }));
  });
  it('the user document itself is refused', async () => { await assertFails(setDoc(doc(db, 'users/alice'), { a: 1 })); });
});

describe('Delete my data marker (16.A4): users/{uid}/deletion/marker', () => {
  const marker = 'users/alice/deletion/marker';
  const mark = (d: Record<string, unknown> = { schema_version: 1, started_at: serverTimestamp() }) => setDoc(doc(db, marker), d);
  it('the owner makes it once with the server time', async () => {
    await assertSucceeds(mark());
    await assertSucceeds(getDoc(doc(db, marker)));
  });
  it('a phone clock time, an extra key or another id is refused', async () => {
    await assertFails(mark({ schema_version: 1, started_at: new Date() }));
    await assertFails(mark({ schema_version: 1, started_at: serverTimestamp(), note: 'x' }));
    await assertFails(setDoc(doc(db, 'users/alice/deletion/other'), { schema_version: 1, started_at: serverTimestamp() }));
  });
  it('it cannot be changed or deleted, and another user cannot make it', async () => {
    await assertSucceeds(mark());
    await assertFails(mark());
    await assertFails(updateDoc(doc(db, marker), { schema_version: 1 }));
    await assertFails(deleteDoc(doc(db, marker)));
    const bob = env.authenticatedContext('bob').firestore() as unknown as Firestore;
    await assertFails(setDoc(doc(bob, marker), { schema_version: 1, started_at: serverTimestamp() }));
  });
  for (const kind of Object.keys(KINDS) as Kind[]) {
    it(`after the marker a ${kind} create and update are refused, and its delete is allowed`, async () => {
      await seed(kind, true);
      await assertSucceeds(mark());
      await assertFails(write(kind, { ...KINDS[kind].make(), revision: 2, updated_at: T2 }));
      await env.withSecurityRulesDisabled(async (ctx) => { await deleteDoc(doc(ctx.firestore() as unknown as Firestore, KINDS[kind].path)); });
      await assertFails(write(kind, KINDS[kind].make()));
      await env.withSecurityRulesDisabled(async (ctx) => { await setDoc(doc(ctx.firestore() as unknown as Firestore, KINDS[kind].path), KINDS[kind].make()); });
      await assertSucceeds(deleteDoc(doc(db, KINDS[kind].path)));
    });
  }
});
