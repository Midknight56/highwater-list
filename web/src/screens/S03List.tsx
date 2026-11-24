// S3 List (home): the hero number, bytes line, due line, the rooms, and the ways to add.
import { useEffect, useState } from 'preact/hooks';
import { t, Button, Sheet, Field, Empty } from '../ui/parts';
import { EmptyRoom } from '../ui/art';
import { Icon, ListCard } from '../ui/frame';
import labels from '@shared/tables/labels.json';
import { bytesText, bytesLine } from '@shared/logic/bytes';
import { app, useApp, guarded } from '../app/core';
import { act } from '../app/act';
import { go } from '../app/route';
import { money, claimTotals } from '../app/format';
import { proofDue, pairsOf, keptPhotoBytes, roomStats } from '../app/derive';
import { RoomScreen } from './S04Room';
import { useMedia } from '../ui/theme';

/** The room's icon: the board draws these five; any other kind takes the first. */
const ROOM_ICON: Record<string, string> = { living_room: 'weekend', kitchen: 'kitchen', bedroom: 'bed', bathroom: 'bathtub', office: 'desk' };

export function useWide() {
  return useMedia('wide');
}

export function Hero() {
  useApp();
  const tot = claimTotals();
  const pct = Math.round(tot.fill * 100);
  return (
    <div class="hero" data-hero data-fill={pct}>
      <svg class="wave" viewBox="0 0 240 10" preserveAspectRatio="none" aria-hidden="true"><path d="M0 5 q15 -5 30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0" fill="none" stroke="currentColor" stroke-width="3" /></svg>
      <div class="inner">
        <div class="big mono" data-total="items">{tot.items === 1 ? t('list.item_one') : t('list.items', { n: tot.items })}</div>
        <div class="mono" data-total="documented">{t('list.documented', { amount: money(tot.documented) })}</div>
        <div class="small">{t('list.checked', { a: tot.checked, b: tot.items })}</div>
        {tot.estimates > 0 && <div class="hero-estimate" data-total="estimated"><Icon name="error" />{t('list.estimated', { amount: money(tot.estimated) })}</div>}
      </div>
    </div>
  );
}

export function BytesLine() {
  const s = useApp();
  const [sent, setSent] = useState(0);
  useEffect(() => { app.hybrid.ledger.bytesUp().then(setSent); }, [s.waiting, s.jobs.length, s.ask]);
  return (
    <button class="linkline small" data-bytes onClick={() => go('up?tab=model')}>
      <Icon name="mobile" />
      <span>{(() => { const l = bytesLine(sent, keptPhotoBytes(s)); return t(l.key, l.vars); })()}</span>
    </button>
  );
}

function AddRoom({ onClose }: { onClose: () => void }) {
  const [name, setName] = useState('');
  const [kind, setKind] = useState('other');
  const ok = name.trim().length > 0 && name.trim().length <= 40;
  const add = async () => {
    if (!ok) return;
    const r = await act('room_change', { action: 'add' }, () => app.repo.addRoom(name.trim(), kind));
    if (!r) return;
    app.telemetry.log('room_add', { kind });
    onClose();
    go(`room/${r.id}`);
  };
  return (
    <Sheet title={t('list.add_room')} onClose={onClose}>
      <Field id="rname" label={t('list.room_name')}>
        <input id="rname" class="input" maxLength={40} value={name} onInput={(e) => setName(e.currentTarget.value)} onKeyDown={(e) => { if (e.key === 'Enter') add(); }} />
      </Field>
      <Field id="rkind" label={t('list.room_kind')}>
        <select id="rkind" class="input" value={kind} onChange={(e) => setKind(e.currentTarget.value)}>
          {Object.entries(labels.room_kind).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
      </Field>
      <Button kind="main" wide disabled={!ok} onClick={add}>{t('list.add_room')}</Button>
    </Sheet>
  );
}

export function List() {
  const s = useApp();
  const wide = useWide();
  const [adding, setAdding] = useState(false);
  const due = proofDue(s);
  const pairs = pairsOf(s).length;
  const rooms = s.snap.rooms;
  const firstRoom = (s.prefs.last_room_id && rooms.find((r) => r.id === s.prefs.last_room_id)) || rooms[0];
  const [picked, setPicked] = useState<string | null>(firstRoom?.id ?? null);
  const empty = s.snap.items.length === 0;
  const addItems = () => firstRoom && go(`room/${firstRoom.id}`);
  const openRoom = (id: string) => (wide ? setPicked(id) : go(`room/${id}`));

  const left = (
    <div class="stack">
      <Hero />
      <BytesLine />
      {due && <div class={`due ${due.tone}`} data-due={due.tone}><Icon name="event" />{t('list.due', { words: due.words })}</div>}
      {pairs > 0 && <Button small class="pill-btn" onClick={() => go('doubles')}><Icon name="content_copy" />{t('list.check_doubles')} ({pairs})</Button>}
      {empty ? (
        <Empty art={<EmptyRoom />} line={t('list.empty')}>
          <Button kind="main" wide onClick={addItems}>{t('list.add_items')}</Button>
        </Empty>
      ) : (
        <Button kind="main" wide onClick={addItems}>{t('list.add_items')}</Button>
      )}
      <ListCard>
        {rooms.map((r) => {
          const st = roomStats(s, r.id);
          return (
            <div role="listitem" class="list-item" key={r.id}>
              <button class="list-row" data-room={r.id} aria-current={wide && picked === r.id ? 'true' : undefined} onClick={() => openRoom(r.id)}>
                <Icon name={ROOM_ICON[r.kind] ?? 'weekend'} class="row-lead room-tile" />
                <span class="row-body">
                  <span class="row-text"><span class="row-name">{r.name}</span><span class="row-sub">{st.count === 0 ? t('list.nothing_yet') : st.count === 1 ? t('list.item_one') : t('list.items', { n: st.count })}</span></span>
                  {st.count > 0 && <span class="row-value mono">{money(st.total)}</span>}
                </span>
                <Icon name="chevron_right" class="row-chevron" />
              </button>
            </div>
          );
        })}
      </ListCard>
      <Button wide onClick={() => setAdding(true)}>{t('list.add_room')}</Button>
      {adding && <AddRoom onClose={() => setAdding(false)} />}
    </div>
  );
  if (!wide) return <section data-screen="S3">{left}</section>;
  return (
    <section data-screen="S3" class="panes">
      <div class="pane-left">{left}</div>
      <div class="pane-right">{picked && rooms.some((r) => r.id === picked) ? <RoomScreen id={picked} embedded /> : null}</div>
    </section>
  );
}
