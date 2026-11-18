// The offline shell, app side (spec A 24 and the offline readiness lines, 3527 to 3530). The kit's sw.js saves every
// built file (the export modules, fonts and PDF worker too) when it installs, so the tools are ready once it controls
// this page. Until then the page says to stay open. An update waits for a tap, and is not applied while a photo is
// being taken or a letter or export is being made.
import { startServiceWorker, type SwHandle } from '../../kit/serviceWorker';
import { app, set } from './core';
import { t } from '../ui/parts';

export interface OfflineState { ready: boolean; noShell: boolean; updateReady: boolean }
export const offlineStart: OfflineState = { ready: false, noShell: false, updateReady: false };

/** The words for the offline line: ready, still saving, or no saved copy yet. */
export function offlineWords(o: OfflineState): string {
  if (o.ready) return t('offline.ready');
  if (o.noShell) return t('offline.no_shell');
  return t('offline.saving');
}

/** Screens where a capture or an export may be in progress: an update never swaps the app under them. */
const BUSY = new Set(['capture', 'photo', 'letter', 'export', 'booklet', 'page']);
export const canUpdateOn = (route: string) => !BUSY.has(route);

let handle: SwHandle | null = null;

/** Starts the worker in a built app only (the dev server's files change on every edit). */
export async function startOffline(nav: Navigator = navigator) {
  if (!import.meta.env.PROD || !nav.serviceWorker) return;
  let o = { ...offlineStart };
  const put = (next: Partial<OfflineState>) => { o = { ...o, ...next }; set({ offline: o }); };
  handle = await startServiceWorker(nav, app.signal, { onChange: (s) => put(s) });
  if (nav.serviceWorker.controller) put({ ready: true });
  nav.serviceWorker.addEventListener('controllerchange', () => put({ ready: true }));
  nav.serviceWorker.ready.then(() => { if (nav.serviceWorker.controller) put({ ready: true }); }).catch(() => {});
}

/** The person tapped Update: applied only away from a capture or an export. */
export function applyUpdate(route: string): boolean {
  if (!handle || !canUpdateOn(route)) return false;
  handle.apply();
  return true;
}
