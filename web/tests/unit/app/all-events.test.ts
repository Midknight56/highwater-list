/// <reference types="node" />
// Spec A 7d: every event in the shared table is logged somewhere in the web app, and the events with no single button
// (refused answers, the wait and error lines, job changes) log only values the table allows (telemetry is strict).
import { describe, it, expect, afterAll } from 'vitest';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import events from '../../../../shared/tables/events.json';
import { boot, stop } from './boot';

const core = await boot('&device=available');
afterAll(() => stop(core));
const last = (n: string) => core.app.events.filter((e) => e.name === n).at(-1);

function source(dir: string): string {
  return readdirSync(dir).map((f) => {
    const p = join(dir, f);
    return statSync(p).isDirectory() ? source(p) : /\.tsx?$/.test(f) ? readFileSync(p, 'utf8') : '';
  }).join('\n');
}

describe('every event is logged', () => {
  it('each event in the table appears in the web code', () => {
    const src = source(fileURLToPath(new URL('../../../src', import.meta.url)));
    const literal = new Set([...src.matchAll(/'([a-z_]+)'/g)].map((m) => m[1]));
    const pairs = new Set([...src.matchAll(/\bact\('([a-z_]+)'/g)].flatMap((m) => [`${m[1]}_start`, `${m[1]}_end`]));
    // restore_start and restore_end come with the restore of a saved copy (16.A8), the next branch.
    const missing = Object.keys(events).filter((k) => !literal.has(k) && !pairs.has(k) && k !== 'restore_start' && k !== 'restore_end');
    expect(missing).toEqual([]);
  });

  it('a refused answer logs check_reject with a listed reason; free text becomes unknown', async () => {
    const { logReject } = await import('../../../src/app/events');
    logReject({ feature: 'F2_line', source: 'device', ok: false, rejectReason: 'digits', failure: 'bad_output' } as never);
    expect(last('check_reject')?.params).toEqual({ feature: 'f2', reason: 'digits' });
    logReject({ feature: 'F8_price', source: 'cloud', ok: false, rejectReason: 'a lamp at 4 dollars', failure: 'bad_output' } as never);
    expect(last('check_reject')?.params).toEqual({ feature: 'f8', reason: 'unknown' });
  });

  it('a spent quota logs the wait line and the error line; no signal logs offline', async () => {
    const { logWhy } = await import('../../../src/app/events');
    logWhy('f2', 'quota');
    expect(last('wait_cloud_shown')?.params).toEqual({ feature: 'f2' });
    expect(last('error_shown')?.params).toEqual({ code: 'http_429' });
    logWhy('f8', 'offline');
    expect(last('error_shown')?.params).toEqual({ code: 'offline' });
    const before = core.app.events.length;
    logWhy('f2', undefined);
    expect(core.app.events.length).toBe(before);
  });

  it('a job logs each change of state once', async () => {
    const { logJobChanges } = await import('../../../src/app/events');
    const job = (status: string, lastError: string | null = null) => ({ id: 'j-ev', kind: 'booklet', status, lastError }) as never;
    logJobChanges([job('waiting')]);
    logJobChanges([job('waiting_quota', 'http_429')]);
    expect(last('job_wait')?.params).toEqual({ kind: 'booklet', reason: 'http_429' });
    const n = core.app.events.filter((e) => e.name === 'job_wait').length;
    logJobChanges([job('waiting_quota', 'http_429')]);
    expect(core.app.events.filter((e) => e.name === 'job_wait').length).toBe(n);
    logJobChanges([job('failed', 'schema')]);
    expect(last('job_fail')?.params).toEqual({ kind: 'booklet', reason: 'schema' });
    expect(last('booklet_end')?.params).toEqual({ pages: 0, kept: 0, dropped: 0, state: 'failed' });
  });
});
