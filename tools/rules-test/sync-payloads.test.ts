// Every platform's sync writes go through firebase/firestore.rules: the saved payloads in
// shared/fixtures/sync-payloads/ (web and Android written by their own tests on the PC, ios.json by the Mac) are
// replayed in order on the emulator as a signed in user, and every write must be allowed.
// Seen 18 Nov: Android sent times as Firestore Timestamps, the rules' ts() needs "v is string", and every claim,
// room and item write was refused on the phone while its tests passed.
import { describe, it, expect, beforeAll, afterAll } from 'vitest';
import { existsSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { initializeTestEnvironment, type RulesTestEnvironment } from '@firebase/rules-unit-testing';
import { replaySyncPayloads, refusals, type FirestoreFns, type SyncPayloads } from '../../web/kit/testing';

const root = fileURLToPath(new URL('../../', import.meta.url));
const dir = `${root}shared/fixtures/sync-payloads`;
const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST ?? '127.0.0.1:8081').split(':');
let env: RulesTestEnvironment;

/** The firebase copy the app code loads (see sync-walk.test.ts), signed in as `uid` with an emulator token. */
async function signedIn(uid: string): Promise<{ db: unknown; fs: FirestoreFns }> {
  const { initializeApp } = await import('firebase/app');
  const f = await import('firebase/firestore');
  const app = initializeApp({ projectId: 'demo-highwater-list', apiKey: 'x' }, `${uid}-${Date.now()}-${Math.random()}`);
  const db = f.getFirestore(app);
  f.connectFirestoreEmulator(db, host!, Number(port), { mockUserToken: { user_id: uid, sub: uid } });
  return { db, fs: f as unknown as FirestoreFns };
}

const load = (platform: string): SyncPayloads => JSON.parse(readFileSync(`${dir}/${platform}.json`, 'utf8'));

async function replay(p: SyncPayloads, uid: string) {
  await env.clearFirestore();
  const { db, fs } = await signedIn(uid);
  return replaySyncPayloads(p, { db, uid, fs });
}

beforeAll(async () => {
  env = await initializeTestEnvironment({ projectId: 'demo-highwater-list', firestore: { rules: readFileSync(process.env.RULES_FILE ?? `${root}firebase/firestore.rules`, 'utf8'), host: host!, port: Number(port) } });
});
afterAll(async () => { await env?.cleanup(); });

describe('sync payloads pass the real rules', () => {
  for (const platform of ['web', 'android']) {
    it(`${platform}: every saved write is allowed`, async () => {
      const p = load(platform);
      expect(p.app).toBe('highwater-list');
      expect(p.platform).toBe(platform);
      const r = await replay(p, `${platform}-user`);
      expect(refusals(r)).toEqual([]);
      expect(r.length).toBe(p.writes.length);
    });
  }

  it.skipIf(!existsSync(`${dir}/ios.json`))('ios: every saved write is allowed (ios.json comes from the Mac)', async () => {
    const p = load('ios');
    expect(p.platform).toBe('ios');
    expect(refusals(await replay(p, 'ios-user'))).toEqual([]);
  });

  it('the old Android payload, with times as Timestamps, is refused (the 18 Nov fault)', async () => {
    const p = load('android');
    const iso = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$/;
    // As Account.kt before 5de637f: each top level time key went up as com.google.firebase.Timestamp.
    const old: SyncPayloads = { ...p, writes: p.writes.map((w) => ({ ...w, data: w.data && Object.fromEntries(Object.entries(w.data).map(([k, v]) =>
      [k, ['created_at', 'updated_at', 'next_try_at'].includes(k) && typeof v === 'string' && iso.test(v) ? { $timestamp: v } : v])) })) };
    const r = await replay(old, 'old-android');
    const refused = new Set(r.filter((x) => !x.ok).map((x) => x.write.kind));
    expect([...refused].sort()).toEqual(['card', 'claim', 'item', 'room']);
  });
});
