// S11 Policy: your page, your booklet, limits, dates, other rules. Each rule with its own scope; never added together.
import { ScreenHead } from '../ui/frame';
import { jobNote } from '../ai/jobNote';
import { useEffect, useState } from 'preact/hooks';
import { limitListed, limitStatus } from '@shared/logic/limits';
import { rowValue } from '@shared/logic/totals';
import { dueFor, startFor } from '@shared/logic/dueDates';
import { t, Button, Empty, Sheet } from '../ui/parts';
import { Booklet } from '../ui/art';
import { app, useApp, refreshWaiting } from '../app/core';
import { go } from '../app/route';
import { money, dateText, todayIso, time } from '../app/format';
import type { Card } from '../data/repo';
import type { LeftCard } from '../ai/jobs';
import { useWaitMessage } from '../ui/waitMessage';

interface BookletResult { source_id: string; found: number; dropped: number; left?: LeftCard[]; failedParts: number; failed?: boolean; pages_sent: number; left_out?: number; unreadable?: number }

export function BookletState() {
  const s = useApp();
  const wait = useWaitMessage(s);
  const [res, setRes] = useState<BookletResult | null>(null);
  const [src, setSrc] = useState<{ source_id: string; left_out: number; unreadable: number; pages: number } | null>(null);
  const [prog, setProg] = useState<{ a: number; b: number } | null>(null);
  const [showLeft, setShowLeft] = useState(false);
  const job = s.jobs.filter((j) => j.kind === 'booklet').sort((a, b) => b.createdAt - a.createdAt)[0];
  useEffect(() => {
    app.store.get<BookletResult>('private', 'booklet_result').then((v) => setRes(v ?? null));
    app.store.get<typeof src>('private', 'policy_source').then((v) => setSrc(v ?? null));
    if (job) Promise.all([app.store.get<unknown[]>('work', `booklet-progress:${job.id}`), app.store.get<string>('work', `workid:${job.id}`)]).then(async ([p, w]) => {
      const pl = w ? await app.store.get<{ parts: unknown[] }>('work', `work/${w}/payload.json`) : null;
      if (pl) setProg({ a: (p?.length ?? 0) + (job.status === 'running' ? 1 : 0), b: pl.parts.length });
    });
  }, [s.jobs, s.snap.cards.length]);
  // Still refused by sign in or App Check after the one refresh (kit V48): the person signs in again, then Try now.
  if (job?.status === 'blocked') return (
    <div class="row-line">
      <span class="err grow" data-booklet="blocked">{t('ledger.blocked')}</span>
      <Button small disabled={!s.online} onClick={async () => { await app.hybrid.queue.runNow(job.id); await refreshWaiting(); }}>{t('ledger.try_now')}</Button>
    </div>
  );
  if (job && job.status !== 'done' && job.status !== 'removed' && job.status !== 'failed') {
    if (!s.online) return <span class="chip wait" data-booklet="signal">{t(wait)}</span>;
    if (job.status === 'waiting_quota') return <span class="chip wait" data-booklet="quota">{t('wait.cloud_saved', { time: time(job.nextTryAt ?? Date.now()) })}</span>;
    if (job.status === 'waiting' && job.lastError === 'offline') return <span class="chip plain" data-booklet="waiting">{t(wait)}</span>;
    if (prog) return <span class="chip plain" data-booklet="reading">{t('policy.reading_parts', { a: Math.min(prog.a, prog.b), b: prog.b })}</span>;
    return <span class="chip plain" data-booklet="waiting">{t(wait)}</span>;
  }
  const left = res?.left ?? [];
  // A count of rules left out opens the list of each one and why.
  const line = (state: string, cls: string, text: string) => (left.length
    ? <button class={`rowlink ${cls}`} data-booklet={state} aria-haspopup="dialog" onClick={() => setShowLeft(true)}><span class="grow">{text}</span></button>
    : <span class={cls} data-booklet={state}>{text}</span>);
  const sheet = showLeft && (
    <Sheet title={t('booklet.left_title')} onClose={() => setShowLeft(false)} screen="S11">
      <ul class="list" data-left-list>
        {left.map((c, i) => <li key={i} class="card stack-s"><strong>{c.title}</strong><span>{t(`booklet.why_${c.why}`)}</span><q class="small">{c.quote}</q></li>)}
      </ul>
    </Sheet>
  );
  // R10: only Try now sends an uncertain job again.
  if (job && jobNote(job)) return <><span class="err" data-booklet="uncertain">{jobNote(job)}</span><Button small disabled={!s.online} onClick={async () => { await app.hybrid.queue.runNow(job.id); await refreshWaiting(); }}>{t('ledger.try_now')}</Button></>;
  if (job?.status === 'failed' || res?.failed) return <>{line('failed', 'err', t('booklet.failed'))}{sheet}</>;
  if (res && (!src || src.source_id === res.source_id)) {
    const extra = src ? ` ${t('booklet.pages_line', { read: res.pages_sent, left: src.left_out, bad: src.unreadable })}` : '';
    return <>{line('done', '', (res.failedParts ? t('booklet.partly', { n: res.found, p: res.failedParts }) : t('policy.rules_found', { n: res.found, d: res.dropped })) + extra)}{sheet}</>;
  }
  return null;
}

type Tone = 'over' | 'at' | 'under' | 'nothing' | 'plain';

/** The limit words of 6g: over by, at the limit, under by, nothing listed. */
function limitWords(label: string, st: { status: string; diff: number }, listed: number, limit: number | null): { text: string; tone: Tone } {
  if (st.status === 'nothing') return { text: t('policy.nothing', { label }), tone: 'nothing' };
  if (st.status === 'over') return { text: t('policy.over', { label, listed: money(listed), limit: money(limit), over: money(st.diff) }), tone: 'over' };
  if (st.status === 'at') return { text: t('policy.at', { label, listed: money(listed) }), tone: 'at' };
  return { text: t('policy.under', { label, listed: money(listed), limit: money(limit), under: money(st.diff) }), tone: 'under' };
}

function limitRows(s: ReturnType<typeof useApp>) {
  const rows: Array<{ id: string | null; text: string; tone: Tone }> = [];
  const items = s.snap.items;
  const cl = s.personal?.contents_limit_minor;
  if (cl != null) {
    const listed = items.filter((i) => i.confirmed).reduce((n, i) => n + rowValue(i), 0);
    const st = limitStatus(listed, cl, items.filter((i) => i.confirmed).length);
    rows.push({ id: null, ...limitWords(t('policy.contents_limit'), st, listed, cl) });
  }
  for (const c of s.snap.cards.filter((c) => c.kind === 'sub_limit' && c.in_use)) {
    const r = limitListed(c, items);
    if (!r) { rows.push({ id: c.id, text: c.title, tone: 'plain' }); continue; }
    const w = limitWords(t('policy.limit_label', { label: c.title, n: r.covered }), r, r.listed, c.amount_minor);
    const gone = r.missing ? ` ${t('policy.missing', { n: r.missing })}` : '';
    rows.push({ id: c.id, text: w.text + gone, tone: w.tone });
  }
  return rows;
}

function dateRow(c: Card, loss: string) {
  if (c.date_mode === 'quote_only' || !c.date_mode) return c.timing_text ?? c.title;
  const d = dueFor({ date_mode: c.date_mode, start: startFor(c, loss), days: c.days, exact_due_date: c.exact_due_date }, todayIso());
  return d.due ? `${c.title}: ${t('policy.left', { date: dateText(d.due), days: d.left ?? 0 })}` : `${c.title}: ${d.words}`;
}

export function Policy() {
  const s = useApp();
  const claim = s.snap.claim;
  if (!claim) return null;
  const limits = limitRows(s);
  const dates = s.snap.cards.filter((c) => c.kind === 'deadline' && c.in_use);
  const others = s.snap.cards.filter((c) => ['deductible', 'valuation', 'duty'].includes(c.kind));
  const waiting = s.snap.cards.filter((c) => !c.in_use && (c.kind === 'sub_limit' || c.kind === 'deadline'));
  const emptyAll = !s.personal && s.snap.cards.length === 0;
  return (
    <section data-screen="S11" class="stack">
      <ScreenHead title={t('tab.policy')} />
      <button class="card rowcard" data-card="page" onClick={() => go('page')}>
        <strong>{t('policy.page')}</strong>
        <span>{s.personal ? `${s.personal.insured_name || ''} ${s.personal.policy_number || ''}`.trim() || t('policy.page') : t('policy.add_page')}</span>
        <span class="small">&#128274; {t('policy.stays')}</span>
      </button>
      <div class="card" data-card="booklet">
        <strong>{t('policy.booklet')}</strong>
        <BookletState />
        <Button onClick={() => go('booklet')}>{t('policy.add_booklet')}</Button>
        {s.snap.cards.some((c) => c.origin === 'cloud') && <span class="small">{t('policy.review_booklet')}</span>}
      </div>
      {emptyAll ? <Empty art={<Booklet />} line={t('policy.empty')} /> : null}
      {waiting.length > 0 && (
        <div class="list" data-list="waiting">
          {waiting.map((c) => <button key={c.id} class="rowlink dashed" onClick={() => go(`card/${c.id}`)}><span class="grow">{c.title}</span><span class="small">{t('card.use')}</span></button>)}
        </div>
      )}
      <h2 class="title">{t('policy.limits')}</h2>
      <div class="list">
        {limits.map((r, i) => <button key={r.id ?? `cl${i}`} class={`rowlink tone-${r.tone}`} data-limit={r.tone} onClick={() => go(r.id ? `card/${r.id}` : 'page')}><span class="grow">{r.text}</span></button>)}
      </div>
      <Button onClick={() => go('card/new?kind=sub_limit')}>{t('policy.add_limit')}</Button>
      <h2 class="title">{t('policy.dates')}</h2>
      <div class="list">
        {dates.map((c) => <button key={c.id} class="rowlink" data-date onClick={() => go(`card/${c.id}`)}><span class="grow">{dateRow(c, claim.loss_date)}</span>{c.origin === 'typed' && <span class="small">{t('policy.typed')}</span>}</button>)}
      </div>
      <Button onClick={() => go('card/new?kind=deadline')}>{t('policy.add_date')}</Button>
      {others.length > 0 && (
        <>
          <h2 class="title">{t('policy.other')}</h2>
          <div class="list">{others.map((c) => <button key={c.id} class="rowlink" onClick={() => go(`card/${c.id}`)}><span class="grow">{c.title}</span></button>)}</div>
        </>
      )}
    </section>
  );
}
