// The app core: start up, the owner store, the repository, sign in, sync, consent, the kit, and one state object
// the screens read through useApp().
import { useEffect, useState } from 'preact/hooks';
import { createSignalWatcher, createManualSignal, createTelemetry, createIdbStore, createMemoryStore, type GateState, type PayloadDescription, type PreviewDecision, type Job, type KeyValueStore, type SignalWatcher, type RemoteSource, type Kit } from '@kit';
import events from '@shared/tables/events.json';
import { guardCounts, eventLog } from './telemetry';
import { createIdbOwnerStore, createMemoryOwnerStore, deleteOwnerDb, TABLES, type OwnerStore } from '../data/ownerStore';
import { createRepo, CLAIM_ID, type Repo, type Snapshot } from '../data/repo';
import { replay, waitingCount, changes, type Change } from '../data/journal';
import { createMemoryRemote, type TreeRemote } from '../data/syncRemote';
import { listPhotos, movePhotoNames, type PhotoMeta } from '../data/photos';
import { createHybrid, type Hybrid } from '../ai/hybrid';
import { traceBackend, traceRouter } from '../ai/trace';
// Types only: the demo model loads through a dynamic import in start(), so a production build leaves it out.
import type { DemoBackend, DeviceState } from '../ai/demoBackend';
import { defaultConsent, cloudClosed, type Consent, type Closed, REGION_CODES } from '../ai/consent';
import { jobHandlers, onJobFinished, applyUnfinished } from '../ai/jobs';
import { logJobChanges, logReject } from './events';
import { syncLoop } from './syncLoop';
import { deviceReady, signedInFirst } from './signedInFirst';
import { t } from './strings';

export interface Prefs {
  schema_version: 1; device_id: string; tour_done: boolean; last_room_id: string | null; shown_prompts: Record<string, string[]>;
  paper: 'a4' | 'letter' | null; private_device: 'yes' | 'no' | 'unknown';
}
export interface PersonalPage {
  schema_version: 1; insured_name: string; address: string; policy_number: string; claim_number: string;
  contents_limit_minor: number | null; deductible_minor: number | null; period_start: string | null; period_end: string | null; updated_at: string;
}
export interface AskRequest { desc: PayloadDescription; needAnswers: boolean; resolve: (d: PreviewDecision) => void; image?: { url: string; width: number; height: number } }
export interface ToastMsg { text: string; action?: string; onAction?: () => void }

export type AppGateState = GateState | { kind: 'checking' };

export interface AppState {
  ready: boolean;
  snap: Snapshot;
  prefs: Prefs;
  consent: Consent;
  online: boolean;
  waiting: number;
  account: 'none' | 'anonymous' | 'google';
  gate: AppGateState;
  personal: PersonalPage | null;
  photos: PhotoMeta[];
  freshFetch: boolean;
  conflicts: Array<{ key: string; change: Change }>;
  jobs: Job[];
  ask: AskRequest | null;
  toast: ToastMsg | null;
  storageError: boolean;
  /** The offline shell (app/offline.ts). */
  offline: { ready: boolean; noShell: boolean; updateReady: boolean };
  fake: boolean;
}

type Firebase = typeof import('./firebase');

const localEvents = eventLog();

export const app = {
  state: null as unknown as AppState,
  store: null as unknown as OwnerStore,
  repo: null as unknown as Repo,
  hybrid: null as unknown as Hybrid,
  boot: null as unknown as KeyValueStore,
  signal: null as unknown as SignalWatcher,
  remote: null as unknown as TreeRemote,
  demo: null as DemoBackend | null,
  fb: null as null | Awaited<ReturnType<Firebase['startFirebase']>>,
  // Debug builds assert on a refused event or a count outside 0 to 999 (T32); release builds drop or cap it quietly.
  // Events go only to the local log in memory until Analytics is on (7d, PRIVACY.md).
  telemetry: guardCounts(createTelemetry({ events: events as never, sink: localEvents.sink, strict: import.meta.env.DEV }), import.meta.env.DEV),
  events: localEvents.list,
  subs: new Set<(s: AppState) => void>(),
};

export function set(patch: Partial<AppState>) {
  app.state = { ...app.state, ...patch };
  app.subs.forEach((cb) => cb(app.state));
}

export function useApp(): AppState {
  const [s, setS] = useState(app.state);
  useEffect(() => { const cb = (x: AppState) => setS(x); app.subs.add(cb); setS(app.state); return () => { app.subs.delete(cb); }; }, []);
  return s;
}

/** Dev and the e2e build. Vite replaces both parts at build time, so in a release build every `if (TEST_BUILD)` block,
 *  and the demo model it imports, is left out of the bundle (tools/gates/prod_guard.mjs proves it). */
const TEST_BUILD = import.meta.env.DEV || import.meta.env.MODE === 'e2e';

/** Fake mode: dev builds only. A production URL with ?fake=1 gets the real app (R37). */
/** Dev builds and the end to end test build only (`vite build --mode e2e`). A release build drops this code. */
export function isFake(): boolean {
  if (!TEST_BUILD) return false;
  return new URLSearchParams(location.search).get('fake') === '1';
}

const nowIso = () => new Date().toISOString();
export const claimPath = `claims/${CLAIM_ID}`;

async function bootStore(): Promise<KeyValueStore> {
  try { return createIdbStore('hl-boot', 'kv'); } catch { return createMemoryStore(); }
}

export async function openOwner(key: string, memory: boolean): Promise<OwnerStore> {
  return memory ? createMemoryOwnerStore(key) : createIdbOwnerStore(key);
}

/** Copies every table of one owner store into another (account adoption, 16.A4). */
export async function copyStore(from: OwnerStore, to: OwnerStore) {
  for (const t of TABLES) for (const { key, value } of await from.all(t)) await to.put(t, key, value);
}

export async function loadPrivate() {
  const s = app.store;
  await movePhotoNames(s).catch(() => 0);
  const prefs = (await s.get<Prefs>('private', 'prefs')) ?? app.state.prefs;
  const consent = (await s.get<Consent>('private', 'consent')) ?? defaultConsent(s.ownerKey, nowIso());
  const personal = (await s.get<PersonalPage>('private', 'personal')) ?? null;
  set({ prefs, consent: { ...consent, owner_key: s.ownerKey }, personal, photos: await listPhotos(s) });
}

export async function savePrefs(patch: Partial<Prefs>) {
  const prefs = { ...app.state.prefs, ...patch };
  await app.store.put('private', 'prefs', prefs);
  set({ prefs });
}

export async function saveConsent(patch: Partial<Consent>) {
  const consent: Consent = { ...app.state.consent, ...patch, owner_key: app.store.ownerKey, updated_at: nowIso() };
  // Turning Cloud help off takes back every Send for queued work (16.A2): a later yes does not revive them.
  if (!consent.cloud_help_on) consent.file_grants = [];
  await app.store.put('private', 'consent', consent);
  set({ consent });
  if (!consent.cloud_help_on) await cancelUnsent();
  kickSync();
}

export async function savePersonal(p: PersonalPage | null) {
  if (p) await app.store.put('private', 'personal', p); else await app.store.del('private', 'personal');
  set({ personal: p });
}

export async function refreshPhotos() { set({ photos: await listPhotos(app.store) }); }

/** Personal values for the scan (6k): never leave the device. */
export function personalValues() {
  const p = app.state.personal;
  return { insured_name: p?.insured_name ?? '', address: p?.address ?? '', policy_number: p?.policy_number ?? '', claim_number: p?.claim_number ?? '' };
}

// ---------- cloud gate ----------

export function closedReason(): Closed | null {
  const src = app.hybrid?.config;
  return cloudClosed({
    ownerKey: app.store.ownerKey, activeOwner: app.store.ownerKey, consent: app.state.consent, freshFetch: app.state.freshFetch,
    cloudEnabled: !!src && app.state.freshFetch && src.string('cloud_enabled') === 'true',
    allowedRaw: app.state.freshFetch ? src?.string('cloud_allowed_countries') : undefined,
  });
}
export const cloudOpen = () => closedReason() === null;

/** Opens S21 and waits for the answer. */
// One What goes up sheet at a time: a second ask waits its turn (a second sheet overwrote the first, which waited forever).
let askTurn: Promise<unknown> = Promise.resolve();
export function askUp(desc: PayloadDescription, image?: AskRequest['image']): Promise<PreviewDecision> {
  const mine = askTurn.then(() => new Promise<PreviewDecision>((resolve) => {
    const needAnswers = app.state.consent.adult !== 'yes' || !app.state.consent.current_country;
    set({ ask: { desc, needAnswers, image, resolve: (d) => { set({ ask: null }); resolve(d); } } });
  }));
  askTurn = mine.catch(() => undefined);
  return mine;
}

// ---------- sync ----------

export function canSync() {
  return app.state.consent.sync_on && app.state.online && app.state.account !== 'none';
}

export async function refreshWaiting() {
  const n = await waitingCount(app.store);
  const conflicts = (await changes(app.store)).filter((c) => c.value.state === 'conflict' || c.value.state === 'rejected').map((c) => ({ key: c.key, change: c.value }));
  // Writes made while start() runs can land before the hybrid layer exists.
  const jobs = app.hybrid ? await app.hybrid.jobs.list() : [];
  const open = jobs.filter((j) => j.status !== 'done' && j.status !== 'removed' && j.status !== 'failed').length;
  logJobChanges(jobs);
  set({ waiting: n + open, conflicts, jobs });
}

// One round: replay the waiting writes. A round that throws leaves its writes waiting (syncLoop).
export const kickSync = syncLoop(async () => {
  if (app.state.consent.sync_on && app.state.online && app.state.account === 'none') await signIn();
  if (canSync()) await replay(app.store, app.remote, { canSync });
  return true;
}, async () => {
  await refreshWaiting();
});

export async function adoptAccount(uid: string, opts: { copyLocal?: boolean } = {}) {
  const target = `accounts/${uid}`;
  if (app.store.ownerKey === target) return;
  const next = await openOwner(target, app.state.fake);
  const hasRecords = (await next.all('records')).length > 0;
  const localHasClaim = !!app.state.snap.claim;
  // R26, R43: only a list made before any sign in (owner local/<install>) moves into the first account. A list that
  // belongs to another account (owner B after A, or a new anonymous user after the account was deleted elsewhere) is
  // never copied: its records, private pages and waiting writes stay in that account's own store.
  const fromLocal = app.store.ownerKey.startsWith('local/');
  if (!hasRecords && localHasClaim && fromLocal && opts.copyLocal !== false) await copyStore(app.store, next);
  const keepOld = (opts.copyLocal === false || !fromLocal) && localHasClaim;
  const oldKey = app.store.ownerKey;
  app.store.close();
  if (!app.state.fake && !keepOld) await deleteOwnerDb(oldKey).catch(() => undefined);
  if (keepOld) await app.boot.set('archives', [...((await app.boot.get<string[]>('archives')) ?? []), oldKey]);
  app.store = next;
  await app.boot.set('owner', target);
  app.repo = createRepo({ store: next, onWrite: () => { kickSync(); } });
  await app.repo.load();
  if (!app.repo.snap().claim) await pullTree();
  await loadPrivate();
  set({ snap: app.repo.snap() });
  app.repo.subscribe((snap) => set({ snap }));
}

/** An empty local store on a signed in account: read the account's list from the cloud once. */
export async function pullTree() {
  try {
    const tree = (await app.remote.tree(claimPath)) as { claim: { id: string }; rooms: Array<{ id: string }>; items: Array<{ id: string }>; cards?: Array<{ id: string }> } | null;
    if (!tree) return;
    // R29: the account's own list comes down as the cloud has it. It goes into the records, not the journal, so
    // nothing of it is queued to go back up.
    await app.store.tx(['records'], async (t) => {
      t.put('records', claimPath, tree.claim);
      for (const r of tree.rooms) t.put('records', `${claimPath}/rooms/${r.id}`, r);
      for (const i of tree.items) t.put('records', `${claimPath}/items/${i.id}`, i);
      for (const c of tree.cards ?? []) t.put('records', `${claimPath}/cards/${c.id}`, c);
    });
    await app.repo.load();
  } catch { /* offline: the list arrives on the next start */ }
}

// One Firebase sign in at a time: two anonymous sign ups at once make two users, and sync could adopt the first
// while the SDK keeps the second.
let quiet: ReturnType<Kit['signInQuietly']> | null = null;
function quietSignIn() {
  if (!quiet) quiet = app.fb!.kit.signInQuietly().finally(() => { quiet = null; });
  return quiet;
}

// One app sign in at a time: sync and Link Google can both ask, and two at once would open the account's store twice.
let signingIn: Promise<boolean> | null = null;
export function signIn(): Promise<boolean> {
  if (!signingIn) signingIn = signInOnce().finally(() => { signingIn = null; });
  return signingIn;
}

async function signInOnce(): Promise<boolean> {
  if (app.state.fake) {
    set({ account: 'anonymous' });
    await adoptAccount('fake-user');
    return true;
  }
  if (!app.fb) return false;
  const r = await quietSignIn();
  const u = app.fb.kit.currentUser();
  if (r !== 'signed_in' || !u) return false;
  set({ account: u.isAnonymous ? 'anonymous' : 'google' });
  await adoptAccount(u.uid);
  return true;
}

async function cancelUnsent() {
  for (const j of await app.hybrid.jobs.list()) if (j.status === 'waiting' || j.status === 'waiting_quota') await app.hybrid.queue.remove(j.id);
  await refreshWaiting();
}

// ---------- start ----------

const emptyState = (fake: boolean): AppState => ({
  ready: false, snap: { claim: null, rooms: [], items: [], cards: [], jobs: [] },
  prefs: { schema_version: 1, device_id: crypto.randomUUID(), tour_done: false, last_room_id: null, shown_prompts: {}, paper: null, private_device: 'unknown' },
  consent: defaultConsent('pending', nowIso()), online: navigator.onLine, offline: { ready: false, noShell: false, updateReady: false }, waiting: 0, account: 'none', gate: { kind: 'checking' },
  personal: null, photos: [], freshFetch: false, conflicts: [], jobs: [], ask: null, toast: null, storageError: false, fake,
});

export async function start(): Promise<void> {
  const fake = isFake();
  app.state = emptyState(fake);
  const params = new URLSearchParams(location.search);
  app.boot = fake ? createMemoryStore() : await bootStore();
  let install = await app.boot.get<string>('install');
  if (!install) { install = crypto.randomUUID(); await app.boot.set('install', install); }
  const owner = (await app.boot.get<string>('owner')) ?? `local/${install}`;
  app.store = await openOwner(owner, fake);
  app.repo = createRepo({ store: app.store, onWrite: () => { kickSync(); } });
  await app.repo.load();
  app.repo.subscribe((snap) => set({ snap }));
  await loadPrivate();
  if (!(await app.store.get('private', 'prefs'))) await savePrefs({});

  let source: RemoteSource | undefined;
  let backend;
  let languageModel: unknown;
  if (TEST_BUILD && fake) {
    const { createDemoBackend, demoLanguageModel } = await import('../ai/demoBackend');
    const manual = createManualSignal(params.get('offline') === '1' ? false : navigator.onLine);
    window.addEventListener('online', () => manual.set(true));
    window.addEventListener('offline', () => manual.set(false));
    app.signal = manual;
    const demo = createDemoBackend({ state: (params.get('device') as DeviceState) ?? 'unavailable', online: () => app.signal.online() });
    app.demo = demo;
    backend = demo;
    languageModel = demoLanguageModel(demo);
    const cloud = params.get('cloud') !== '0';
    let fetched = false;
    source = {
      async fetchAndActivate() { if (!app.signal.online()) throw new Error('offline'); fetched = true; return true; },
      getString: (k) => (!fetched ? undefined : k === 'cloud_enabled' ? String(cloud) : k === 'cloud_allowed_countries' ? JSON.stringify(REGION_CODES) : undefined),
      hasFetched: () => fetched,
    };
    app.remote = createMemoryRemote();
    (window as unknown as { __hl: unknown }).__hl = app;
  } else {
    app.signal = createSignalWatcher(window);
    const { startFirebase } = await import('./firebase');
    app.fb = await startFirebase();
    if (app.fb) {
      backend = app.fb.backend;
      source = app.fb.source;
      app.remote = app.fb.remote;
    } else {
      // No Firebase: only dev and test builds reach here (a production build stops without its keys).
      if (!TEST_BUILD) throw new Error('no firebase keys in this build');
      const { createDemoBackend } = await import('../ai/demoBackend');
      backend = createDemoBackend({ state: 'no_api', online: () => false });
      app.remote = createMemoryRemote();
      (app.remote as ReturnType<typeof createMemoryRemote>).setOnline(false);
    }
  }

  app.hybrid = createHybrid({
    // Dev server, unit tests, e2e and proof builds keep the model trace; the release build (mode production) does not.
    trace: import.meta.env.MODE !== 'production' ? { backend: traceBackend, router: traceRouter } : undefined,
    backend: signedInFirst(backend!, {
      hasUser: () => !app.fb || Boolean(app.fb.kit.currentUser()),
      isOnline: () => app.signal.online(),
      // Quiet sign in does not adopt an account store, including during deletion.
      startSignIn: quietSignIn,
      deviceReady,
      waitingMessage: () => t('wait.sign_in'),
    }), source, kv: kvOf(app), signal: app.signal, deviceId: app.state.prefs.device_id,
    ask: (d) => askUp(d), isCloudOn: () => cloudOpen() && app.state.online,
    // 16.A2: only a text feature grant covers later sends with no ask; F4 asks every time, so it never has one.
    hasStandingYes: (feature) => feature === 'F8_price' && app.state.consent.text_features.includes('F8_price'),
    handlers: jobHandlers(), onFinished: onJobFinished, onRecord: logReject,
    refreshAuth: app.fb ? () => app.fb!.kit.refreshAuth() : undefined, ...(languageModel !== undefined || fake ? { languageModel } : {}),
  });
  await app.hybrid.preview.load();
  app.hybrid.gate.subscribe((g) => set({ gate: g }));
  void refreshModelGate();
  app.hybrid.jobs.subscribe(() => { refreshWaiting(); });
  // R09: a result saved before the app died is applied now, once, signal or not.
  await applyUnfinished();

  app.signal.subscribe((on) => { set({ online: on }); if (on) { fetchConfig(); kickSync(); app.hybrid.queue.tick(); } });
  set({ online: app.signal.online(), ready: true });
  fetchConfig();
  if (app.state.consent.sync_on && app.state.snap.claim) kickSync();
  if (fake && params.get('seed') === 'walkthrough' && !app.state.snap.claim) {
    const { loadWalkthrough } = await import('./account');
    await loadWalkthrough();
  }
  if (fake && params.get('consent') === 'yes') await saveConsent({ cloud_help_on: true, adult: 'yes', current_country: 'CA' });
  // A delete that was killed half way finishes first (16.A4).
  if (await app.boot.get('deletion')) { const { resumeDeletion } = await import('./account'); if (await resumeDeletion()) return; }
  app.hybrid.queue.start();
  document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') app.hybrid.queue.stop(); else app.hybrid.queue.start(); });
  await refreshWaiting();
}

export async function refreshModelGate(): Promise<GateState> {
  const checking = { kind: 'checking' } as const;
  set({ gate: checking });
  const gate = await app.hybrid.gate.refresh().catch((): GateState => ({
    kind: 'error', reason: 'check_failed', message: t('gate.check_failed'),
  }));
  // The kit only notifies subscribers when its result changes.
  if (app.state.gate === checking) set({ gate });
  return gate;
}

export async function checkModel(inputs: Array<'text' | 'image'>): Promise<AppGateState> {
  const gate = app.state.gate;
  return gate.kind === 'checking' ? gate : app.hybrid.gate.check(inputs);
}

/** A KeyValueStore over the owner store's `work` table, for the kit's preview, ledger and jobs. Follows owner changes. */
export function kvOf(a: typeof app): KeyValueStore {
  return {
    get: (k) => a.store.get('work', k) as never,
    set: (k, v) => a.store.put('work', k, v),
    delete: (k) => a.store.del('work', k),
    keys: async () => (await a.store.all('work')).map((r) => r.key),
  };
}

let fetching = false;
async function fetchConfig() {
  if (fetching || !app.signal.online()) return;
  fetching = true;
  try {
    await app.hybrid.config.fetch();
    set({ freshFetch: true });
  } catch { /* failure leaves device and manual paths usable (16.A2) */ }
  finally { fetching = false; }
}

// ---------- claim helpers ----------

export function toast(text: string, action?: string, onAction?: () => void) { set({ toast: { text, action, onAction } }); }

/** Runs a write and turns a disk failure into the storage error line (R30). */
export async function guarded<T>(fn: () => Promise<T>): Promise<T | undefined> {
  try {
    const r = await fn();
    if (app.state.storageError) set({ storageError: false });
    return r;
  } catch (e) {
    const name = (e as { name?: string; message?: string }).name ?? '';
    if (/Quota/i.test(name) || /Quota/i.test(String((e as Error).message))) set({ storageError: true });
    else toast((await import('../ui/parts')).t('err.save'));
    return undefined;
  }
}

export { createMemoryRemote };
