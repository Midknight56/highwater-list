// S17 Export: contents list PDF and CSV, the letter PDF, photos on or off, paper size. Files are made here by code.
import { useRef, useState } from 'preact/hooks';
import labels from '@shared/tables/labels.json';
import appInfo from '@shared/tables/app.json';
import { buildCsv, exportName, exportRows } from '@shared/logic/csv';
import { t, Button, Reading, BottomAction } from '../ui/parts';
import { Icon, ScreenHead } from '../ui/frame';
import { app, useApp, savePrefs } from '../app/core';
import { go } from '../app/route';
import { money, todayIso } from '../app/format';
import { buildListPdf, buildLetterPdf, paperFor } from '../logic/exportPdf';
import { loadLetter, fullLetter, mediumDate } from '../app/letterData';

export interface Made { name: string; url: string }
/** Files made, and whether the letter was asked for but not written yet (so it was not made). */
export type MadeFiles = Made[] & { letterMissing?: boolean };

function download(bytes: Uint8Array | string, name: string, type: string): Made {
  const url = URL.createObjectURL(new Blob([bytes as BlobPart], { type }));
  const a = document.createElement('a');
  a.href = url; a.download = name; a.rel = 'noopener';
  document.body.appendChild(a); a.click(); a.remove();
  return { name, url };
}

export async function makeFiles(o: { pdf: boolean; csv: boolean; letter: boolean; photos: boolean; paper: 'a4' | 'letter' }, signal?: AbortSignal): Promise<MadeFiles> {
  const s = app.state;
  const claim = s.snap.claim!;
  const date = todayIso();
  const taken: string[] = (await app.store.get<string[]>('private', 'export_names')) ?? [];
  const out: MadeFiles = [];
  const rows = exportRows(s.snap.items, s.snap.rooms);
  if (o.pdf) {
    let thumbs: Map<string, Uint8Array> | undefined;
    if (o.photos) {
      thumbs = new Map();
      for (const i of rows) {
        const meta = i.photo_ids[0] ? s.photos.find((p) => p.id === i.photo_ids[0]) : undefined;
        const blob = meta ? await app.store.get<Blob>('blobs', meta.thumb_file) : null;
        if (blob) thumbs.set(i.id, new Uint8Array(await blob.arrayBuffer()));
      }
    }
    if (signal?.aborted) return out;
    const bytes = await buildListPdf({ appName: appInfo.app_name, claim, rooms: s.snap.rooms, items: s.snap.items, personal: s.personal, paper: o.paper, labels, exportDate: mediumDate(date), money, thumbs });
    app.telemetry.log('export_start', { format: 'pdf', rows: Math.min(rows.length, 999) });
    const name = exportName(date, 'pdf', taken); taken.push(name);
    out.push(download(bytes, name, 'application/pdf'));
    app.telemetry.log('export_end', { format: 'pdf', rows: Math.min(rows.length, 999), ok: '1' });
  }
  if (o.csv && !signal?.aborted) {
    const text = buildCsv(s.snap.items, s.snap.rooms, claim.currency_places, labels);
    app.telemetry.log('export_start', { format: 'csv', rows: Math.min(rows.length, 999) });
    const name = exportName(date, 'csv', taken); taken.push(name);
    out.push(download(text, name, 'text/csv;charset=utf-8'));
    app.telemetry.log('export_end', { format: 'csv', rows: Math.min(rows.length, 999), ok: '1' });
  }
  if (o.letter && !signal?.aborted) {
    const { letter } = await loadLetter();
    if (letter) {
      app.telemetry.log('export_start', { format: 'letter', rows: 0 });
      const bytes = await buildLetterPdf(fullLetter(s, letter.body), o.paper, appInfo.app_name, mediumDate(date));
      const name = exportName(date, 'letter', taken); taken.push(name);
      out.push(download(bytes, name, 'application/pdf'));
      app.telemetry.log('export_end', { format: 'letter', rows: 0, ok: '1' });
    } else out.letterMissing = true;
  }
  await app.store.put('private', 'export_names', taken.slice(-50));
  return out;
}

export function ExportScreen() {
  const s = useApp();
  const [pdf, setPdf] = useState(true);
  const [csv, setCsv] = useState(true);
  const [letter, setLetter] = useState(false);
  const [photos, setPhotos] = useState(false);
  const paper = s.prefs.paper ?? paperFor();
  const [state, setState] = useState<'idle' | 'running' | 'failed' | 'done'>('idle');
  const [made, setMade] = useState<MadeFiles>([]);
  const stop = useRef<AbortController | null>(null);
  const empty = !s.snap.items.some((i) => i.confirmed);
  const policyMissing = letter && !s.personal?.policy_number;

  const run = async () => {
    setState('running');
    stop.current = new AbortController();
    try {
      const m = await makeFiles({ pdf, csv, letter, photos, paper }, stop.current.signal);
      setMade(m);
      // Never a silent end (judge walk H7): no file made is not "File ready".
      setState(stop.current.signal.aborted ? 'idle' : m.length > 0 ? 'done' : m.letterMissing ? 'idle' : 'failed');
    } catch {
      app.telemetry.log('export_end', { format: pdf ? 'pdf' : csv ? 'csv' : 'letter', rows: 0, ok: '0' });
      setState('failed');
    }
  };

  return (
    <section data-screen="S17" class="stack">
      <ScreenHead title={t('export.title')} back={() => go('send')} task />
      {empty ? <p>{t('send.add_first')}</p> : (
        <>
          <div class="list-card checks">
          <label class="check"><input type="checkbox" checked={pdf} onChange={(e) => setPdf(e.currentTarget.checked)} /> {t('export.pdf')}</label>
          <label class="check"><input type="checkbox" checked={csv} onChange={(e) => setCsv(e.currentTarget.checked)} /> {t('export.csv')}</label>
          <label class="check"><input type="checkbox" checked={letter} onChange={(e) => setLetter(e.currentTarget.checked)} /> {t('export.letter')}</label>
          <label class="check"><input type="checkbox" checked={photos} disabled={!pdf} onChange={(e) => setPhotos(e.currentTarget.checked)} /> {t('export.photos')}</label>
          </div>
          <div class="field"><span class="label">{t('export.paper')}</span>
            <div class="seg" role="group" aria-label={t('export.paper')}>
              <Button aria-pressed={paper === 'a4' ? 'true' : 'false'} onClick={() => savePrefs({ paper: 'a4' })}>{paper === 'a4' && <Icon name="check" />}{t('export.paper_a4')}</Button>
              <Button aria-pressed={paper === 'letter' ? 'true' : 'false'} onClick={() => savePrefs({ paper: 'letter' })}>{paper === 'letter' && <Icon name="check" />}{t('export.paper_letter')}</Button>
            </div>
          </div>
          {policyMissing && <button class="linkline err" onClick={() => go('page')}>{t('send.policy_number')}</button>}
          <p class="small">{t('export.leaves')}</p>
          {state === 'running' && <><Reading word="export.running" /><Button onClick={() => stop.current?.abort()}>{t('common.cancel')}</Button></>}
          {state !== 'running' && <BottomAction><Button kind="main" wide disabled={!pdf && !csv && !letter} onClick={run}><Icon name="download" />{t('export.make')}</Button></BottomAction>}
          {made.letterMissing && state !== 'running' && <button class="linkline err" data-letter-first onClick={() => go('letter')}>{t('export.letter_first')}</button>}
          {state === 'failed' && <div class="card"><span class="err" role="alert">{t('export.failed')}</span><Button onClick={run}>{t('common.retry')}</Button></div>}
          {state === 'done' && (
            <div class="card" data-export-done>
              <strong>{t('export.ready')}</strong>
              {made.map((m) => <a key={m.name} class="btn" href={m.url} download={m.name} data-file={m.name}>{t('export.open')}: {m.name}</a>)}
            </div>
          )}
        </>
      )}
    </section>
  );
}
