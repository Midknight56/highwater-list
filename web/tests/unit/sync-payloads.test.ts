// What the web sync sends to Firestore, one record of every kind plus the Walkthrough over a synced claim, saved as
// shared/fixtures/sync-payloads/web.json. tools/rules-test/sync-payloads.test.ts replays it through the Firestore
// emulator with firebase/firestore.rules. After a change to what the sync writes: run this test with
// UPDATE_SYNC_PAYLOADS=1, then npm run test:rules, then commit the file.
import { describe, it, expect } from 'vitest';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname } from 'node:path';
import { Timestamp, serverTimestamp, increment, doc, setDoc, updateDoc, deleteDoc } from 'firebase/firestore';
import { createMemoryOwnerStore } from '../../src/data/ownerStore';
import { createRepo, blankCard, walkthroughRecords } from '../../src/data/repo';
import { replay } from '../../src/data/journal';
import { createMemoryRemote } from '../../src/data/syncRemote';
import { storedCard } from '../../src/logic/ruleCard';
import { jobDoc } from '../../src/data/jobDoc';
import { syncPayloadsFile, type FirestoreFns, type SyncOp } from '../../kit/testing';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const saved = `${root}shared/fixtures/sync-payloads/web.json`;
const walk = JSON.parse(readFileSync(`${root}shared/fixtures/walkthrough/claim.json`, 'utf8'));
const fs = { doc, setDoc, updateDoc, deleteDoc, Timestamp, serverTimestamp, increment } as unknown as FirestoreFns;
const UID = 'uid-test';

describe('sync payloads (web)', () => {
  it('the saved file is what the web sync writes now', async () => {
    let tick = 0;
    const now = () => new Date(Date.UTC(2026, 10, 17, 20, 0, 0, ++tick)).toISOString();
    const store = createMemoryOwnerStore('local/payloads');
    const repo = createRepo({ store, now });
    const memory = createMemoryRemote();
    const writes: { kind: string; path: string; op: SyncOp; data?: unknown }[] = [];
    const kindOf = (p: string) => ({ rooms: 'room', items: 'item', cards: 'card', jobs: 'job' } as Record<string, string>)[p.split('/')[2] ?? ''] ?? 'claim';
    // What syncRemote.apply hands to tx.set (or tx.delete) for each record, in replay order.
    const remote = { ...memory, async apply(p: string, base: string | null, after: Record<string, unknown> | null, h: string | null) {
      const out = await memory.apply(p, base, after, h);
      if (out === 'ok') writes.push({ kind: kindOf(p), path: `users/${UID}/${p}`, op: after ? 'set' : 'delete', ...(after ? { data: after } : {}) });
      return out;
    } };
    const sync = async () => expect(await replay(store, remote, { canSync: () => true })).toMatchObject({ denied: 0, conflicts: 0 });

    await repo.createClaim({ loss_date: '2026-11-17', cause: 'flood', currency: 'USD', currency_places: 2, home_kind: 'house' }, [['Kitchen', 'kitchen']]);
    const room = repo.snap().rooms[0]!;
    // As S07Item saves a new item: the form refuses a confirmed item with no damage state (item.state_error).
    await repo.addItem({ room_id: room.id, name: 'Leather sofa', damage_state: 'damaged', made_by: 'manual', source: 'typed', confirmed: true });
    const card = blankCard(now(), crypto.randomUUID(), 'sub_limit');
    await repo.putCard(storedCard({ ...card, title: 'Jewelry', scope: 'whole_claim' }, { inUse: true, amountMinor: 150000, days: null }));
    const created = Date.UTC(2026, 10, 17, 20, 30);
    const device = crypto.randomUUID(); // as core.ts makes prefs.device_id
    await repo.putJob(jobDoc({ id: 'j', kind: 'booklet', feature: 'F4_booklet', status: 'waiting_quota', attempts: 1, modelIndex: 0, quotaHits: 1, nextTryAt: created + 60_000, claimedBy: null, claimUntil: null, deviceId: device, payload: null, payloadRef: 'work/w', bytes: 2048, lastError: 'rate_limited', result: null, createdAt: created, updatedAt: created }, crypto.randomUUID(), undefined, device, now()));
    await sync();
    expect(new Set(writes.map((w) => w.kind))).toEqual(new Set(['claim', 'room', 'item', 'card', 'job']));

    // The Walkthrough over the synced claim, as account.ts loadWalkthrough: rooms go, the claim is updated.
    await repo.load();
    const snap = repo.snap();
    for (const r of snap.rooms) await repo.deleteRoom(r.id);
    await repo.putRecords(walkthroughRecords(walk, snap.claim, now()));
    await sync();
    expect(writes.filter((w) => w.kind === 'claim').length).toBe(2);

    const text = syncPayloadsFile('highwater-list', 'web', writes, UID, fs);
    if (process.env.UPDATE_SYNC_PAYLOADS === '1') {
      mkdirSync(dirname(saved), { recursive: true });
      writeFileSync(saved, text);
    }
    expect(existsSync(saved), `${saved} does not exist. Run this test once with UPDATE_SYNC_PAYLOADS=1.`).toBe(true);
    expect(readFileSync(saved, 'utf8').replace(/\r\n/g, '\n'), 'run this test with UPDATE_SYNC_PAYLOADS=1, then npm run test:rules, and commit').toBe(text);
  });
});
