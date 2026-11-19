/// <reference types="node" />
// Spec A R39: a queued cloud job that keeps failing is tried 20 times (attempt 20 is allowed). Attempt 21 runs only
// after a new explicit action (Try now, queue.runNow). Android: AttemptCapTest.
import { describe, it, expect, afterEach, vi } from 'vitest';
import { boot, stop, openGate } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => { vi.restoreAllMocks(); return stop(core); });

// The queue keeps 4 s between calls (queue_min_gap_ms). Each pass moves the clock 10 s on instead of waiting.
let ahead = 0;

// A failure with no HTTP status (the kit's "other"): one attempt each, no retry inside the try (a 503 has those).
const FAIL = { message: 'The request did not finish.' };

/** `n` queue passes, each with every waiting job due now (as too-big.test.ts runUntil). */
async function passes(n: number) {
  for (let i = 0; i < n; i++) {
    ahead += 10_000;
    for (const j of await core.app.hybrid.jobs.list()) if (j.status === 'waiting' || j.status === 'waiting_quota') await core.app.hybrid.jobs.update(j.id, { nextTryAt: 0 });
    await core.app.hybrid.queue.tick();
    await idle();
  }
}

/** A tick starts the call and does not wait for it (the demo answer takes 150 ms): waits until no job is running. */
async function idle() {
  for (let i = 0; i < 150 && (await core.app.hybrid.jobs.list()).some((j) => j.status === 'running'); i++) await new Promise((r) => setTimeout(r, 20));
  if ((await core.app.hybrid.jobs.list()).some((j) => j.status === 'running')) throw new Error('a job stayed running');
}

describe('R39 a cloud job that keeps failing', () => {
  it('is tried 20 times, then attempt 21 needs Try now', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    core.app.hybrid.queue.stop();
    const real = Date.now.bind(Date);
    vi.spyOn(Date, 'now').mockImplementation(() => real() + ahead);
    core.app.demo!.scripts.push({ match: 'F4_booklet', steps: Array.from({ length: 40 }, () => ({ error: FAIL })) });
    const { enqueue } = await import('../../../src/ai/jobs');
    const payload = { work_id: crypto.randomUUID(), source_id: 's1', source_sha256: 'x', pages: [{ page: 1, text: 'Contents limit $50,000.' }],
      parts: [{ base64: 'JVBERi0=', bytes: 5_000, map: [1] }] };
    const id = (await enqueue('booklet', 'F4_booklet', payload as never, 5_000))!.id;
    const before = core.app.demo!.calls.length;
    const sends = () => core.app.demo!.calls.length - before;

    await passes(30);
    const failed = (await core.app.hybrid.jobs.get(id))!;
    expect(sends(), 'attempt 20 is allowed, then it stops').toBe(20);
    expect([failed.status, failed.attempts, failed.lastError]).toEqual(['failed', 20, 'other']);

    await passes(5);
    expect(sends(), 'no attempt 21 by itself').toBe(20);

    ahead += 10_000;
    await core.app.hybrid.queue.runNow(id); // Try now runs the job itself
    await idle();
    expect(sends(), 'attempt 21 after the explicit Try now').toBe(21);
  }, 30000);
});
