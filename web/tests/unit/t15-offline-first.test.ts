// T15 offline first run (and R27 conflicts): the journal makes exactly one cloud copy, even after a kill.
import { describe, it, expect } from 'vitest';
import { createMemoryOwnerStore } from '../../src/data/ownerStore';
import { createRepo } from '../../src/data/repo';
import { replay, waitingCount, takeCloud, changes } from '../../src/data/journal';
import { createMemoryRemote } from '../../src/data/syncRemote';

const claimFields = { loss_date: '2026-11-10', cause: 'hurricane' as const, currency: 'USD', currency_places: 2, home_kind: 'house' as const };

describe('T15 offline first run', () => {
  it('1 claim, 2 rooms, 5 rows reach the cloud once; a kill after commit doubles nothing', async () => {
    const store = createMemoryOwnerStore('local/x');
    const repo = createRepo({ store });
    const remote = createMemoryRemote();
    remote.setOnline(false);
    await repo.createClaim(claimFields, [['Kitchen', 'kitchen'], ['Bedroom', 'bedroom']]);
    const [k, b] = repo.snap().rooms;
    for (const n of ['Kettle', 'Toaster', 'Plate']) await repo.addItem({ room_id: k.id, name: n });
    for (const n of ['Lamp', 'Bed']) await repo.addItem({ room_id: b.id, name: n });
    const off = await replay(store, remote, { canSync: () => true });
    expect(off.offline).toBe(true);
    expect(await waitingCount(store)).toBe(8);

    remote.setOnline(true);
    remote.crashAfterCommit(); // the first write commits, then the app dies before the journal row is cleared
    await expect(replay(store, remote, { canSync: () => true })).resolves.toMatchObject({ offline: true });
    const again = await replay(store, remote, { canSync: () => true });
    expect(again).toMatchObject({ conflicts: 0, denied: 0, offline: false });
    expect(again.same).toBe(1);

    const kinds = [...remote.docs.keys()].map((p) => p.split('/')[2] ?? 'claim');
    expect(kinds.filter((x) => x === 'claim')).toHaveLength(1);
    expect(kinds.filter((x) => x === 'rooms')).toHaveLength(2);
    expect(kinds.filter((x) => x === 'items')).toHaveLength(5);
    expect(await waitingCount(store)).toBe(0);
  });

  it('sync off sends nothing (R06)', async () => {
    const store = createMemoryOwnerStore('local/y');
    const repo = createRepo({ store });
    const remote = createMemoryRemote();
    await repo.createClaim(claimFields);
    const r = await replay(store, remote, { canSync: () => false });
    expect(r.sent).toBe(0);
    expect(remote.docs.size).toBe(0);
  });

  it('R27: an item changed on two devices keeps both; nothing is overwritten silently', async () => {
    const store = createMemoryOwnerStore('local/z');
    const repo = createRepo({ store });
    const remote = createMemoryRemote();
    await repo.createClaim(claimFields, [['Kitchen', 'kitchen']]);
    const it1 = await repo.addItem({ room_id: repo.snap().rooms[0].id, name: 'Kettle' });
    await replay(store, remote, { canSync: () => true });
    const p = `claims/00000000-0000-4000-8000-000000000001/items/${it1.id}`;
    remote.docs.set(p, { ...remote.docs.get(p)!, name: 'Kettle (other phone)', revision: 2 });
    await repo.updateItem(it1.id, { name: 'Kettle (this phone)' });
    const r = await replay(store, remote, { canSync: () => true });
    expect(r.conflicts).toBe(1);
    expect(remote.docs.get(p)!.name).toBe('Kettle (other phone)');
    expect(repo.snap().items[0].name).toBe('Kettle (this phone)');
    const [c] = await changes(store);
    await takeCloud(store, c.key, remote);
    await repo.load();
    expect(repo.snap().items[0].name).toBe('Kettle (other phone)');
    expect(await waitingCount(store)).toBe(0);
  });

  it('a failed disk write is not saved (R30)', async () => {
    let full = false;
    const store = createMemoryOwnerStore('local/w', { failWrites: () => full });
    const repo = createRepo({ store });
    await repo.createClaim(claimFields, [['Kitchen', 'kitchen']]);
    full = true;
    await expect(repo.addItem({ room_id: repo.snap().rooms[0].id, name: 'Kettle' })).rejects.toThrow();
    expect(repo.snap().items).toHaveLength(0);
    expect(await waitingCount(store)).toBe(2);
  });
});
