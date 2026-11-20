// Setup runs once per list. On 20 Nov the judges preview showed Setup again while a claim was saved: Start my list made
// a second claim at revision 1 and six more rooms, and Firestore refused the second claim for good (rules stepped()).
import { describe, it, expect } from 'vitest';
import { createMemoryOwnerStore } from '../../src/data/ownerStore';
import { createRepo, ClaimExistsError } from '../../src/data/repo';
import { changes, replay } from '../../src/data/journal';
import { createMemoryRemote } from '../../src/data/syncRemote';
import { routeFor } from '../../src/app/route';

const fields = { loss_date: '2026-11-10', cause: 'hurricane' as const, currency: 'USD', currency_places: 2, home_kind: 'house' as const };

describe('a claim is made once', () => {
  it('a second Start my list on a saved claim is refused and adds no rooms', async () => {
    const store = createMemoryOwnerStore('accounts/u1');
    const repo = createRepo({ store });
    await repo.createClaim(fields);
    const first = repo.snap().claim;
    await expect(repo.createClaim(fields)).rejects.toBeInstanceOf(ClaimExistsError);
    expect(repo.snap().rooms).toHaveLength(6);
    expect(repo.snap().claim).toEqual(first);
    expect((await changes(store)).filter((c) => c.value.path.split('/').length === 2)).toHaveLength(1);
  });

  it('a fresh repo over a store that holds a claim refuses too (the screen lost the claim, the store did not)', async () => {
    const store = createMemoryOwnerStore('accounts/u1');
    await createRepo({ store }).createClaim(fields);
    const other = createRepo({ store }); // never loaded: its snapshot has no claim
    await expect(other.createClaim(fields)).rejects.toBeInstanceOf(ClaimExistsError);
    expect((await store.all('records')).filter((r) => r.key.includes('/rooms/'))).toHaveLength(6);
  });

  it('with the refusal in place, nothing reaches the cloud as a refused claim', async () => {
    const store = createMemoryOwnerStore('accounts/u1');
    const repo = createRepo({ store });
    const remote = createMemoryRemote();
    await repo.createClaim(fields);
    await replay(store, remote, { canSync: () => true });
    await repo.createClaim(fields).catch(() => undefined);
    expect(await replay(store, remote, { canSync: () => true })).toMatchObject({ denied: 0, conflicts: 0 });
  });
});

describe('the route a saved claim allows', () => {
  it('Setup and the tour go to the list when a claim is saved', () => {
    expect(routeFor({ hasClaim: true, tourDone: true, route: 'setup' })).toBe('list');
    expect(routeFor({ hasClaim: true, tourDone: true, route: 'tour' })).toBe('list');
    expect(routeFor({ hasClaim: true, tourDone: false, route: 'tour' })).toBe('list');
  });
  it('with no claim the app still starts at the tour, then Setup', () => {
    expect(routeFor({ hasClaim: false, tourDone: false, route: 'list' })).toBe('tour');
    expect(routeFor({ hasClaim: false, tourDone: true, route: 'more' })).toBe('setup');
    expect(routeFor({ hasClaim: false, tourDone: true, route: 'setup' })).toBeNull();
    expect(routeFor({ hasClaim: false, tourDone: false, route: 'about' })).toBeNull();
  });
  it('a saved claim leaves every other screen where it is', () => {
    for (const r of ['list', 'more', 'about', 'room', 'ledger']) expect(routeFor({ hasClaim: true, tourDone: true, route: r })).toBeNull();
  });
});
