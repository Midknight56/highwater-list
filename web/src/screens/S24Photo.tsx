// S24 Photo: one photo as evidence. The original at full size, when it was added, what links to it, and the controls.
import { useRef, useState } from 'preact/hooks';
import { t, Button, Sheet } from '../ui/parts';
import { app, useApp, guarded, refreshPhotos, toast } from '../app/core';
import { act } from '../app/act';
import { go } from '../app/route';
import { useBlobUrl } from '../ui/thumb';
import { deletePhoto, addMissingOriginal } from '../data/photos';
import { dateText } from '../app/format';

export function PhotoViewer({ id }: { id: string }) {
  const s = useApp();
  const meta = s.photos.find((p) => p.id === id);
  const url = useBlobUrl(meta?.original_file);
  const links = s.snap.items.filter((i) => i.photo_ids.includes(id));
  const room = meta ? s.snap.rooms.find((r) => r.id === meta.room_id) : undefined;
  const [ask, setAsk] = useState(false);
  const [zoom, setZoom] = useState(1);
  const fileRef = useRef<HTMLInputElement>(null);
  const backTo = () => go(links[0] ? `item/${links[0].id}` : room ? `room/${room.id}` : 'list');

  const unlink = async (itemId: string) => {
    const it = s.snap.items.find((i) => i.id === itemId)!;
    await guarded(() => app.repo.updateItem(itemId, { photo_ids: it.photo_ids.filter((x) => x !== id) }));
  };
  const del = async () => {
    for (const l of links) await unlink(l.id);
    if (meta) await act('photo_action', { action: 'remove' }, () => deletePhoto(app.store, meta));
    await refreshPhotos();
    setAsk(false);
    backTo();
  };
  const exportOriginal = async () => {
    const blob = meta ? await app.store.get<Blob>('blobs', meta.original_file) : null;
    if (!blob) return;
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = meta!.original_file.split('/').pop() ?? 'photo';
    document.body.appendChild(a); a.click(); a.remove();
  };

  if (!meta) {
    return (
      <section data-screen="S24" class="stack">
        <Button small class="backbtn" onClick={() => go('list')}>{t('common.back')}</Button>
        <p data-elsewhere>{t('viewer.elsewhere')}</p>
      </section>
    );
  }
  return (
    <section data-screen="S24" class="stack">
      <Button small class="backbtn" onClick={backTo}>{t('common.back')}</Button>
      <h1 class="title">{t('viewer.title')}</h1>
      <div class="zoomwrap" onWheel={(e) => { e.preventDefault(); setZoom((z) => Math.min(4, Math.max(1, z - e.deltaY / 500))); }}>
        {url ? <img src={url} alt={t('viewer.zoom_label')} style={{ '--zoom': String(zoom) }} /> : (
          <div class="card">
            <span>{t('viewer.elsewhere')}</span>
            <Button onClick={() => fileRef.current?.click()}>{t('viewer.add_here')}</Button>
            <input ref={fileRef} type="file" accept="image/*" class="sr-only" tabIndex={-1} aria-hidden="true" onChange={async (e) => {
              const f = e.currentTarget.files?.[0];
              if (!f) return;
              const ok = await addMissingOriginal(app.store, meta, f);
              if (!ok) toast(t('viewer.wrong_file')); else await refreshPhotos();
            }} />
          </div>
        )}
      </div>
      <div class="row-btns"><Button small onClick={() => setZoom((z) => Math.max(1, z - 0.5))}>-</Button><Button small onClick={() => setZoom((z) => Math.min(4, z + 0.5))}>+</Button></div>
      <span class="small">{t('viewer.added', { date: dateText(meta.taken_at.slice(0, 10)) })}</span>
      <div class="field"><span class="label">{t('viewer.linked')}</span>
        <div class="list" role="list">
          {room && <span role="listitem" class="small">{room.name}</span>}
          {links.length === 0 && <span role="listitem" class="small">{t('viewer.no_items')}</span>}
          {links.map((l) => (
            <div key={l.id} role="listitem" class="rowlink">
              <button class="plainbtn grow" onClick={() => go(`item/${l.id}`)}>{l.name}</button>
              <Button small onClick={() => unlink(l.id)}>{t('viewer.unlink')}</Button>
            </div>
          ))}
        </div>
      </div>
      <div class="row-btns">
        <Button onClick={exportOriginal}>{t('viewer.export')}</Button>
        <Button kind="danger" onClick={() => setAsk(true)}>{t('viewer.delete')}</Button>
      </div>
      {ask && (
        <Sheet title={t('viewer.delete')} onClose={() => setAsk(false)}>
          <p>{t('viewer.delete_ask', { n: links.length })}</p>
          <ul>{links.map((l) => <li key={l.id}>{l.name}</li>)}</ul>
          <div class="row-btns"><Button kind="danger" onClick={del}>{t('common.delete')}</Button><Button onClick={() => setAsk(false)}>{t('common.cancel')}</Button></div>
        </Sheet>
      )}
    </section>
  );
}
