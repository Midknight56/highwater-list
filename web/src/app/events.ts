// Events with no single button: a model answer the checks refused, the cloud wait and error lines a read shows, and
// queued jobs that wait, finish or fail. Values come from the shared events table; free text never reaches telemetry.
import events from '@shared/tables/events.json';
import type { Job } from '../../kit/types';
import type { LedgerRow } from '../../kit/interfaces';
import { app } from './core';

type Table = Record<string, Record<string, string[] | string>>;
const table = events as unknown as Table;

/** A reason as the events table names it, or "unknown". */
export function reasonValue(event: string, raw: string | null | undefined): string {
  const allowed = table[event]?.reason;
  return raw && Array.isArray(allowed) && allowed.includes(raw) ? raw : 'unknown';
}

/** "F2_line" gives "f2". */
export const featureCode = (id: string) => id.split('_')[0]!.toLowerCase();

/** The router's ledger row: a refused answer logs check_reject. */
export function logReject(row: LedgerRow) {
  if (!row.rejectReason) return;
  app.telemetry.log('check_reject', { feature: featureCode(row.feature), reason: reasonValue('check_reject', row.rejectReason) });
}

/** A read that did not come back: the wait line for a spent quota, and the error line. */
export function logWhy(feature: string, why: string | undefined) {
  if (why === 'quota') app.telemetry.log('wait_cloud_shown', { feature });
  const code = why === 'offline' ? 'offline' : why === 'quota' ? 'http_429' : why === 'checks' ? 'check_failed' : why === 'refused' ? 'unknown' : null;
  if (code) app.telemetry.log('error_shown', { code });
}

const KINDS = ['booklet', 'prices', 'photo_read'];
const seen = new Map<string, Job['status']>();

/** Each job's change of state, once: job_wait (spent quota), job_done, job_fail; a failed booklet ends its booklet. */
export function logJobChanges(jobs: Job[]) {
  for (const j of jobs) {
    const was = seen.get(j.id);
    seen.set(j.id, j.status);
    if (was === undefined || was === j.status || !KINDS.includes(j.kind)) continue;
    const kind = j.kind;
    if (j.status === 'waiting_quota') app.telemetry.log('job_wait', { kind, reason: reasonValue('job_wait', j.lastError) });
    else if (j.status === 'done') app.telemetry.log('job_done', { kind });
    else if (j.status === 'failed') {
      app.telemetry.log('job_fail', { kind, reason: reasonValue('job_fail', j.lastError) });
      if (kind === 'booklet') app.telemetry.log('booklet_end', { pages: 0, kept: 0, dropped: 0, state: 'failed' });
    }
  }
}
