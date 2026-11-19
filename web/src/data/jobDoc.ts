// The small status mirror of a cloud job in Firestore (16.A3); the authoritative record stays local.
// Kept apart from ai/jobs.ts so tests can build it without the app.
import type { Job } from '@kit';
import type { JobDoc } from './repo';

const STATE: Record<Job['status'], JobDoc['state']> = { waiting: 'queued', running: 'running', waiting_quota: 'waiting_quota', done: 'done', failed: 'failed', removed: 'cancelled', blocked: 'paused', superseded: 'cancelled' }; // Highwater queues no source version: never superseded here
const ERR: Record<string, JobDoc['last_error']> = { offline: 'offline', rate_limited: 'http_429', server_busy: 'http_503', app_check: 'http_401', unauthenticated: 'http_401', forbidden: 'http_403', too_big: 'http_413', bad_output: 'check_failed' };

/** The mirror record for one job, as it goes to Firestore (tests save it for the rules replay). */
export function jobDoc(job: Job, workId: string, prev: JobDoc | undefined, deviceId: string, now: string): JobDoc {
  return {
    id: workId, schema_version: 1, kind: job.kind as JobDoc['kind'], state: STATE[job.status], device_id: deviceId,
    payload_ref: `work/${workId}`, payload_bytes: Math.min(job.bytes, 20_000_000), attempts: Math.min(job.attempts, 20), model_index: Math.min(job.modelIndex, 5),
    next_try_at: job.nextTryAt ? new Date(job.nextTryAt).toISOString() : null, last_error: job.lastError ? ERR[job.lastError] ?? 'unknown' : null,
    created_at: prev?.created_at ?? new Date(job.createdAt).toISOString(), updated_at: now,
  };
}
