// H0 (judge walk, 18 Nov): after the Walkthrough claim the sync chip sat at "43 waiting" with HTTP 403 on commit.
// The app's own repo, journal and Firestore remote, against the real rules on the emulator.
import { describe, it, expect, beforeAll, afterAll } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { initializeTestEnvironment, type RulesTestEnvironment } from '@firebase/rules-unit-testing';
import type { Firestore } from 'firebase/firestore';
import { createMemoryOwnerStore } from '../../web/src/data/ownerStore';
import { createRepo, walkthroughRecords } from '../../web/src/data/repo';
import { changes, replay } from '../../web/src/data/journal';
import { createFirestoreRemote } from '../../web/src/data/syncRemote';

const root = fileURLToPath(new URL('../../', import.meta.url));
const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST ?? '127.0.0.1:8081').split(':');
const walk = JSON.parse(readFileSync(`${root}shared/fixtures/walkthrough/claim.json`, 'utf8'));
let env: RulesTestEnvironment;

/** The same firebase copy the app code loads, signed in as `uid` with an emulator token. A path into one
 *  node_modules folder loaded a second copy once the root packages were installed too, and Firestore then refused the
 *  app's references: "Type does not match the expected instance. Did you pass a reference from a different Firestore
 *  SDK?". replay() keeps such a record pending, so the test failed with every record left waiting. */
async function appDb(uid: string): Promise<Firestore> {
  const { initializeApp } = await import('firebase/app');
  const fs = await import('firebase/firestore');
  const app = initializeApp({ projectId: 'demo-highwater-list', apiKey: 'x' }, `${uid}-${Date.now()}-${Math.random()}`);
  const db = fs.getFirestore(app) as Firestore;
  fs.connectFirestoreEmulator(db, host!, Number(port), { mockUserToken: { user_id: uid, sub: uid } });
  return db;
}

const leftOf = async (store: ReturnType<typeof createMemoryOwnerStore>) => (await changes(store)).map((c) => `${c.value.state} ${c.value.path}`);

beforeAll(async () => {
  env = await initializeTestEnvironment({ projectId: 'demo-highwater-list', firestore: { rules: readFileSync(`${root}firebase/firestore.rules`, 'utf8'), host: host!, port: Number(port) } });
});
afterAll(async () => { await env?.cleanup(); });

describe('the Walkthrough claim reaches the account', () => {
  it('every record of it syncs: nothing refused, nothing left waiting', async () => {
    await env.clearFirestore();
    const db = await appDb('walker');
    const store = createMemoryOwnerStore('local/walk');
    const repo = createRepo({ store });
    await repo.putRecords({ claim: walk.claim, rooms: walk.rooms, items: walk.items, cards: walk.cards ?? [] });
    const remote = createFirestoreRemote(db, () => 'walker');
    const res = await replay(store, remote, { canSync: () => true });
    const left = (await changes(store)).map((c) => `${c.value.state} ${c.value.path}`);
    expect({ denied: res.denied, conflicts: res.conflicts, left }).toEqual({ denied: 0, conflicts: 0, left: [] });
  });

  it('JUDGES.md order: Start my list syncs a claim, then the Walkthrough claim replaces it, and every record still syncs', async () => {
    await env.clearFirestore();
    const db = await appDb('judge');
    const store = createMemoryOwnerStore('local/judge');
    const repo = createRepo({ store });
    const remote = createFirestoreRemote(db, () => 'judge');
    // Step 2: "Start my list" with the setup defaults; it reaches the account.
    await repo.createClaim({ loss_date: '2026-11-15', cause: 'hurricane', currency: 'USD', currency_places: 2, home_kind: 'house' }, [['Living room', 'living_room'], ['Kitchen', 'kitchen']]);
    await replay(store, remote, { canSync: () => true });
    expect(await leftOf(store)).toEqual([]);
    // Step 3: More, Walkthrough claim (as account.ts loadWalkthrough).
    await repo.load();
    const snap = repo.snap();
    for (const r of snap.rooms) await repo.deleteRoom(r.id);
    await repo.putRecords(walkthroughRecords(walk, snap.claim, new Date().toISOString()));
    const res = await replay(store, remote, { canSync: () => true });
    expect({ denied: res.denied, conflicts: res.conflicts, left: await leftOf(store) }).toEqual({ denied: 0, conflicts: 0, left: [] });
  });

  it('one refused record holds only itself: the claim refused, its rooms and items still reach the account', async () => {
    await env.clearFirestore();
    const db = await appDb('split');
    const store = createMemoryOwnerStore('local/split');
    const repo = createRepo({ store });
    const remote = createFirestoreRemote(db, () => 'split');
    await repo.createClaim({ loss_date: '2026-11-15', cause: 'hurricane', currency: 'USD', currency_places: 2, home_kind: 'house' }, []);
    await replay(store, remote, { canSync: () => true });
    // The raw Walkthrough claim over a synced claim: revision 1 again, so the rules refuse it.
    await repo.putRecords({ claim: walk.claim, rooms: walk.rooms, items: walk.items, cards: [] });
    const res = await replay(store, remote, { canSync: () => true });
    expect(res.denied).toBe(1);
    expect(await leftOf(store)).toEqual([`rejected claims/${walk.claim.id}`]);
    expect(res.sent).toBe(walk.rooms.length + walk.items.length);
  });
});
