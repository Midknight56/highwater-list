// S16 Letter: asks, "Write it" (F6, text held until its checks pass), slots filled by code and underlined.
// A new draft never replaces the person's letter: "See it" shows both, then "Use draft" or "Keep mine".
import { ScreenHead } from '../ui/frame';
import { useEffect, useRef, useState } from 'preact/hooks';
import { msBucket } from '@kit';
import { fillParts, type Ask } from '@shared/logic/letter';
import { t, Button, Reading, SourceChip } from '../ui/parts';
import { app, useApp, guarded } from '../app/core';
import { go } from '../app/route';
import { claimTotals } from '../app/format';
import { standardLetter, writeLetter } from '../ai/features';
import { loadLetter, slotValues, type LetterRec } from '../app/letterData';
import labels from '@shared/tables/labels.json';
import { limitListed } from '@shared/logic/limits';
import { logWhy } from '../app/events';
import { ReadModelCard } from '../ui/modelCard';

function Filled({ body }: { body: string }) {
  const s = useApp();
  const parts = fillParts(body, slotValues(s));
  return (
    <div class="letter" data-letter>
      {parts.map((p, i) => (p.slot ? (p.missing ? <span key={i} class="slot missing" data-slot={p.slot}>{p.text || `[${p.slot.toLowerCase()}]`}{p.slot === 'POLICY_NUMBER' && <> <button class="linkline" onClick={() => go('page')}>{t('letter.add_it')}</button></>}</span> : <u key={i} class="slot" data-slot={p.slot}>{p.text}</u>) : <span key={i}>{p.text}</span>))}
    </div>
  );
}

/** Editable letter text: the slot tokens cannot be removed (each change keeps them). */
function Editor({ body, onSave }: { body: string; onSave: (b: string) => void }) {
  const [text, setText] = useState(body);
  const slots = body.match(/\{\{[A-Z_]+\}\}/g) ?? [];
  const lost = slots.filter((x) => !text.includes(x));
  return (
    <div class="stack">
      <textarea class="input letter-edit" rows={12} value={text} onInput={(e) => setText(e.currentTarget.value)} aria-label={t('letter.title')} />
      {lost.length > 0 && <p class="err" role="alert">{lost.join(' ')}</p>}
      <Button disabled={lost.length > 0 || text === body} onClick={() => onSave(text)}>{t('common.save')}</Button>
    </div>
  );
}

export function LetterScreen() {
  const s = useApp();
  const [asks, setAsks] = useState<Ask[]>([]);
  const [letter, setLetter] = useState<LetterRec | null>(null);
  const [draft, setDraft] = useState<LetterRec | null>(null);
  const [busy, setBusy] = useState(false);
  const [both, setBoth] = useState(false);
  const [edit, setEdit] = useState(false);
  const [note, setNote] = useState<string | null>(null);
  const stop = useRef<AbortController | null>(null);
  useEffect(() => { loadLetter().then((l) => { setLetter(l.letter); setDraft(l.draft); if (l.letter) setAsks(l.letter.asks); }); }, []);
  const claim = s.snap.claim!;
  const tot = claimTotals();

  const write = async () => {
    setBusy(true); setNote(null);
    stop.current = new AbortController();
    app.telemetry.log('letter_start');
    const t0 = Date.now();
    const overLimit = s.snap.cards.some((c) => c.kind === 'sub_limit' && c.in_use && limitListed(c, s.snap.items)?.status === 'over')
      || (s.personal?.contents_limit_minor != null && tot.documented + tot.estimated > s.personal.contents_limit_minor);
    const out = await writeLetter({ cause: labels.cause[claim.cause].toLowerCase(), asks, has_estimates: tot.estimates > 0, has_over_limit: overLimit }, stop.current.signal);
    setBusy(false);
    logWhy('f6', (out as { why?: string }).why);
    app.telemetry.log('letter_end', { source: out.builtin ? 'builtin' : out.side === 'cloud' ? 'cloud' : 'device', ms: msBucket(Date.now() - t0), ok: out.builtin ? '0' : '1' });
    if (out.why === 'stopped') return;
    const rec: LetterRec = { body: out.body, side: out.side, builtin: out.builtin, asks, updated_at: new Date().toISOString() };
    if (out.builtin && out.why === 'checks') setNote(t('letter.standard'));
    if (letter) { await guarded(() => app.store.put('private', 'letter_draft', rec)); setDraft(rec); setNote(t('letter.new_draft')); }
    else { await guarded(() => app.store.put('private', 'letter', rec)); setLetter(rec); }
  };
  const typeLetter = async () => {
    if (busy) return;
    if (!letter) {
      const rec: LetterRec = { body: standardLetter(tot.estimates > 0, asks), side: null, builtin: true, asks, updated_at: new Date().toISOString() };
      if (!(await guarded(async () => { await app.store.put('private', 'letter', rec); return true; }))) return;
      setLetter(rec);
    }
    setBoth(false);
    setEdit(true);
  };
  const useDraft = async () => { await app.store.put('private', 'letter', draft); await app.store.del('private', 'letter_draft'); setLetter(draft); setDraft(null); setBoth(false); };
  const keepMine = async () => { await app.store.del('private', 'letter_draft'); setDraft(null); setBoth(false); };
  const toggle = (a: Ask) => setAsks((x) => (x.includes(a) ? x.filter((y) => y !== a) : [...x, a]));

  return (
    <section data-screen="S16" class="stack">
      <ScreenHead title={t('letter.title')} back={() => go('send')} />
      <div class="stack" role="group" aria-label={t('letter.title')}>
        {([['advance', 'letter.advance'], ['adjuster_visit', 'letter.visit'], ['more_time', 'letter.time']] as Array<[Ask, string]>).map(([a, k]) => (
          <label key={a} class="check"><input type="checkbox" checked={asks.includes(a)} onChange={() => toggle(a)} /> {t(k)}</label>
        ))}
      </div>
      <ReadModelCard onType={typeLetter} />
      {busy ? <Reading word="common.writing" onStop={() => stop.current?.abort()} /> : <Button kind="main" wide onClick={write}>{letter ? t('common.retry') : t('letter.write')}</Button>}
      {note && <p class="small" role="status">{note}</p>}
      {draft && !both && <Button onClick={() => setBoth(true)}>{t('letter.see')}</Button>}
      {both && draft && letter && (
        <div class="two" data-both>
          <div class="card"><strong>{t('letter.keep_mine')}</strong><Filled body={letter.body} /><Button onClick={keepMine}>{t('letter.keep_mine')}</Button></div>
          <div class="card"><strong>{t('letter.use_draft')}</strong><SourceChip source={draft.side} /><Filled body={draft.body} /><Button kind="main" onClick={useDraft}>{t('letter.use_draft')}</Button></div>
        </div>
      )}
      {letter && !both && (
        <div class="card">
          {!letter.builtin && <SourceChip source={letter.side} />}
          {edit ? <Editor body={letter.body} onSave={async (b) => { const rec = { ...letter, body: b, updated_at: new Date().toISOString() }; await app.store.put('private', 'letter', rec); setLetter(rec); setEdit(false); }} /> : <Filled body={letter.body} />}
          {!edit && <Button small onClick={() => setEdit(true)}>{t('letter.edit')}</Button>}
          <Button onClick={() => go('export')}>{t('send.export')}</Button>
        </div>
      )}
    </section>
  );
}
