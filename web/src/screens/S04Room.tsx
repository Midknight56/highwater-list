// S4 Room: the rows in one room, the four ways to add, rename and delete.
import { useEffect, useRef, useState } from 'preact/hooks';
import { t, Button, Sheet, Field, Empty, SourceChip, PriceRows } from '../ui/parts';
import labels from '@shared/tables/labels.json';
import { roomStats } from '../app/derive';
import { EmptyRoom } from '../ui/art';
import { Thumb } from '../ui/thumb';
import { DamageSheet } from '../ui/review';
import { app, useApp, savePrefs, guarded, toast } from '../app/core';
import { act } from '../app/act';
import { go } from '../app/route';
import { money } from '../app/format';
import { rowValue } from '@shared/logic/totals';
import type { Item } from '../data/repo';
import { LineSheet } from './S06Line';
import { ElseSheet } from './S09Else';
import { ModelMissing } from '../ui/modelCard';
import { useLoose } from '../ui/fit';
import { Icon, ListCard, ScreenHead } from '../ui/frame';

function ItemRow({ item, onAsk }: { item: Item; onAsk: (i: Item) => void }) {
  const x0 = useRef(0);
  const [dx, setDx] = useState(0);
  // A row action that did not save keeps itself here; "Not saved, retry" runs it again (spec S4).
  const [retry, setRetry] = useState<(() => Promise<void>) | null>(null);
  const saved = async (run: () => Promise<boolean>) => { const again = async () => { if (await run()) setRetry(null); else setRetry(() => again); }; await again(); };
  const price = item.price_state === 'none' ? t('room.no_price') : money(rowValue(item));
  const [ask, setAsk] = useState(false);
  const keepAs = async (d: Item['damage_state']) => { setAsk(false); await saved(async () => { let ok = false; await act('item_change', { action: 'keep', made_by: item.made_by }, async () => { await app.repo.updateItem(item.id, { confirmed: true, damage_state: d }); ok = true; }); return ok; }); app.telemetry.log('item_keep', { made_by: item.made_by }); };
  const keep = () => (item.damage_state ? keepAs(item.damage_state) : setAsk(true));
  const drop = async () => { await saved(async () => { let ok = false; await act('item_change', { action: 'drop', made_by: item.made_by }, async () => { await app.repo.deleteItem(item.id); ok = true; }); return ok; }); app.telemetry.log('item_drop', { made_by: item.made_by }); };
  const chip = item.source === 'device' || item.source === 'cloud' ? item.source : null;
  // One meta line: the quantity, then the state and the category, from the shared labels.
  const L = labels as unknown as Record<string, Record<string, string> | undefined>;
  const meta = [item.qty > 1 ? `x${item.qty}` : '', item.damage_state ? L.damage_state?.[item.damage_state] ?? '' : '', L.category?.[item.category] ?? ''].filter(Boolean).join(' · ');
  return (
    <div role="listitem" class={`rowlink ${item.confirmed ? '' : 'dashed'}`} data-item={item.name} style={{ '--swipe': String(Math.min(0, Math.max(dx, -80))) }}
      onTouchStart={(e) => { x0.current = e.touches[0]!.clientX; }} onTouchMove={(e) => setDx(e.touches[0]!.clientX - x0.current)}
      onTouchEnd={() => { if (dx < -70) onAsk(item); setDx(0); }}>
      <Thumb photoId={item.photo_ids[0]} category={item.category} />
      <button class="grow plainbtn" onClick={() => go(`item/${item.id}`)}>
        <span class="item-main">
          <span class="stack-s"><strong>{item.name || '...'}</strong><span class="small">{meta}</span></span>
          <span class={item.price_state === 'none' ? 'value small' : 'value mono'}>{price}</span>
        </span>
        <Icon name="chevron_right" class="row-chevron" />
      </button>
      <SourceChip source={chip} />
      {!item.confirmed && (
        <span class="row-btns tight">
          <Button small kind="main" onClick={keep}>{t('common.keep')}</Button>
          <Button small onClick={drop}>{t('common.drop')}</Button>
        </span>
      )}
      {retry && <Button small class="err" data-retry onClick={() => { void retry(); }}>{t('common.not_saved')}</Button>}
      {ask && <DamageSheet onClose={() => setAsk(false)} onPick={keepAs} />}
    </div>
  );
}

function RoomHead({ id }: { id: string }) {
  const s = useApp();
  const room = s.snap.rooms.find((r) => r.id === id)!;
  const at = s.snap.rooms.findIndex((r) => r.id === id);
  const first = at === 0;
  const last = at === s.snap.rooms.length - 1;
  const [open, setOpen] = useState(false);
  const [name, setName] = useState(room.name);
  const [ask, setAsk] = useState(false);
  const [refused, setRefused] = useState<number | null>(null);
  const del = async () => {
    const r = await act('room_change', { action: 'delete' }, () => app.repo.deleteRoom(id), (x) => (x === 'ok' ? 'success' : 'blocked'));
    if (r && r !== 'ok') { setRefused(r.has); setAsk(false); return; }
    if (r === 'ok') { setOpen(false); go('list'); }
  };
  return (
    <>
      <button class="title plainbtn" data-room-head onClick={() => { setName(room.name); setRefused(null); setOpen(true); }}>{room.name}<Icon name="keyboard_arrow_down" /></button>
      {open && (
        <Sheet title={room.name} onClose={() => setOpen(false)}>
          <Field id="rn" label={t('room.rename')}>
            <input id="rn" class="input" maxLength={40} value={name} onInput={(e) => setName(e.currentTarget.value)} />
          </Field>
          <Button kind="main" wide disabled={!name.trim()} onClick={async () => { await act('room_change', { action: 'rename' }, () => app.repo.updateRoom(id, { name: name.trim() })); setOpen(false); }}>{t('common.save')}</Button>
          <div class="row-btns">
            <Button disabled={first} onClick={() => act('room_change', { action: 'move' }, () => app.repo.moveRoom(id, -1))}>{t('room.move_up')}</Button>
            <Button disabled={last} onClick={() => act('room_change', { action: 'move' }, () => app.repo.moveRoom(id, 1))}>{t('room.move_down')}</Button>
          </div>
          {refused != null && <p class="err" role="alert">{t('room.delete_refused', { n: refused })}</p>}
          {!ask ? <Button kind="danger" wide onClick={() => setAsk(true)}>{t('common.delete')}</Button> : (
            <div class="card">
              <span>{t('room.delete_ask', { name: room.name })}</span>
              <div class="row-btns"><Button kind="danger" onClick={del}>{t('common.delete')}</Button><Button onClick={() => setAsk(false)}>{t('common.cancel')}</Button></div>
            </div>
          )}
        </Sheet>
      )}
    </>
  );
}

export function AddBar({ id, big }: { id: string; big?: boolean }) {
  // Its own buttons, not the room it keeps for the tab bar, may take a third of the screen before it scrolls with the page.
  const bar = useLoose<HTMLDivElement>(1 / 3, '--tab-h');
  return (
    <div class={big ? 'addbar big' : 'addbar'} ref={bar} data-addbar>
      <Button onClick={() => go(`capture/${id}`)}><Icon name="photo_camera" />{t('room.photo')}</Button>
      <Button onClick={() => go(`room/${id}?sheet=line`)}><Icon name="keyboard" />{t('room.type')}</Button>
      <Button onClick={() => go(`room/${id}?sheet=else`)}><Icon name="help" />{t('room.what_else')}</Button>
      <Button onClick={() => go(`item/new?room=${id}`)}><Icon name="edit_note" />{t('room.by_hand')}</Button>
    </div>
  );
}

export function RoomScreen({ id, sheet, embedded }: { id: string; sheet?: string | null; embedded?: boolean }) {
  const s = useApp();
  const room = s.snap.rooms.find((r) => r.id === id);
  const [asking, setAsking] = useState<Item | null>(null);
  useEffect(() => { if (room && s.prefs.last_room_id !== id) savePrefs({ last_room_id: id }); }, [id]);
  if (!room) return <Empty art={<EmptyRoom />} line={t('list.nothing_yet')}><Button onClick={() => go('list')}>{t('common.back')}</Button></Empty>;
  const items = s.snap.items.filter((i) => i.room_id === id).sort((a, b) => (a.created_at < b.created_at ? 1 : -1));
  const proposals = items.filter((i) => !i.confirmed);
  const kept = items.filter((i) => i.confirmed);
  const needPrice = items.some((i) => i.confirmed && (i.price_state !== 'confirmed' || !i.price_checked));
  const close = () => go(embedded ? 'list' : `room/${id}`);
  const st = roomStats(s, id);
  const del = async (i: Item) => {
    await act('item_change', { action: 'delete', made_by: i.made_by }, () => app.repo.deleteItem(i.id));
    app.telemetry.log('item_delete', { made_by: i.made_by });
    setAsking(null);
    toast(t('common.delete'));
  };
  return (
    <section data-screen="S4" class="stack room-screen">
      {!embedded && <ScreenHead title={room.name} back={() => go('list')} />}
      <div class="row-line"><RoomHead id={id} />{needPrice && <Button small onClick={() => go(`prices/${id}`)}>{t('room.prices')}</Button>}</div>
      {/* Spec A 3a line 129, as iPhone S04Room.swift:85: the card scrolls with the room, above its rows. In the fixed add
          bar it was cut off. */}
      <ModelMissing onType={() => go(`item/new?room=${id}`)} onCloud={() => go(`room/${id}?sheet=line`)} />
      {items.length === 0 ? (
        <Empty art={<EmptyRoom />} line={t('room.empty')}><AddBar id={id} big /></Empty>
      ) : (
        <>
          <div class="section-head"><span class="count">{st.count === 1 ? t('list.item_one') : t('list.items', { n: st.count })}</span></div>
          {/* The model's proposals come first, dashed; the kept rows are one grouped list. */}
          {proposals.length > 0 && <div class="proposals" role="list">{proposals.map((i) => <ItemRow key={i.id} item={i} onAsk={setAsking} />)}</div>}
          {kept.length > 0 && <ListCard>{kept.map((i) => <ItemRow key={i.id} item={i} onAsk={setAsking} />)}</ListCard>}
          {st.count > 0 && <PriceRows rows={[]} total={[room.name, money(st.total)]} />}
          <AddBar id={id} />
        </>
      )}
      {asking && (
        <Sheet title={t('room.delete_item', { name: asking.name })} onClose={() => setAsking(null)}>
          <div class="row-btns"><Button kind="danger" onClick={() => del(asking)}>{t('common.delete')}</Button><Button onClick={() => setAsking(null)}>{t('common.cancel')}</Button></div>
        </Sheet>
      )}
      {sheet === 'line' && <LineSheet roomId={id} onClose={close} />}
      {sheet === 'else' && <ElseSheet roomId={id} onClose={close} />}
    </section>
  );
}
