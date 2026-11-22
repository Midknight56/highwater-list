// Account lifecycle (16.A4): Link Google, a sign in that already has a list, sign out, and deleting the data.
import { deleteDeviceData } from '../../kit/deviceData';
import { app, set, adoptAccount, refreshWaiting, claimPath, savePrefs, signIn, kvOf } from './core';
import { act } from './act';
import { deleteOwnerDb, TABLES } from '../data/ownerStore';
import { waitingCount } from '../data/journal';
import { walkthroughRecords } from '../data/repo';
import walkthrough from '@shared/fixtures/walkthrough/claim.json';

export type LinkResult = { kind: 'linked' } | { kind: 'collision'; credential: unknown; theirs: { items: number; saved: string | null } } | { kind: 'blocked' } | { kind: 'cancelled' } | { kind: 'failed' };

export async function linkGoogle(): Promise<LinkResult> {
  app.telemetry.log('link_start', { provider: 'google' });
  // Test mode: link=collision answers as a Google account that already has a list of 3 items would.
  if (app.state.fake && new URLSearchParams(location.search).get('link') === 'collision') return { kind: 'collision', credential: null, theirs: { items: 3, saved: walkthrough.claim.updated_at } };
  if (app.state.fake) { set({ account: 'google' }); app.telemetry.log('link_end', { provider: 'google', ok: '1', choice: 'this' }); return { kind: 'linked' }; }
  if (!app.fb) return linkFailed();
  if (app.state.account === 'none') await signIn();
  const r = await app.fb.kit.linkGoogle();
  if (r.linked) { set({ account: 'google' }); app.telemetry.log('link_end', { provider: 'google', ok: '1', choice: 'this' }); return { kind: 'linked' }; }
  // The browser refused or shut the Google window at once (a pop-up blocker, 20 Nov): the person has to allow pop-ups.
  if (r.reason === 'blocked') { app.telemetry.log('link_end', { provider: 'google', ok: '0', reason: 'blocked' }); return { kind: 'blocked' }; }
  if (r.reason === 'cancelled') { app.telemetry.log('link_end', { provider: 'google', ok: '0', reason: 'cancelled' }); return { kind: 'cancelled' }; }
  if (r.reason === 'in_use' && r.credential) {
    // Look at the other account in a separate auth context, so this one stays signed in.
    const { initializeApp, deleteApp } = await import('firebase/app');
    const { getAuth, signInWithCredential } = await import('firebase/auth');
    const { getFirestore, collection, getDocs, doc, getDoc } = await import('firebase/firestore');
    const side = initializeApp(app.fb.kit.app.options, `inspect-${Date.now()}`);
    try {
      const u = await signInWithCredential(getAuth(side), r.credential as never);
      const db = getFirestore(side);
      const claim = await getDoc(doc(db, `users/${u.user.uid}/${claimPath}`));
      const items = claim.exists() ? (await getDocs(collection(db, `users/${u.user.uid}/${claimPath}/items`))).size : 0;
      return { kind: 'collision', credential: r.credential, theirs: { items, saved: claim.exists() ? savedAt(claim.data().updated_at) : null } };
    } catch {
      return linkFailed();
    } finally {
      await deleteApp(side).catch(() => undefined);
    }
  }
  return linkFailed();
}

/** updated_at as ISO text: the app writes text; a Firestore time (toDate) is read as its ISO text too. */
function savedAt(v: unknown): string | null {
  if (typeof v === 'string') return v || null;
  const d = (v as { toDate?: () => Date } | null)?.toDate?.();
  return d ? d.toISOString() : null;
}

// The reason is blocked, cancelled or failed only; the auth code goes to the console (kit linkGoogle), never to the log.
function linkFailed(): LinkResult {
  app.telemetry.log('link_end', { provider: 'google', ok: '0', reason: 'failed' });
  return { kind: 'failed' };
}

/** The line S19 shows under Link Google: allow pop-ups, the sign in did not finish, or did not work. Null when there is nothing to say. */
export function linkLineKey(r: LinkResult | null): 'more.link_blocked' | 'more.link_cancelled' | 'more.link_failed' | null {
  if (r?.kind === 'blocked') return 'more.link_blocked';
  if (r?.kind === 'cancelled') return 'more.link_cancelled';
  if (r?.kind === 'failed') return 'more.link_failed';
  return null;
}

/** "Use account list": switch to the other sign in. The list on this device stays as a local archive. */
export async function useAccountList(credential: unknown) {
  if (!app.fb) return;
  const { signInWithCredential } = await import('firebase/auth');
  const u = await signInWithCredential(app.fb.kit.auth, credential as never);
  await adoptAccount(u.user.uid, { copyLocal: false });
  set({ account: 'google' });
  app.telemetry.log('link_end', { provider: 'google', ok: '1', choice: 'account' });
}

export async function pendingCount() { return waitingCount(app.store); }

export async function signOut() {
  app.telemetry.log('sign_out_start');
  app.hybrid.queue.stop();
  if (app.fb) await app.fb.kit.auth.signOut();
  const install = (await app.boot.get<string>('install'))!;
  await app.boot.set('owner', `local/${install}`);
  app.telemetry.log('sign_out_end', { ok: '1' });
  location.reload();
}

export interface DeleteProgress { schema_version: 1; owner_key: string; scope: 'local' | 'local_and_cloud'; phase: 'requested' | 'children' | 'claim' | 'auth' | 'local' | 'done' | 'failed'; started_at: string }

/** The cloud side of a delete. Tests pass their own; the app uses Firestore and Firebase Auth. */
export interface CloudDelete {
  /** Writes users/{uid}/deletion/marker with the server time when the server does not have it yet. After it the rules
   * refuse every record write from any device, so nothing can be written back during or after the delete. */
  markDeletion(): Promise<void>;
  /** True while the server still holds the claim (read from the server). */
  claimLeft(): Promise<boolean>;
  /** Ids left in one child collection, read from the server (never the cache). */
  serverIds(kind: string): Promise<string[]>;
  deleteChildren(kind: string, ids: string[]): Promise<void>;
  deleteClaim(): Promise<void>;
  deleteUser(): Promise<void>;
  clearCache(): Promise<void>;
}

const CHILDREN = ['items', 'rooms', 'cards', 'jobs'];
const ORDER: DeleteProgress['phase'][] = ['requested', 'children', 'claim', 'auth', 'local', 'done'];

async function firestoreDelete(): Promise<CloudDelete | null> {
  if (!app.fb || !app.fb.kit.currentUser()) return null;
  const { collection, getDocsFromServer, getDocFromServer, setDoc, serverTimestamp, writeBatch, doc, deleteDoc } = await import('firebase/firestore');
  const db = app.fb.kit.db;
  const uid = app.fb.kit.currentUser()!.uid;
  const path = (k: string) => `users/${uid}/${claimPath}/${k}`;
  return {
    async markDeletion() {
      const m = doc(db, `users/${uid}/deletion/marker`);
      if (!(await getDocFromServer(m)).exists()) await setDoc(m, { schema_version: 1, started_at: serverTimestamp() });
    },
    async claimLeft() { return (await getDocFromServer(doc(db, `users/${uid}/${claimPath}`))).exists(); },
    async serverIds(k) { return (await getDocsFromServer(collection(db, path(k)))).docs.map((d) => d.id); },
    async deleteChildren(k, ids) { const b = writeBatch(db); ids.forEach((id) => b.delete(doc(db, path(k), id))); await b.commit(); },
    async deleteClaim() { await deleteDoc(doc(db, `users/${uid}/${claimPath}`)); },
    // A failure here (for example "requires recent login") stops the delete with its record kept (16.A4).
    async deleteUser() { await app.fb!.kit.currentUser()?.delete(); },
    async clearCache() { await app.fb!.kit.clearLocalCache(); },
  };
}

/**
 * Deletes the cloud copy (children in batches and checked empty on the server, then the claim, then the user, then the
 * Firestore cache), then the local copy (16.A4). The deletion record is kept until the end, so a restart resumes at the
 * saved phase and rechecks the server rather than trusting an earlier call.
 */
/** Older lists this device keeps ("Use account list", 16.A4): Delete my data names them and removes them. */
export async function archiveCount(): Promise<number> {
  return ((await app.boot.get<string[]>('archives')) ?? []).filter((k) => k !== app.store.ownerKey).length;
}

export async function deleteData(scope: 'local' | 'local_and_cloud', onPhase: (p: DeleteProgress['phase']) => void, o: { resume?: DeleteProgress; cloud?: CloudDelete | null; dropDb?: (ownerKey: string) => Promise<void> } = {}) {
  if (!o.resume) app.telemetry.log('delete_data_start');
  const rec: DeleteProgress = o.resume ? { ...o.resume } : { schema_version: 1, owner_key: app.store.ownerKey, scope, phase: 'requested', started_at: new Date().toISOString() };
  const from = ORDER.indexOf(rec.phase === 'failed' ? 'requested' : rec.phase);
  const todo = (p: DeleteProgress['phase']) => ORDER.indexOf(p) >= from;
  const step = async (phase: DeleteProgress['phase']) => { rec.phase = phase; await app.boot.set('deletion', rec); onPhase(phase); };
  await step(rec.phase === 'failed' ? 'requested' : rec.phase);
  app.hybrid.queue.stop();
  if (rec.scope === 'local_and_cloud') {
    const cloud = o.cloud !== undefined ? o.cloud : await firestoreDelete();
    // No Firebase user to delete with: stop with the record kept, never clear only this device (16.A4). Fake mode
    // (dev builds only) has no cloud to delete.
    if (!cloud && !app.state.fake) throw new Error('delete: no account to delete from');
    if (cloud) {
      if (todo('children')) {
        await step('children');
        await cloud.markDeletion();
        for (const k of CHILDREN) {
          for (let ids = await cloud.serverIds(k); ids.length; ids = await cloud.serverIds(k)) await cloud.deleteChildren(k, ids.slice(0, 400));
        }
      }
      if (todo('claim')) { await step('claim'); await cloud.deleteClaim(); }
      // A read from the server that the claim is gone, before the sign in that could still reach it goes.
      if (todo('auth') && (await cloud.claimLeft())) throw new Error('delete: the claim is still in the account');
      if (todo('auth')) { await step('auth'); await cloud.deleteUser(); }
      await cloud.clearCache();
    }
  }
  await step('local');
  // The kit's stores on this device: the queue's jobs, the key value store (ledger, payload log, byte totals, ticks)
  // and Firestore's offline cache. Every step runs even when one fails; the owner store below goes either way.
  await deleteDeviceData({ stores: [kvOf(app)], jobs: app.hybrid.jobs, cache: app.fb?.kit }).catch(() => undefined);
  const key = app.store.ownerKey;
  // Every table is emptied first, so the owner store is empty even where its files cannot be removed at once.
  for (const tb of TABLES) for (const { key: k } of await app.store.all(tb)) await app.store.del(tb, k);
  app.store.close();
  // The active owner and this device's own older lists (kept as archives by "Use account list", 16.A4) go. Another
  // account's list on a shared device stays: spec 16.A4 deletes "that owner's local files" and Sign out keeps data.
  const drop = o.dropDb ?? (async (k: string) => { if (!app.state.fake) await deleteOwnerDb(k).catch(() => undefined); });
  const archives = (await app.boot.get<string[]>('archives')) ?? [];
  for (const k of [key, ...archives.filter((a) => a !== key)]) await drop(k);
  await app.boot.delete('archives');
  const install = crypto.randomUUID();
  await app.boot.set('install', install);
  await app.boot.set('owner', `local/${install}`);
  await step('done');
  await app.boot.delete('deletion');
  app.telemetry.log('delete_data_end', { ok: '1' });
  location.hash = '#/tour';
  location.reload();
}

/** At start: a deletion record left by a killed delete is finished from its saved phase. True when one ran. */
export async function resumeDeletion(o: { cloud?: CloudDelete | null } = {}): Promise<boolean> {
  const rec = await app.boot.get<DeleteProgress>('deletion');
  if (!rec || rec.owner_key !== app.store.ownerKey) return false;
  if (rec.scope === 'local_and_cloud' && o.cloud === undefined && ORDER.indexOf(rec.phase) < ORDER.indexOf('local')) {
    // The cloud part needs the same user back; without it the record stays and the next start tries again.
    if (!(await signIn())) return false;
  }
  await deleteData(rec.scope, () => {}, { resume: rec, ...o });
  return true;
}

/** Loads the built in walkthrough claim into an empty list. */
export async function loadWalkthrough(): Promise<boolean> {
  return (await act('walkthrough', {}, loadWalkthrough0, (ok) => (ok ? 'success' : 'failed'))) ?? false;
}

async function loadWalkthrough0(): Promise<boolean> {
  app.telemetry.log('walkthrough_load_start');
  if (app.state.snap.items.length > 0) return false;
  const w = walkthrough as unknown as { claim: never; rooms: never[]; items: never[]; cards?: never[] };
  if (app.state.snap.claim) {
    for (const r of app.state.snap.rooms) await app.repo.deleteRoom(r.id);
  }
  await app.repo.putRecords(walkthroughRecords(w, app.state.snap.claim, new Date().toISOString()));
  await savePrefs({ tour_done: true });
  await refreshWaiting();
  app.telemetry.log('walkthrough_load_end', { ok: '1' });
  return true;
}
