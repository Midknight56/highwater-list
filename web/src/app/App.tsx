// The shell (3b): top bar with the mark, signal chip and sync chip; the tab bar or left rail; the screen; and the
// sheets that can open over any screen (What goes up, conflicts, the toast, the storage error).
import { useEffect, useState } from 'preact/hooks';
import { useApp, set, app } from './core';
import { useRoute, go, tabOf, routeFor, type Route } from './route';
import { t, Button, Toast, Sheet, Waterline } from '../ui/parts';
import { useMedia } from '../ui/theme';
import { Mark } from '../ui/art';
import { useBarHeight, useLoose } from '../ui/fit';
import appInfo from '@shared/tables/app.json';
import { Tour } from '../screens/S01Tour';
import { Setup } from '../screens/S02Setup';
import { List } from '../screens/S03List';
import { RoomScreen } from '../screens/S04Room';
import { PhotoCapture } from '../screens/S05Photo';
import { ItemScreen } from '../screens/S07Item';
import { Doubles } from '../screens/S08Doubles';
import { Prices } from '../screens/S10Prices';
import { Policy } from '../screens/S11Policy';
import { PageScreen } from '../screens/S12Page';
import { BookletScreen } from '../screens/S13Booklet';
import { CardScreen } from '../screens/S14Card';
import { Send } from '../screens/S15Send';
import { LetterScreen } from '../screens/S16Letter';
import { ExportScreen } from '../screens/S17Export';
import { Offer } from '../screens/S18Offer';
import { More } from '../screens/S19More';
import { ModelScreen } from '../screens/S20Model';
import { WhatGoesUp, UpLog } from '../screens/S21Up';
import { Ledger } from '../screens/S22Ledger';
import { About } from '../screens/S23About';
import { PhotoViewer } from '../screens/S24Photo';
import { Conflicts } from '../screens/Conflicts';

function useNarrow() {
  return useMedia('narrow');
}

function TopBar() {
  const s = useApp();
  const narrow = useNarrow();
  const top = useLoose<HTMLElement>(1 / 5);
  const [status, setStatus] = useState(false);
  const signal = s.online ? <span class="chip plain" data-chip="signal">{t('chip.online')}</span> : <span class="chip wait" data-chip="signal">{t('chip.offline')}</span>;
  const syncWord = !s.consent.sync_on || s.account === 'none' ? (s.waiting > 0 && s.consent.sync_on ? t('chip.waiting', { n: s.waiting }) : t('chip.saved_here'))
    : s.waiting > 0 ? t('chip.waiting', { n: s.waiting }) : t('chip.synced');
  return (
    <header class="topbar" ref={top}>
      <div class="mark" aria-label={appInfo.app_name}>
        <span class="mark-row"><Mark /> {narrow ? '' : appInfo.app_name}</span>
        <Waterline />
      </div>
      {narrow ? (
        <button class="chip plain" onClick={() => setStatus(true)} aria-label={t('chip.status')} data-chip="status">{s.online ? t('chip.online') : t('chip.offline')} · {syncWord}</button>
      ) : (
        <>
          {signal}
          <button class="chip plain" data-chip="sync" onClick={() => go('ledger')}>{syncWord}</button>
        </>
      )}
      {status && (
        <Sheet title={t('chip.status')} onClose={() => setStatus(false)}>
          <div class="row-btns">{signal}</div>
          <Button onClick={() => { setStatus(false); go('ledger'); }}>{syncWord}</Button>
        </Sheet>
      )}
    </header>
  );
}

const TABS: Array<['list' | 'policy' | 'send' | 'more', string]> = [['list', 'tab.list'], ['policy', 'tab.policy'], ['send', 'tab.send'], ['more', 'tab.more']];

function TabBar({ current }: { current: string }) {
  const bar = useBarHeight<HTMLElement>('--tab-h');
  return (
    <nav class="tabbar" ref={bar} aria-label={t('nav.tabs')}>
      {TABS.map(([k, label]) => (
        <button key={k} class="tab" aria-current={current === k ? 'page' : undefined} onClick={() => go(k)}>{t(label)}</button>
      ))}
    </nav>
  );
}

function ModelBar() {
  const s = useApp();
  if (s.gate.kind !== 'downloading') return null;
  return <div class="dlbar" role="status">{t('gate.bar', { pct: Math.round(s.gate.progress * 100) })}</div>;
}

const FULL = new Set(['tour', 'setup', 'capture', 'item', 'photo']);

function Screen({ r }: { r: Route }) {
  switch (r.name) {
    case 'tour': return <Tour />;
    case 'setup': return <Setup />;
    case 'list': return <List />;
    case 'room': return <RoomScreen id={r.id!} sheet={r.q.get('sheet')} />;
    case 'capture': return <PhotoCapture roomId={r.id!} />;
    case 'item': return <ItemScreen id={r.id!} roomId={r.q.get('room')} />;
    case 'doubles': return <Doubles />;
    case 'prices': return <Prices roomId={r.id ?? null} />;
    case 'policy': return <Policy />;
    case 'page': return <PageScreen />;
    case 'booklet': return <BookletScreen />;
    case 'card': return <CardScreen id={r.id!} kind={r.q.get('kind')} />;
    case 'send': return <Send />;
    case 'letter': return <LetterScreen />;
    case 'export': return <ExportScreen />;
    case 'offer': return <Offer />;
    case 'more': return <More sheet={r.q.get('sheet')} />;
    case 'model': return <ModelScreen />;
    case 'up': return <UpLog />;
    case 'ledger': return <Ledger />;
    case 'about': return <About />;
    case 'photo': return <PhotoViewer id={r.id!} />;
    default: return <List />;
  }
}

export function App() {
  const s = useApp();
  const r = useRoute();
  useEffect(() => {
    const to = routeFor({ hasClaim: !!s.snap.claim, tourDone: s.prefs.tour_done, route: r.name });
    if (to) go(to, true);
  }, [s.snap.claim, r.name]);
  const full = FULL.has(r.name);
  return (
    <div class="shell">
      {!full && <TabBar current={tabOf(r.name)} />}
      <div class="main">
        <TopBar />
        <ModelBar />
        {s.storageError && <div class="dlbar err" role="alert">{t('common.storage_full')}</div>}
        <main class="content" style={full ? { paddingBottom: 'var(--edge)' } : undefined}>
          <Screen r={r} />
        </main>
      </div>
      {s.ask && <WhatGoesUp req={s.ask} />}
      {s.conflicts.some((c) => c.change.state === 'conflict') && <Conflicts />}
      {s.toast && <Toast text={s.toast.text} action={s.toast.action} onAction={s.toast.onAction} onDone={() => set({ toast: null })} />}
    </div>
  );
}

export { app };
