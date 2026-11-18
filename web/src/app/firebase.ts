// Real Firebase start (not used in fake mode). Loaded on demand so the first screen does not wait for it.
import { initKit, createFirebaseBackend } from '@kit';
import { createFirestoreRemote } from '../data/syncRemote';

export async function startFirebase() {
  const env = import.meta.env;
  if (!env.VITE_FIREBASE_API_KEY || !env.VITE_FIREBASE_PROJECT_ID) return null;
  const kit = initKit({
    firebaseConfig: {
      apiKey: env.VITE_FIREBASE_API_KEY,
      authDomain: env.VITE_FIREBASE_AUTH_DOMAIN,
      projectId: env.VITE_FIREBASE_PROJECT_ID,
      appId: env.VITE_FIREBASE_APP_ID,
      messagingSenderId: env.VITE_FIREBASE_MESSAGING_SENDER_ID,
    },
    recaptchaSiteKey: env.VITE_RECAPTCHA_ENTERPRISE_SITE_KEY || 'missing-site-key',
    // A debug token only in a dev build on this machine; a release build never carries one.
    ...(env.DEV && env.VITE_APPCHECK_DEBUG_TOKEN ? { appCheckDebugToken: env.VITE_APPCHECK_DEBUG_TOKEN } : {}),
  });
  const source = kit.remoteSource({}, env.DEV ? 60_000 : 3_600_000);
  return {
    kit,
    backend: createFirebaseBackend(kit.ai),
    source,
    remote: createFirestoreRemote(kit.db, () => kit.currentUser()?.uid ?? null),
  };
}
