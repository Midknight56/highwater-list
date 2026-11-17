// Account lifecycle (16.A4): Link Google, a sign in that already has a list, sign out, and deleting the data.
import { app, set, adoptAccount, refreshWaiting, claimPath, savePrefs, signIn } from './core';
import { deleteOwnerDb } from '../data/ownerStore';
import { waitingCount } from '../data/journal';
import walkthrough from '@shared/fixtures/walkthrough/claim.json';

export type LinkResult = { kind: 'linked' } | { kind: 'collision'; credential: unknown; theirs: { items: number; saved: string | null } } | { kind: 'cancelled' } | { kind: 'failed' };

export async function linkGoogle(): Promise<LinkResult> {
  if (app.state.fake) { set({ account: 'google' }); app.telemetry.log('link_end', { provider: 'google', ok: '1', choice: 'this' }); return { kind: 'linked' }; }
  if (!app.fb) return { kind: 'failed' };
  if (app.state.account === 'none') await signIn();
  const r = await app.fb.kit.linkGoogle();
  if (r.linked) { set({ account: 'google' }); app.telemetry.log('link_end', { provider: 'google', ok: '1', choice: 'this' }); return { kind: 'linked' }; }
  if (r.reason === 'cancelled') return { kind: 'cancelled' };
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
      return { kind: 'collision', credential: r.credential, theirs: { items, saved: claim.exists() ? String(claim.data().updated_at ?? '') : null } };
    } catch {
      return { kind: 'failed' };
    } finally {
      await deleteApp(side).catch(() => undefined);
    }
  }
  return { kind: 'failed' };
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
  app.hybrid.queue.stop();
  if (app.fb) await app.fb.kit.auth.signOut();
  const install = (await app.boot.get<string>('install'))!;
  await app.boot.set('owner', `local/${install}`);
  app.telemetry.log('sign_out_end', { ok: '1' });
  location.reload();
}

export interface DeleteProgress { schema_version: 1; owner_key: string; scope: 'local' | 'local_and_cloud'; phase: 'requested' | 'children' | 'claim' | 'auth' | 'local' | 'done' | 'failed'; started_at: string }

/** Deletes the cloud copy (children in batches, then the claim, then the user), then the local copy. Resumable. */
export async function deleteData(scope: 'local' | 'local_and_cloud', onPhase: (p: DeleteProgress['phase']) => void) {
  const rec: DeleteProgress = { schema_version: 1, owner_key: app.store.ownerKey, scope, phase: 'requested', started_at: new Date().toISOString() };
  const step = async (phase: DeleteProgress['phase']) => { rec.phase = phase; await app.boot.set('deletion', rec); onPhase(phase); };
  await step('requested');
  app.hybrid.queue.stop();
  if (scope === 'local_and_cloud' && app.fb && app.fb.kit.currentUser()) {
    const { collection, getDocs, writeBatch, doc, deleteDoc } = await import('firebase/firestore');
    const db = app.fb.kit.db;
    const uid = app.fb.kit.currentUser()!.uid;
    await step('children');
    for (const k of ['items', 'rooms', 'cards', 'jobs']) {
      for (;;) {
        const snap = await getDocs(collection(db, `users/${uid}/${claimPath}/${k}`));
        if (snap.empty) break;
        const b = writeBatch(db);
        snap.docs.slice(0, 400).forEach((d) => b.delete(d.ref));
        await b.commit();
      }
    }
    await step('claim');
    await deleteDoc(doc(db, `users/${uid}/${claimPath}`));
    await step('auth');
    await app.fb.kit.currentUser()!.delete().catch(() => undefined);
    const { terminate, clearIndexedDbPersistence } = await import('firebase/firestore');
    await terminate(db).catch(() => undefined);
    await clearIndexedDbPersistence(db).catch(() => undefined);
  }
  await step('local');
  const key = app.store.ownerKey;
  app.store.close();
  if (!app.state.fake) await deleteOwnerDb(key).catch(() => undefined);
  const install = crypto.randomUUID();
  await app.boot.set('install', install);
  await app.boot.set('owner', `local/${install}`);
  await step('done');
  await app.boot.delete('deletion');
  app.telemetry.log('delete_data_end', { ok: '1' });
  location.hash = '#/tour';
  location.reload();
}

/** Loads the built in walkthrough claim into an empty list. */
export async function loadWalkthrough(): Promise<boolean> {
  if (app.state.snap.items.length > 0) return false;
  const w = walkthrough as unknown as { claim: never; rooms: never[]; items: never[]; cards?: never[] };
  if (app.state.snap.claim) {
    for (const r of app.state.snap.rooms) await app.repo.deleteRoom(r.id);
  }
  await app.repo.putRecords({ claim: w.claim, rooms: w.rooms, items: w.items, cards: w.cards ?? [] });
  await savePrefs({ tour_done: true });
  await refreshWaiting();
  app.telemetry.log('walkthrough_load_end', { ok: '1' });
  return true;
}
