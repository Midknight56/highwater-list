// S22 Ledger: per feature counts (device, cloud, waiting, rejected), then the jobs with Try now, Cancel and Retry.
import { ScreenHead } from '../ui/frame';
import { jobNote } from '../ai/jobNote';
import { useEffect, useState } from 'preact/hooks';
import type { LedgerCounts, Job } from '@kit';
import { t, Button } from '../ui/parts';
import { app, useApp, refreshWaiting } from '../app/core';
import { act } from '../app/act';
import { go } from '../app/route';
import { matches } from '../ui/theme';
import { time } from '../app/format';
import { enqueue, type BookletPayload, type PricesPayload, grantFor, type PriceTimeoutJob } from '../ai/jobs';
import { useWaitMessage } from '../ui/waitMessage';

const FEATURES = ['F1_photo', 'F2_line', 'F3_note', 'F4_booklet', 'F5_page', 'F6_letter', 'F7_room', 'F8_price'];
/** The feature's name in words, the same words the What goes up box shows. */
const nameOf = (feature: string) => t(`up.feature_${feature}`);
const STATE: Record<Job['status'], string> = { waiting: 'ledger.waiting', running: 'common.reading', waiting_quota: 'ledger.waiting', done: 'common.done', failed: 'ledger.failed', removed: 'ledger.cancelled', blocked: 'ledger.blocked', superseded: 'common.done' }; // never superseded here (no source version)

/** The last error in the same words the job card shows, so a copied ledger holds no raw code. */
const copyError = (j: Job): string => j.lastError === 'rate_limited' ? t('wait.cloud', { time: time(j.nextTryAt ?? Date.now()) })
  : j.lastError === 'offline' ? t('wait.signal') : t('err.cloud_refused');

export function ledgerText(counts: Record<string, LedgerCounts>, jobs: Job[]): string {
  const lines = [`${t('up.feature')}\t${t('ledger.device')}\t${t('ledger.cloud')}\t${t('ledger.waiting')}\t${t('ledger.rejected')}`];
  for (const f of FEATURES) { const c = counts[f] ?? { device: 0, cloud: 0, waiting: 0, rejected: 0, app: 0 }; lines.push(`${nameOf(f)}\t${c.device}\t${c.cloud}\t${c.waiting}\t${c.rejected}`); }
  lines.push('', t('ledger.jobs'));
  for (const j of jobs) lines.push(`${FEATURES.includes(j.feature) ? nameOf(j.feature) : j.kind}\t${t(STATE[j.status])}\t${j.attempts}\t${j.nextTryAt ? time(j.nextTryAt) : ''}\t${j.lastError ? copyError(j) : ''}`);
  return lines.join('\n');
}

export function Ledger() {
  const s = useApp();
  const wait = useWaitMessage(s);
  const [counts, setCounts] = useState<Record<string, LedgerCounts>>({});
  const [copied, setCopied] = useState(false);
  const jobs = [...s.jobs].sort((a, b) => b.createdAt - a.createdAt);
  useEffect(() => { app.hybrid.ledger.counts(s.jobs).then(setCounts); }, [s.jobs, s.waiting]);
  const retry = async (j: Job) => {
    const workId = await app.store.get<string>('work', `workid:${j.id}`);
    const payload = workId ? await app.store.get<BookletPayload | PricesPayload>('work', `work/${workId}/payload.json`) : null;
    if (!payload || !(await grantFor(payload))) return;
    await enqueue(j.kind as 'booklet' | 'prices', j.feature as 'F4_booklet' | 'F8_price', { ...payload, work_id: crypto.randomUUID() } as never, j.bytes);
  };
  const desk = matches('wide');
  return (
    <section data-screen="S22" class="stack">
      <ScreenHead title={t('ledger.title')} back={() => go('more')} />
      {/* A record the account refused stays on this device and waits; it holds no other record (journal replay). */}
      {s.conflicts.filter((c) => c.change.state === 'rejected').map((c) => {
        const after = c.change.after as Record<string, unknown> | null;
        const name = (after?.name as string) || (after?.title as string) || (c.change.path.split('/').length === 2 ? t('setup.title') : t('ledger.waiting'));
        return <p key={c.key} class="small" data-refused={c.change.path}><strong>{name}</strong>: {t('err.cloud_refused')}</p>;
      })}
      {/* One card per feature: its name, then the four counts as label and number pairs, so nothing runs off the screen. */}
      <div class="ledger-list" data-ledger role="list">
        {FEATURES.map((f) => { const c = counts[f]; return (
          <div role="listitem" class="card ledger-card" key={f} data-feature={f}>
            <h2 class="ledger-name">{nameOf(f)}</h2>
            <dl class="ledger-counts">
              <div><dt>{t('ledger.device')}</dt><dd class="mono">{c?.device ?? 0}</dd></div>
              <div><dt>{t('ledger.cloud')}</dt><dd class="mono">{c?.cloud ?? 0}</dd></div>
              <div><dt>{t('ledger.waiting')}</dt><dd class="mono">{c?.waiting ?? 0}</dd></div>
              <div><dt>{t('ledger.rejected')}</dt><dd class="mono">{c?.rejected ?? 0}</dd></div>
            </dl>
          </div>
        ); })}
      </div>
      <h2 class="title">{t('ledger.jobs')}</h2>
      {jobs.length === 0 ? <p class="small">{t('ledger.none')}</p> : (
        <div class="list" role="list">
          {jobs.map((j) => {
            const here = j.deviceId === s.prefs.device_id;
            const early = j.nextTryAt != null && j.nextTryAt > Date.now();
            const priceTimeout = j.kind === 'prices' && j.lastError === 'timeout';
            const timeoutKey = (j as PriceTimeoutJob).deviceTimedOut ? 'err.device_timeout' : 'err.price_timeout';
            const errorKey = priceTimeout ? timeoutKey : j.lastError === 'rate_limited' ? 'wait.cloud' : j.lastError === 'offline' ? wait : 'err.cloud_refused';
            return (
              <div key={j.id} role="listitem" class="card" data-job={j.status}>
                <div class="row-line"><strong class="grow">{FEATURES.includes(j.feature) ? nameOf(j.feature) : j.kind}</strong><span class="chip plain">{t(STATE[j.status])}</span></div>
                {j.nextTryAt && j.status !== 'done' && <span class="small">{t('ledger.next_try', { time: time(j.nextTryAt) })}</span>}
                {j.lastError && <span class="small err">{t(errorKey, errorKey === 'wait.cloud' ? { time: time(j.nextTryAt ?? Date.now()) } : undefined)}</span>}
                {jobNote(j) && <span class="small" data-job-uncertain>{jobNote(j)}</span>}
                {!here && j.status !== 'done' && <span class="small">{t('ledger.on_phone')}</span>}
                {priceTimeout && here && <Button small onClick={() => go('prices')}>{t('gate.type_it')}</Button>}
                {here && (
                  <div class="row-btns">
                    {(((j.status === 'waiting' || j.status === 'waiting_quota') && !early) || j.status === 'blocked') && s.online && <Button small onClick={async () => { await app.hybrid.queue.runNow(j.id); await refreshWaiting(); }}>{t('ledger.try_now')}</Button>}
                    {(j.status === 'waiting' || j.status === 'waiting_quota') && <Button small onClick={async () => { await act('job_action', { action: 'cancel', kind: j.kind }, () => app.hybrid.queue.remove(j.id)); await refreshWaiting(); }}>{t('common.cancel')}</Button>}
                    {j.status === 'failed' && <Button small onClick={() => act('job_action', { action: 'retry', kind: j.kind }, async () => { if (j.uncertain) { await app.hybrid.queue.runNow(j.id); await refreshWaiting(); } else await retry(j); })}>{t('ledger.retry')}</Button>}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}
      {desk && <Button onClick={async () => { await navigator.clipboard?.writeText(ledgerText(counts, jobs)); setCopied(true); }}>{copied ? t('ledger.copied') : t('ledger.copy')}</Button>}
    </section>
  );
}
