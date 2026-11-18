// S8 Check doubles: one pair per card, "Same item" (merge) or "Two items". Different prices or notes: the person picks.
import { useEffect, useState } from 'preact/hooks';
import { mergeRows } from '@shared/logic/aiChecks';
import { t, Button, Empty } from '../ui/parts';
import { TwoBoxes } from '../ui/art';
import { Thumb } from '../ui/thumb';
import { app, useApp, guarded, toast } from '../app/core';
import { go } from '../app/route';
import { money } from '../app/format';
import { pairsOf } from '../app/derive';
import type { Item } from '../data/repo';
import { capCount } from '@kit';

function PairCard({ a, b, onDone }: { a: Item; b: Item; onDone: (merged: boolean) => void }) {
  const priceDiff = a.price_state !== 'none' && b.price_state !== 'none' && (a.unit_price_minor !== b.unit_price_minor || a.est_low_minor !== b.est_low_minor);
  const noteDiff = !!a.damage_note && !!b.damage_note && a.damage_note !== b.damage_note;
  const allPhotos = [...new Set([...a.photo_ids, ...b.photo_ids])];
  const [price, setPrice] = useState<'a' | 'b' | null>(priceDiff ? null : 'a');
  const [note, setNote] = useState<'a' | 'b' | null>(noteDiff ? null : 'a');
  const [photos, setPhotos] = useState<string[]>(allPhotos.slice(0, 12));
  const ready = price && note && photos.length <= 12;

  const merge = async () => {
    const { keep, deleteId } = mergeRows(a, b);
    const pick = (w: 'a' | 'b' | null) => (w === 'b' ? b : a);
    const p = priceDiff ? pick(price) : keep;
    const merged: Partial<Item> = {
      qty: keep.qty, photo_ids: photos, age_years: keep.age_years, condition: keep.condition, brand_model: keep.brand_model,
      damage_note: noteDiff ? pick(note).damage_note : keep.damage_note,
      price_state: p.price_state, unit_price_minor: p.unit_price_minor, est_low_minor: p.est_low_minor, est_high_minor: p.est_high_minor, price_origin: p.price_origin, price_checked: p.price_checked,
    };
    const keepId = deleteId === a.id ? b.id : a.id;
    const gone = deleteId === a.id ? a : b;
    const before = app.state.snap.items.find((i) => i.id === keepId)!;
    await guarded(async () => { await app.repo.updateItem(keepId, merged); await app.repo.deleteItem(deleteId); });
    toast(t('list.merged'), t('common.undo'), async () => {
      const now = app.state.snap.items.find((i) => i.id === keepId);
      if (now) await app.repo.updateItem(keepId, { ...before, revision: now.revision, updated_at: now.updated_at } as Partial<Item>);
      await app.repo.addItem({ ...gone, id: undefined } as unknown as Item);
    });
    onDone(true);
  };
  const two = async () => {
    await guarded(() => app.repo.updateItem(a.id, { not_double_of: [...new Set([...a.not_double_of, b.id])].slice(0, 50) }));
    onDone(false);
  };
  const side = (x: Item, w: 'a' | 'b') => (
    <div class="card" data-side={w}>
      <div class="row-line"><Thumb photoId={x.photo_ids[0]} category={x.category} /><strong class="grow">{x.name}</strong><span class="mono">x{x.qty}</span></div>
      {priceDiff && <Button aria-pressed={price === w ? 'true' : 'false'} onClick={() => setPrice(w)}>{x.price_state === 'estimate' ? `${money(x.est_low_minor)} to ${money(x.est_high_minor)}` : money(x.unit_price_minor)}</Button>}
      {noteDiff && <Button aria-pressed={note === w ? 'true' : 'false'} onClick={() => setNote(w)}>{x.damage_note.slice(0, 60)}</Button>}
    </div>
  );
  return (
    <div class="stack" data-pair>
      <div class="two">{side(a, 'a')}{side(b, 'b')}</div>
      {priceDiff && !price && <p class="small">{t('doubles.pick_price')}</p>}
      {noteDiff && !note && <p class="small">{t('doubles.pick_note')}</p>}
      {allPhotos.length > 12 && (
        <div class="field"><span class="label">{t('doubles.pick_photos')} ({photos.length})</span>
          <div class="strip">{allPhotos.map((p) => (
            <button key={p} class="plainbtn" aria-pressed={photos.includes(p) ? 'true' : 'false'} onClick={() => setPhotos((ps) => (ps.includes(p) ? ps.filter((x) => x !== p) : [...ps, p]))}><Thumb photoId={p} /></button>
          ))}</div>
        </div>
      )}
      <div class="row-btns">
        <Button kind="main" disabled={!ready} onClick={merge}>{t('doubles.same')}</Button>
        <Button onClick={two}>{t('doubles.two')}</Button>
      </div>
    </div>
  );
}

export function Doubles() {
  const s = useApp();
  const pairs = pairsOf(s);
  const [start] = useState(pairs.length);
  const [merged, setMerged] = useState(0);
  useEffect(() => { app.telemetry.log('doubles_start', { pairs: capCount(start), merged: 0 }); }, []);
  const done = (m: boolean) => { const n = merged + (m ? 1 : 0); setMerged(n); if (pairs.length <= 1) { app.telemetry.log('doubles_end', { pairs: capCount(start), merged: capCount(n) }); go('list'); } };
  const first = pairs[0];
  return (
    <section data-screen="S8" class="stack">
      <Button small class="backbtn" onClick={() => go('list')}>{t('common.back')}</Button>
      <h1 class="title">{t('doubles.pairs', { n: pairs.length })}</h1>
      {first ? <PairCard key={`${first[0].id}-${first[1].id}`} a={first[0]} b={first[1]} onDone={done} /> : (
        <Empty art={<TwoBoxes />} line={t('doubles.empty')}><Button onClick={() => go('list')}>{t('common.done')}</Button></Empty>
      )}
    </section>
  );
}
