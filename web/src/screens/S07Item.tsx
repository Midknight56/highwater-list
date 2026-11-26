// S7 Item: see and fix one item. "item/new?room=<id>" opens it empty (By hand). A draft survives the tab going away.
import { useEffect, useRef, useState } from 'preact/hooks';
import { msBucket } from '@kit';
import labels from '@shared/tables/labels.json';
import { mid } from '@shared/logic/totals';
import { LINE_MAX } from '@shared/logic/money';
import { t, Button, Field, Seg, Sheet, Reading, SourceChip, BottomAction, type ChipSource, Select } from '../ui/parts';
import { Icon, ScreenHead } from '../ui/frame';
import { Camera } from '../ui/art';
import { Thumb } from '../ui/thumb';
import { app, useApp, guarded, refreshPhotos } from '../app/core';
import { act } from '../app/act';
import { go } from '../app/route';
import { money, parseAmount, plain } from '../app/format';
import { blankItem, type Item } from '../data/repo';
import { savePhoto } from '../data/photos';
import { writeNote } from '../ai/features';
import { logWhy } from '../app/events';
import { ModelMissing } from '../ui/modelCard';

interface Draft { item: Item; priceText: string; ageText: string; qtyText: string; paidText: string; noteSide: ChipSource; noteRead: boolean }

const draftKey = (id: string) => `draft:${id}`;

export function ItemScreen({ id, roomId }: { id: string; roomId: string | null }) {
  const s = useApp();
  const isNew = id === 'new';
  const saved = isNew ? null : s.snap.items.find((i) => i.id === id) ?? null;
  const backTo = () => go(`room/${saved?.room_id ?? roomId ?? s.snap.rooms[0]?.id ?? ''}`);
  const start = (): Draft => {
    const item = saved ?? blankItem(roomId ?? s.snap.rooms[0]!.id, new Date().toISOString(), crypto.randomUUID());
    return { item, priceText: item.price_state === 'confirmed' ? plain(item.unit_price_minor) : '', ageText: item.age_years == null ? '' : String(item.age_years), qtyText: String(item.qty), paidText: plain(item.insurer_paid_minor), noteSide: null, noteRead: true };
  };
  const [d, setD] = useState<Draft>(start);
  const [dirty, setDirty] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const [asking, setAsking] = useState(false);
  const [words, setWords] = useState('');
  const [noting, setNoting] = useState(false);
  const [noteTimedOut, setNoteTimedOut] = useState(false);
  const stop = useRef<AbortController | null>(null);
  const noteField = useRef<HTMLTextAreaElement>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  // Restore a draft kept when the tab went to the background.
  useEffect(() => {
    app.store.get<Draft>('private', draftKey(id)).then((dr) => { if (dr && (isNew || dr.item.revision === saved?.revision)) { setD(dr); setDirty(true); } });
    const keepDraft = () => { if (document.visibilityState === 'hidden' && dirtyRef.current) app.store.put('private', draftKey(id), dRef.current); };
    document.addEventListener('visibilitychange', keepDraft);
    return () => document.removeEventListener('visibilitychange', keepDraft);
  }, [id]);
  const dRef = useRef(d); dRef.current = d;
  const dirtyRef = useRef(dirty); dirtyRef.current = dirty;

  if (!isNew && !saved) { go('list', true); return null; }
  const it = d.item;
  const set = (patch: Partial<Item>, extra: Partial<Draft> = {}) => { setD((x) => ({ ...x, ...extra, item: { ...x.item, ...patch } })); setDirty(true); };

  const qty = Number(d.qtyText);
  // Minus and plus step the quantity by one, between 1 and 999 (the box still takes typing).
  const bump = (n: number) => { setD((x) => ({ ...x, qtyText: String(Math.min(999, Math.max(1, (Number(x.qtyText) || 1) + n))) })); setDirty(true); };
  const qtyErr = !/^\d+$/.test(d.qtyText) || qty < 1 || qty > 999 ? t('item.qty_error') : null;
  const ageErr = d.ageText !== '' && (!/^\d+$/.test(d.ageText) || Number(d.ageText) > 99) ? t('item.age_error') : null;
  const priceParse = d.priceText.trim() ? parseAmount(d.priceText) : null;
  const priceErr = priceParse && !priceParse.ok ? (priceParse.reason === 'cap' ? t('item.price_cap') : t('item.price_error')) : priceParse?.ok && priceParse.minor <= 0 ? t('item.price_error') : null;
  const paidParse = d.paidText.trim() ? parseAmount(d.paidText, LINE_MAX) : null;
  const paidErr = paidParse && !paidParse.ok ? t('item.price_error') : null;
  const nameErr = !it.name.trim() ? t('item.name_error') : null;
  const stateErr = it.confirmed && !it.damage_state ? t('item.state_error') : null;
  const err = nameErr ?? qtyErr ?? ageErr ?? priceErr ?? paidErr ?? stateErr ?? (!d.noteRead ? t('item.read_note') : null);

  const typedPrice = priceParse?.ok ? priceParse.minor : null;
  const priceTyped = typedPrice != null && (it.price_state !== 'confirmed' || typedPrice !== it.unit_price_minor);
  const unit = typedPrice ?? (it.price_state === 'confirmed' ? it.unit_price_minor : null);

  const save = async () => {
    if (err) return false;
    let patch: Partial<Item> = {
      name: it.name.trim().slice(0, 80), brand_model: it.brand_model.trim().slice(0, 80), qty, room_id: it.room_id, category: it.category,
      age_years: d.ageText === '' ? null : Number(d.ageText), condition: it.condition, damage_state: it.damage_state, damage_note: it.damage_note.slice(0, 400),
      photo_ids: it.photo_ids, insurer_paid_minor: paidParse?.ok ? paidParse.minor : null,
      price_state: it.price_state, unit_price_minor: it.unit_price_minor, est_low_minor: it.est_low_minor, est_high_minor: it.est_high_minor, price_origin: it.price_origin, price_checked: it.price_checked,
    };
    if (priceTyped) patch = { ...patch, price_state: 'confirmed', unit_price_minor: typedPrice, price_origin: 'typed', price_checked: true, est_low_minor: null, est_high_minor: null };
    else if (!d.priceText.trim() && it.price_origin === 'typed') patch = { ...patch, price_state: 'none', unit_price_minor: null, price_origin: 'none', price_checked: false };
    const ok = await act('item_change', { action: isNew ? 'manual' : 'edit', made_by: isNew ? 'manual' : it.made_by }, async () => {
      if (isNew) await app.repo.addItem({ ...patch, room_id: it.room_id, made_by: 'manual', source: 'typed', confirmed: true });
      else await app.repo.updateItem(it.id, patch);
      return true;
    });
    if (!ok) return false;
    await app.store.del('private', draftKey(id));
    app.telemetry.log('item_edit', { made_by: isNew ? 'manual' : it.made_by });
    setDirty(false);
    return true;
  };

  const leave = () => (dirty ? setLeaving(true) : backTo());
  const del = async () => {
    await act('item_change', { action: 'delete', made_by: it.made_by }, () => app.repo.deleteItem(it.id));
    await app.store.del('private', draftKey(id));
    app.telemetry.log('item_delete', { made_by: it.made_by });
    backTo();
  };

  const note = async () => {
    if (!words.trim()) return;
    setNoteTimedOut(false);
    setNoting(true);
    stop.current = new AbortController();
    app.telemetry.log('note_write_start');
    const t0 = Date.now();
    const out = await writeNote({ ...it, name: it.name || 'item' }, words, stop.current.signal);
    setNoting(false);
    setNoteTimedOut(out.why === 'device_timeout');
    logWhy('f3', (out as { why?: string }).why);
    app.telemetry.log('note_write_end', { source: out.side ?? 'builtin', ms: msBucket(Date.now() - t0), ok: out.side ? '1' : '0' });
    set({ damage_note: out.text }, { noteSide: out.side, noteRead: !out.side });
  };

  const addPhoto = async (f: File) => {
    const meta = await act('photo_action', { action: 'attach' }, () => savePhoto(app.store, f, it.room_id, new Date().toISOString()));
    if (!meta) return;
    await refreshPhotos();
    if (it.photo_ids.length < 12) set({ photo_ids: [...it.photo_ids, meta.id] });
  };

  return (
    <section data-screen="S7" class="stack">
      <ScreenHead title={t('item.title')} back={leave} task />
      {!isNew && it.source !== 'typed' && it.source !== 'builtin' && <div class="row-line"><SourceChip source={it.source as ChipSource} /></div>}
      <div class="field"><span class="label">{t('item.photos')}</span>
        {it.photo_ids.length < 12 && (
          <button type="button" class="photo-slot" data-photo-slot onClick={() => fileRef.current?.click()}><Camera />{t('item.add_photo')}</button>
        )}
        {it.photo_ids.length > 0 && <div class="strip">
          {it.photo_ids.map((p) => (
            <span key={p} class="strip-item">
              <button class="plainbtn" aria-label={t('viewer.title')} onClick={() => go(`photo/${p}`)}><Thumb photoId={p} category={it.category} big /></button>
              <Button small aria-label={t('viewer.unlink')} onClick={() => set({ photo_ids: it.photo_ids.filter((x) => x !== p) })}>x</Button>
            </span>
          ))}
        </div>}
        <input ref={fileRef} type="file" accept="image/jpeg,image/png" class="sr-only" tabIndex={-1} aria-hidden="true" onChange={(e) => { const f = e.currentTarget.files?.[0]; if (f) addPhoto(f); }} />
      </div>
      <Field id="iname" label={t('item.name')} error={it.name || dirty ? nameErr : null}>
        <input id="iname" class="input" maxLength={80} value={it.name} aria-invalid={nameErr && dirty ? 'true' : 'false'} onInput={(e) => set({ name: e.currentTarget.value })} />
      </Field>
      <Field id="ibrand" label={t('item.brand')}>
        <input id="ibrand" class="input" maxLength={80} value={it.brand_model} onInput={(e) => set({ brand_model: e.currentTarget.value })} />
      </Field>
      <div class="two">
        <Field id="iqty" label={t('item.qty')} error={qtyErr}>
          <div class="stepper">
            <Button aria-label={`${t('item.qty')}: -1`} disabled={!(qty > 1)} onClick={() => bump(-1)}><Icon name="remove" /></Button>
            <input id="iqty" class="input" inputMode="numeric" value={d.qtyText} aria-invalid={qtyErr ? 'true' : 'false'} onInput={(e) => { setD((x) => ({ ...x, qtyText: e.currentTarget.value })); setDirty(true); }} />
            <Button aria-label={`${t('item.qty')}: +1`} disabled={!(qty < 999)} onClick={() => bump(1)}><Icon name="add" /></Button>
          </div>
        </Field>
        <Field id="iage" label={t('item.age')} error={ageErr}>
          <input id="iage" class="input" inputMode="numeric" value={d.ageText} aria-invalid={ageErr ? 'true' : 'false'} onInput={(e) => { setD((x) => ({ ...x, ageText: e.currentTarget.value })); setDirty(true); }} />
        </Field>
      </div>
      <div class="two">
        <Field id="iroom" label={t('item.room')}>
          <Select id="iroom" value={it.room_id} onChange={(e) => set({ room_id: e.currentTarget.value })}>
            {s.snap.rooms.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}
          </Select>
        </Field>
        <Field id="icat" label={t('item.category')}>
          <Select id="icat" value={it.category} onChange={(e) => set({ category: e.currentTarget.value })}>
            {Object.entries(labels.category).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </Select>
        </Field>
      </div>
      <div class="field"><span class="label">{t('item.condition')}</span>
        <Seg label={t('item.condition')} options={Object.entries(labels.condition) as Array<[NonNullable<Item['condition']>, string]>} value={it.condition} onChange={(v) => set({ condition: v })} />
      </div>
      <div class="field"><span class="label">{t('item.state')}</span>
        <Seg label={t('item.state')} options={Object.entries(labels.damage_state) as Array<[NonNullable<Item['damage_state']>, string]>} value={it.damage_state} onChange={(v) => set({ damage_state: v })} />
        {stateErr && dirty && <span class="err" role="alert">{stateErr}</span>}
      </div>

      {it.price_state === 'estimate' && it.est_low_minor != null && it.est_high_minor != null && !priceTyped && (
        <div class="card" data-estimate>
          <span>{t('item.suggested', { low: money(it.est_low_minor), high: money(it.est_high_minor) })}</span>
          <SourceChip source={it.price_origin === 'cloud_estimate' ? 'cloud' : 'device'} />
          <div class="row-btns">
            <Button onClick={() => set({ price_state: 'confirmed', unit_price_minor: mid(it.est_low_minor!, it.est_high_minor!), price_checked: false })}>{t('item.use', { amount: money(mid(it.est_low_minor, it.est_high_minor)) })}</Button>
            <Button onClick={() => document.getElementById('iprice')?.focus()}>{t('item.type_own')}</Button>
          </div>
        </div>
      )}
      {it.price_state === 'confirmed' && it.price_origin !== 'typed' && !priceTyped && (
        <div class="card" data-accepted>
          <span>{t('item.accepted')}: <span class="mono">{money(it.unit_price_minor)}</span></span>
          {!it.price_checked ? <Button onClick={() => set({ price_checked: true })}>{t('item.i_checked')}</Button> : <span class="small">{t('item.i_checked')}</span>}
        </div>
      )}
      <Field id="iprice" label={t('item.price')} error={priceErr} hint={unit != null && !qtyErr ? t('item.line_total', { amount: money(unit * qty) }) : undefined}>
        <input id="iprice" class="input mono" inputMode="decimal" value={d.priceText} aria-invalid={priceErr ? 'true' : 'false'} onInput={(e) => { setD((x) => ({ ...x, priceText: e.currentTarget.value })); setDirty(true); }} />
      </Field>

      <Field id="inote" label={t('item.note')} hint={!d.noteRead ? t('item.read_note') : undefined}>
        <textarea ref={noteField} id="inote" class="input" maxLength={400} value={it.damage_note} onInput={(e) => set({ damage_note: e.currentTarget.value }, { noteRead: true, noteSide: null })} />
      </Field>
      {noteTimedOut && <p class="err" role="alert">{t('err.device_timeout')}</p>}
      {d.noteSide && <div class="row-line"><SourceChip source={d.noteSide} />{!d.noteRead && <Button small onClick={() => setD((x) => ({ ...x, noteRead: true }))}>{t('page.looks_right')}</Button>}</div>}
      {noting ? <Reading word="common.writing" onStop={() => stop.current?.abort()} /> : (
        <div class="row-line">
          <input class="input grow" aria-label={t('item.note_words')} placeholder={t('item.note_words')} maxLength={200} value={words} onInput={(e) => setWords(e.currentTarget.value)} />
          {s.gate.kind === 'available' && <Button disabled={!words.trim()} onClick={note}>{t('item.write_it')}</Button>}
        </div>
      )}
      {/* The form opened to type a new item by hand says nothing about the model until there are words to write from. */}
      {(!isNew || !!words.trim()) && <ModelMissing onType={() => noteField.current?.focus()} onCloud={note} cloudDisabled={!words.trim() || noting} />}

      <Field id="ipaid" label={t('item.paid')} error={paidErr}>
        <input id="ipaid" class="input mono" inputMode="decimal" value={d.paidText} onInput={(e) => { setD((x) => ({ ...x, paidText: e.currentTarget.value })); setDirty(true); }} />
      </Field>

      {err && dirty && <p class="err" role="alert" data-save-reason>{err}</p>}
      <BottomAction>
        <Button kind="main" disabled={!!err} onClick={async () => { if (await save()) backTo(); }}>{t('common.save')}</Button>
        {!isNew && <Button kind="danger" onClick={() => setAsking(true)}>{t('common.delete')}</Button>}
      </BottomAction>
      {asking && (
        <Sheet title={t('room.delete_item', { name: it.name })} onClose={() => setAsking(false)}>
          <div class="row-btns"><Button kind="danger" onClick={del}>{t('common.delete')}</Button><Button onClick={() => setAsking(false)}>{t('common.cancel')}</Button></div>
        </Sheet>
      )}
      {leaving && (
        <Sheet title={t('item.unsaved')} onClose={() => setLeaving(false)}>
          <div class="row-btns">
            <Button kind="main" disabled={!!err} onClick={async () => { if (await save()) backTo(); }}>{t('common.save')}</Button>
            <Button onClick={async () => { await app.store.del('private', draftKey(id)); setDirty(false); backTo(); }}>{t('common.discard')}</Button>
            <Button onClick={() => setLeaving(false)}>{t('common.keep_editing')}</Button>
          </div>
        </Sheet>
      )}
    </section>
  );
}
