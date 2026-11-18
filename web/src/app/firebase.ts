// Real Firebase start (not used in fake mode). Loaded on demand so the first screen does not wait for it.
import { initKit, createFirebaseBackend } from '@kit';
import { createFirestoreRemote } from '../data/syncRemote';

export async function startFirebase() {
  // Each value is read as import.meta.env.X on its own, so Vite puts in only that value. Reading the whole env
  // object puts every VITE_ value in the bundle, the App Check debug token too (tests/unit/env-reads.test.ts).
  if (!import.meta.env.VITE_FIREBASE_API_KEY || !import.meta.env.VITE_FIREBASE_PROJECT_ID) return null;
  const kit = initKit({
    firebaseConfig: {
      apiKey: import.meta.env.VITE_FIREBASE_API_KEY,
      authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN,
      projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID,
      appId: import.meta.env.VITE_FIREBASE_APP_ID,
      messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID,
    },
    recaptchaSiteKey: import.meta.env.VITE_RECAPTCHA_ENTERPRISE_SITE_KEY || 'missing-site-key',
    // A debug token only in a dev build on this machine; a release build never carries one.
    ...(import.meta.env.DEV && import.meta.env.VITE_APPCHECK_DEBUG_TOKEN ? { appCheckDebugToken: import.meta.env.VITE_APPCHECK_DEBUG_TOKEN } : {}),
  });
  // The local emulators (e2e:cloud only, demo project): Auth on 9101, Firestore on 8081 (firebase.json).
  if (import.meta.env.VITE_USE_EMULATORS === '1') {
    const { connectAuthEmulator } = await import('firebase/auth');
    const { connectFirestoreEmulator } = await import('firebase/firestore');
    connectAuthEmulator(kit.auth, 'http://127.0.0.1:9101', { disableWarnings: true });
    connectFirestoreEmulator(kit.db, '127.0.0.1', 8081);
  }
  const source = kit.remoteSource({}, import.meta.env.DEV ? 60_000 : 3_600_000);
  return {
    kit,
    backend: createFirebaseBackend(kit.ai),
    source,
    remote: createFirestoreRemote(kit.db, () => kit.currentUser()?.uid ?? null),
  };
}
