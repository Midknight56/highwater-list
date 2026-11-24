// The shell (3b): top bar with the mark, signal chip and sync chip; the tab bar or left rail; the screen; and the
// sheets that can open over any screen (What goes up, conflicts, the toast, the storage error).
import { useEffect } from 'preact/hooks';
import { useApp, set, app } from './core';
import { useRoute, go, tabOf, routeFor, type Route } from './route';
import { t, Toast } from '../ui/parts';
import { TopBar, TabBar, type Tab } from '../ui/frame';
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

// Icon names come from shared/tables/icons.json (tools/icons.mjs makes ui/icons.gen.ts).
const TABS: Tab[] = [
  { key: 'list', label: 'tab.list', icon: 'list_alt' }, { key: 'policy', label: 'tab.policy', icon: 'description' },
  { key: 'send', label: 'tab.send', icon: 'send' }, { key: 'more', label: 'tab.more', icon: 'more_horiz' },
];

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
      {!full && <TabBar tabs={TABS} current={tabOf(r.name)} />}
      <div class="main">
        <TopBar />
        <ModelBar />
        {s.storageError && <div class="dlbar err" role="alert">{t('common.storage_full')}</div>}
        <main class={full ? 'content full-content' : 'content'}>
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
