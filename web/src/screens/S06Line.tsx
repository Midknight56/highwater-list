// S6 Typed line: a few words in, rows out. With no model and no cloud, plain code makes one row. Nothing is lost.
import { useRef, useState } from 'preact/hooks';
import { msBucket, capCount } from '@kit';
import { t, Button, Sheet, Reading } from '../ui/parts';
import { ReviewRows, DamageSheet, type Proposal } from '../ui/review';
import type { Item } from '../data/repo';
import { ModelMissing, WaitCard } from '../ui/modelCard';
import { app, useApp, guarded, toast } from '../app/core';
import { act } from '../app/act';
import { parse } from '../app/route';
import { readLine } from '../ai/features';
import type { LeftRow } from '@shared/logic/aiChecks';
import { logWhy } from '../app/events';

const LEFT_REASON: Record<LeftRow['why'], string> = {
  name: 'line.why_name',
  qty: 'line.why_qty',
  age: 'line.why_age',
  measurement: 'line.why_measurement',
};

export function LineSheet({ roomId, onClose }: { roomId: string; onClose: () => void }) {
  const s = useApp();
  const photoId = parse(location.hash).q.get('photo');
  const [text, setText] = useState('');
  const [rows, setRows] = useState<Proposal[]>([]);
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState<'personal' | 'error' | 'wait' | 'none' | null>(null);
  const [next, setNext] = useState<number | undefined>();
  const stop = useRef<AbortController | null>(null);
  const field = useRef<HTMLInputElement>(null);
  const [damage, setDamage] = useState<Item['damage_state']>(null);
  const [askFor, setAskFor] = useState<string | null>(null);
  const [left, setLeft] = useState<LeftRow[]>([]);
  const [showLeft, setShowLeft] = useState(false);
  const roomName = (id: string | null | undefined) => s.snap.rooms.find((r) => r.id === id)?.name ?? '';

  const add = async (localOnly = app.state.gate.kind !== 'available') => {
    const line = text.trim();
    if (!line || busy) return;
    setBusy(true); setNote(null);
    stop.current = new AbortController();
    app.telemetry.log('line_read_start');
    const t0 = Date.now();
    const out = await readLine(line, s.snap.rooms, stop.current.signal, localOnly);
    setBusy(false);
    logWhy('f2', (out as { why?: string }).why);
    app.telemetry.log('line_read_end', { source: out.plain ? 'builtin' : out.side === 'cloud' ? 'cloud' : 'device', rows: capCount(out.rows.length), ms: msBucket(Date.now() - t0), ok: out.plain ? '0' : '1' });
    if (out.why === 'personal') setNote('personal');
    else if (out.why === 'quota') { setNote('wait'); setNext(out.nextTry); }
    else if (out.plain && out.why === 'checks' && app.state.gate.kind === 'available') setNote('error');
    const made: Proposal[] = out.rows.map((r, i) => ({ key: `${t0}-${i}`, name: r.name, qty: r.qty, cat: r.cat, age_years: r.age_years, room_id: r.room_id, original_words: r.original_words, side: out.plain ? null : out.side, state: 'open' }));
    setRows((old) => [...made, ...old]);
    setLeft(out.left);
    if (!out.plain && !out.rows.length && !out.left.length) setNote('none');
    else setText('');
    // Add turns off while it reads, which drops focus to the page; it comes back to the field for the next line.
    field.current?.focus();
  };

  const keep = (key: string) => (damage ? keepAs(key, damage) : setAskFor(key));
  const keepAs = async (key: string, state: Item['damage_state']) => {
    const p = rows.find((r) => r.key === key)!;
    const target = p.room_id && s.snap.rooms.some((r) => r.id === p.room_id) ? p.room_id : roomId;
    const item = await act('item_change', { action: 'keep', made_by: 'line' }, () => app.repo.addItem({
      room_id: target, name: p.name.trim().slice(0, 80), qty: p.qty, category: p.cat, age_years: p.age_years ?? null, damage_state: state,
      source: p.side === 'device' || p.side === 'cloud' ? p.side : 'typed', made_by: 'line', confirmed: true,
      original_words: p.original_words ?? '', photo_ids: photoId ? [photoId] : [],
    }));
    if (!item) return;
    app.telemetry.log('item_keep', { made_by: 'line' });
    setRows((rs) => rs.map((r) => (r.key === key ? { ...r, state: 'kept' } : r)));
    if (target !== roomId) toast(t('line.put_in', { room: roomName(target) }), t('common.undo'), () => { app.repo.updateItem(item.id, { room_id: roomId }); });
  };

  return (
    <Sheet title={t('line.title')} onClose={onClose} screen="S6">
      <div class="row-line wrap">
        <input ref={field} class="input grow name-cell" aria-label={t('line.title')} placeholder={t('line.hint')} maxLength={300} value={text}
          onInput={(e) => setText(e.currentTarget.value)} onKeyDown={(e) => { if (e.key === 'Enter') add(); }} />
        <Button kind="main" disabled={!text.trim() || busy} onClick={() => add()}>{t('line.add')}</Button>
      </div>
      <ModelMissing onType={() => field.current?.focus()} onCloud={() => add(false)} cloudDisabled={!text.trim() || busy} />
      {busy && <Reading onStop={() => stop.current?.abort()} />}
      {note === 'personal' && <p class="small" role="status">{t('line.personal')}</p>}
      {note === 'error' && <p class="err" role="alert">{t('line.error')}</p>}
      {note === 'none' && <p class="small" role="status">{t('line.none')}</p>}
      {note === 'wait' && <WaitCard next={next} />}
      {left.length > 0 && <button class="rowlink" data-left aria-haspopup="dialog" onClick={() => setShowLeft(true)}><span class="grow">{t(left.some((r) => r.why === 'measurement') ? 'line.left_count' : 'line.left_out', { n: left.length })}</span></button>}
      <ReviewRows rows={rows} withAge onChange={(k, p) => setRows((rs) => rs.map((r) => (r.key === k ? { ...r, ...p } : r)))} onKeep={keep}
        onDrop={(k) => { setRows((rs) => rs.map((r) => (r.key === k ? { ...r, state: 'dropped' } : r))); app.telemetry.log('item_drop', { made_by: 'line' }); }} />
      <Button wide onClick={onClose}>{t('common.done')}</Button>
      {showLeft && (
        <Sheet title={t('line.left_title')} onClose={() => setShowLeft(false)} screen="S6">
          <ul class="list" data-left-list>
            {left.map((r, i) => <li key={i} class="card stack-s"><strong>{r.name || t('line.no_name')}</strong><span>{t(LEFT_REASON[r.why], { qty: r.qty, age: r.age_years ?? '' })}</span></li>)}
          </ul>
        </Sheet>
      )}
      {askFor && <DamageSheet onClose={() => setAskFor(null)} onPick={(d) => { setDamage(d); const k = askFor; setAskFor(null); keepAs(k, d); }} />}
    </Sheet>
  );
}
