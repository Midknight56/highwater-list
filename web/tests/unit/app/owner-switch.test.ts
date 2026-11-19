/// <reference types="node" />
// Spec C R26 and R43, web half (Android: OwnerSwitchTest, RemoteDeleteTest). The web keeps one store per owner
// (accounts/<uid>). When a different Firebase user arrives on a device whose list belongs to an account (owner B after
// owner A, or a new anonymous user after the account was deleted elsewhere), adoptAccount opens the new owner's store:
// nothing of the old account (records, private pages, waiting writes) is copied into it, so none of it is seen or goes
// up under the new user. Only a list made before any sign in (owner local/<install>) moves into the first account.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop } from './boot';
import { waitingCount } from '../../../src/data/journal';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

const page = { schema_version: 1 as const, insured_name: 'Dana Whitfield', address: '14 Harbour Road', policy_number: 'HP-4471-22', claim_number: 'CL-9081', contents_limit_minor: 5000000, deductible_minor: 100000, period_start: null, period_end: null, updated_at: '2026-11-18T00:00:00.000Z' };

async function ownedByA() {
  // Fake mode signs in at start: the walkthrough list belongs to account A (accounts/fake-user).
  core = await boot('&seed=walkthrough');
  await core.signIn();
  expect(core.app.store.ownerKey).toBe('accounts/fake-user');
  expect(core.app.state.snap.items.length, 'A has the list').toBeGreaterThan(1);
  await core.savePersonal(page as never);
  const item = core.app.state.snap.items[0]!;
  await core.app.repo.updateItem(item.id, { name: 'Old phone edit' });
  expect(await waitingCount(core.app.store)).toBeGreaterThan(0);
  // The memory remote of fake mode has one tree for every user; the real one keeps users/<uid>/... apart, so a new
  // user's own tree is empty.
  core.app.remote.tree = async () => null;
  return core.app.store;
}

async function seesNoneOfA() {
  const s = core.app.store;
  expect(core.app.state.snap.claim).toBeNull();
  expect(core.app.state.snap.items).toEqual([]);
  expect(await s.all('records')).toEqual([]);
  expect(await waitingCount(s), 'no waiting write of the old account').toBe(0);
  expect(await s.get('private', 'personal'), 'no private page of the old account').toBeUndefined();
  expect(core.app.state.personal).toBeNull();
}

describe('a different user on the same device', () => {
  it('R26 owner B after owner A sees no private A data and no waiting A writes', async () => {
    const a = await ownedByA();
    await core.adoptAccount('uid-b');
    expect(core.app.store.ownerKey).toBe('accounts/uid-b');
    await seesNoneOfA();
    expect(await waitingCount(a), 'A keeps its own waiting writes').toBeGreaterThan(0);
  });

  it('R43 a new anonymous user after the account was deleted elsewhere gets none of the old waiting data', async () => {
    await ownedByA();
    // The next start: the deleted account's sign in is gone and Firebase gives a new anonymous user, as signInOnce does.
    await core.adoptAccount('uid-new-anon');
    expect(core.app.store.ownerKey).toBe('accounts/uid-new-anon');
    await seesNoneOfA();
  });
});
