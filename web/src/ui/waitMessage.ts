import { useEffect, useState } from 'preact/hooks';
import { app, type AppState } from '../app/core';

export function useWaitMessage(s: AppState): string {
  const auth = app.fb?.kit.auth;
  const [signedIn, setSignedIn] = useState(() => Boolean(auth?.currentUser));
  useEffect(() => auth?.onAuthStateChanged((user) => setSignedIn(Boolean(user))), [auth]);
  if (!s.online) return 'wait.signal';
  const hasUser = auth ? signedIn : s.account !== 'none';
  return hasUser ? 'wait.cloud_pending' : 'wait.sign_in';
}
