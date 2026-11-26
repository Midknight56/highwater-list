// S5 Photo capture and review: one photo in (saved at once as evidence), rows out, each kept by the person.
import { useEffect, useRef, useState } from 'preact/hooks';
import { msBucket, capCount } from '@kit';
import { t, Button, Reading } from '../ui/parts';
import { ReviewRows, DamageSheet, type Proposal } from '../ui/review';
import { ReadModelCard, WaitCard, gateReason, useImageModelGate } from '../ui/modelCard';
import { app, useApp, guarded, refreshPhotos, askUp, cloudOpen } from '../app/core';
import { act } from '../app/act';
import { go } from '../app/route';
import { savePhoto, jpegCopy, cropJpeg, blobBase64, type PhotoMeta } from '../data/photos';
import { readPhoto, photoInput } from '../ai/features';
import { useBlobUrl } from '../ui/thumb';
import type { Item } from '../data/repo';
import { logWhy } from '../app/events';

type Step = 'get' | 'read' | 'review' | 'saved' | 'crop';
const OK_TYPES = ['image/jpeg', 'image/png'];

function Crop({ photo, onDone, onCancel }: { photo: PhotoMeta; onDone: (box: { x: number; y: number; w: number; h: number }) => void; onCancel: () => void }) {
  const url = useBlobUrl(photo.file);
  const [box, setBox] = useState({ x: 0.1, y: 0.1, w: 0.8, h: 0.8 });
  const start = useRef<{ x: number; y: number } | null>(null);
  const ref = useRef<HTMLDivElement>(null);
  const at = (e: PointerEvent) => { const r = ref.current!.getBoundingClientRect(); return { x: Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, (e.clientY - r.top) / r.height)) }; };
  return (
    <div class="stack" data-step="crop">
      <h2 class="title">{t('photo.crop_title')}</h2>
      <p class="small">{t('photo.crop_line')}</p>
      <div class="cropbox" ref={ref} style={{ '--ratio': `${photo.width} / ${photo.height}` }}
        onPointerDown={(e) => { start.current = at(e); (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId); }}
        onPointerMove={(e) => { if (!start.current) return; const p = at(e); const s = start.current; setBox({ x: Math.min(s.x, p.x), y: Math.min(s.y, p.y), w: Math.max(0.05, Math.abs(p.x - s.x)), h: Math.max(0.05, Math.abs(p.y - s.y)) }); }}
        onPointerUp={() => { start.current = null; }}>
        {url && <img src={url} alt="" draggable={false} />}
        <div class="cropsel" style={{ '--x': `${box.x * 100}%`, '--y': `${box.y * 100}%`, '--w': `${box.w * 100}%`, '--h': `${box.h * 100}%` }} />
      </div>
      <div class="row-btns">
        <Button kind="main" onClick={() => onDone({ x: box.x * photo.width, y: box.y * photo.height, w: box.w * photo.width, h: box.h * photo.height })}>{t('common.next')}</Button>
        <Button onClick={onCancel}>{t('common.cancel')}</Button>
      </div>
    </div>
  );
}

export function PhotoCapture({ roomId }: { roomId: string }) {
  const s = useApp();
  const model = useImageModelGate();
  const cloudAvailable = s.online && cloudOpen();
  const room = s.snap.rooms.find((r) => r.id === roomId);
  const [step, setStep] = useState<Step>('get');
  const [photo, setPhoto] = useState<PhotoMeta | null>(null);
  const [rows, setRows] = useState<Proposal[]>([]);
  const [cut, setCut] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [wait, setWait] = useState<number | null>(null);
  const [damage, setDamage] = useState<Item['damage_state']>(null);
  const [askDamage, setAskDamage] = useState<string[] | null>(null);
  const stop = useRef<AbortController | null>(null);
  const take = useRef<HTMLInputElement>(null);
  const pick = useRef<HTMLInputElement>(null);
  const url = useBlobUrl(photo?.file);

  useEffect(() => {
    const over = (e: DragEvent) => { e.preventDefault(); };
    const drop = (e: DragEvent) => { e.preventDefault(); const f = e.dataTransfer?.files?.[0]; if (f && step === 'get') got(f); };
    window.addEventListener('dragover', over); window.addEventListener('drop', drop);
    return () => { window.removeEventListener('dragover', over); window.removeEventListener('drop', drop); };
  }, [step]);

  if (!room) { go('list', true); return null; }

  async function got(file: File) {
    setErr(null);
    if (!OK_TYPES.includes(file.type) && !/heic|heif/.test(file.type)) { setErr(t('photo.wrong_type')); return; }
    const meta = await guarded(() => savePhoto(app.store, file, roomId, new Date().toISOString()));
    if (!meta) return;
    setPhoto(meta);
    await refreshPhotos();
    const device = (await model.check()).kind === 'available';
    if (!device) { setStep('saved'); return; }
    await read(file, meta, false);
  }

  async function read(src: Blob, meta: PhotoMeta, cloud: boolean, preMade?: { base64: string; bytes: number }) {
    setStep('read');
    stop.current = new AbortController();
    app.telemetry.log('photo_read_start');
    const t0 = Date.now();
    let input = preMade;
    if (!input) { const copy = await jpegCopy(src, 1024, 0.8); input = { base64: await blobBase64(copy.blob), bytes: copy.blob.size }; }
    const out = await readPhoto(input.base64, input.bytes, room!.kind, { cloud, signal: stop.current.signal });
    logWhy('f1', (out as { why?: string }).why);
    app.telemetry.log('photo_read_end', { source: out.side === 'cloud' ? 'cloud' : out.side === 'device' ? 'device' : 'none', rows: capCount(out.rows.length), ms: msBucket(Date.now() - t0), ok: out.why ? '0' : '1' });
    if (out.why === 'quota') { setWait(Date.now() + 3_600_000); setStep('saved'); return; }
    if (out.why) {
      if (out.gate) model.update(out.gate);
      else if (out.why === 'no_model' && !cloud) void model.check();
      if (out.why !== 'stopped' && out.why !== 'no_model') setErr(t('photo.error'));
      setStep('saved');
      return;
    }
    setCut(out.cut);
    setRows(out.rows.map((r, i) => ({ key: `${meta.id}-${cloud ? 'c' : 'd'}-${i}`, name: r.name, qty: r.qty, cat: r.cat, side: out.side, state: 'open' })));
    setStep('review');
  }

  async function sendCrop(box: { x: number; y: number; w: number; h: number }) {
    const blob = await app.store.get<Blob>('blobs', photo!.original_file);
    if (!blob) return;
    const crop = await cropJpeg(blob, box, 1024);
    const base64 = await blobBase64(crop.blob);
    const shown = URL.createObjectURL(crop.blob);
    const { prompt, attachments } = photoInput(base64, crop.blob.size, room!.kind);
    app.telemetry.log('crop_review_start');
    const d = await askUp(app.hybrid.router.describe('F1_photo', { prompt, attachments }), { url: shown, width: crop.width, height: crop.height });
    URL.revokeObjectURL(shown);
    app.telemetry.log('crop_review_end', { result: d === 'send' ? 'send' : 'not_now' });
    if (d !== 'send') { setStep('saved'); return; }
    const meta = { ...photo!, shared_crop: true };
    await app.store.put('private', `photo:${meta.id}`, meta);
    setPhoto(meta);
    await refreshPhotos();
    await read(crop.blob, meta, true, { base64, bytes: crop.blob.size });
  }

  async function keepRows(keys: string[], state: Item['damage_state']) {
    for (const key of keys) {
      const p = rows.find((r) => r.key === key)!;
      const item = await act('item_change', { action: 'keep', made_by: 'photo' }, () => app.repo.addItem({
        room_id: roomId, name: p.name.trim().slice(0, 80), qty: p.qty, category: p.cat, damage_state: state, made_by: 'photo',
        source: p.side === 'cloud' ? 'cloud' : 'device', confirmed: true, photo_ids: [photo!.id],
      }));
      if (item) app.telemetry.log('item_keep', { made_by: 'photo' });
    }
    setRows((rs) => rs.map((r) => (keys.includes(r.key) ? { ...r, state: 'kept' } : r)));
  }
  const keep = (keys: string[]) => (damage ? keepRows(keys, damage) : setAskDamage(keys));
  const open = rows.filter((r) => r.state === 'open');

  return (
    <section data-screen="S5" class="stack">
      <Button small class="backbtn" onClick={() => go(`room/${roomId}`)}>{t('common.back')}</Button>
      <input ref={take} type="file" accept="image/jpeg,image/png" capture="environment" class="sr-only" aria-hidden="true" tabIndex={-1} onChange={(e) => { const f = e.currentTarget.files?.[0]; if (f) got(f); }} />
      <input ref={pick} type="file" accept="image/jpeg,image/png" class="sr-only" aria-hidden="true" tabIndex={-1} onChange={(e) => { const f = e.currentTarget.files?.[0]; if (f) got(f); }} />
      {step === 'get' && (
        <div class="stack" data-step="get">
          <h1 class="title">{room.name}</h1>
          <div class="dropzone card" aria-label={t('photo.drop')}>
            <div class="row-btns">
              <Button kind="main" onClick={() => take.current?.click()}>{t('photo.take')}</Button>
              <Button onClick={() => pick.current?.click()}>{t('photo.pick')}</Button>
            </div>
            <span class="small desk-only">{t('photo.drop')}</span>
          </div>
          {err && <p class="err" role="alert">{err}</p>}
          <ReadModelCard gate={model.gate} onType={() => go(`room/${roomId}?sheet=line`)} />
        </div>
      )}
      {step !== 'get' && step !== 'crop' && url && <img class="photo-top" src={url} alt={t('viewer.title')} />}
      {step === 'read' && <Reading onStop={() => stop.current?.abort()} />}
      {step === 'review' && (
        <div class="stack" data-step="review">
          {cut && <p class="small">{t('photo.more')}</p>}
          {open.length === 0 && rows.length === 0 && <p>{t('photo.saved')}</p>}
          <ReviewRows rows={rows} onChange={(k, p) => setRows((rs) => rs.map((r) => (r.key === k ? { ...r, ...p } : r)))} onKeep={(k) => keep([k])}
            onDrop={(k) => { setRows((rs) => rs.map((r) => (r.key === k ? { ...r, state: 'dropped' } : r))); app.telemetry.log('item_drop', { made_by: 'photo' }); }} />
          <div class="row-btns">
            {open.length > 0 && <Button onClick={() => keep(open.map((r) => r.key))}>{t('photo.keep_all')}</Button>}
            {open.length > 0 && <Button onClick={() => setRows((rs) => rs.map((r) => (r.state === 'open' ? { ...r, state: 'dropped' } : r)))}>{t('photo.drop_all')}</Button>}
            <Button onClick={() => setRows((rs) => [...rs, { key: `add-${Date.now()}`, name: '', qty: 1, cat: 'other', side: null, state: 'open' }])}>{t('photo.add_row')}</Button>
          </div>
          <Button kind="main" wide onClick={() => go(`room/${roomId}`)}>{t('common.done')}</Button>
        </div>
      )}
      {step === 'saved' && (
        <div class="card" data-step="saved">
          {err && (model.gate.kind === 'available' || cloudAvailable) && <p class="err" role="alert">{err}</p>}
          {wait && <WaitCard next={wait} />}
          {cloudAvailable && !err && s.gate.kind !== 'available' && <span class="small">{gateReason(s.gate.kind)}</span>}
          <strong>{t('photo.saved')}</strong>
          <div class="row-btns">
            <Button kind="main" onClick={() => go(`room/${roomId}?sheet=line&photo=${photo!.id}`)}>{t('photo.type_them')}</Button>
            {cloudAvailable && <Button onClick={() => setStep('crop')}>{t('photo.review')}</Button>}
          </div>
          <ReadModelCard gate={model.gate} onType={() => go(`room/${roomId}?sheet=line&photo=${photo!.id}`)} />
          <Button wide onClick={() => go(`room/${roomId}`)}>{t('common.done')}</Button>
        </div>
      )}
      {step === 'crop' && photo && <Crop photo={photo} onDone={sendCrop} onCancel={() => setStep('saved')} />}
      {askDamage && <DamageSheet onClose={() => setAskDamage(null)} onPick={async (d) => { setDamage(d); const k = askDamage; setAskDamage(null); await keepRows(k, d); }} />}
    </section>
  );
}
