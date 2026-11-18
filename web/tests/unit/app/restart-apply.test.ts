/// <reference types="node" />
// Spec A R09: the app dies after the job's result is saved (the job is "done"), before it is applied. The restart
// applies it once, from the stored result, with no new call; a second pass, or the finish step running late, adds
// nothing.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

describe('R09 restart after the result was saved', () => {
  it('applies the saved result once', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const jobs = await import('../../../src/ai/jobs');
    core.app.hybrid.queue.stop();
    const quote = 'Jewelry is covered up to 1,500 dollars.';
    const p = { work_id: crypto.randomUUID(), source_id: 'src-r09', source_sha256: 'x', pages: [{ page: 1, text: `Section 1. ${quote}` }], parts: [{ base64: 'JVBERi0=', bytes: 5, map: [1] }] };
    await core.app.store.put('private', 'policy_source', { source_id: 'src-r09', left_out: 0, unreadable: 0, pages: 1 });
    const before = core.app.state.snap.cards.length;
    const result = { parts: [{ i: 0, cards: [{ kind: 'sub_limit', title: 'Jewelry limit', quote, page: 1, amount_text: '1,500 dollars', timing_text: null }], model: 'm' }] };
    // What the crash leaves: the payload and its job id link (as enqueue stores them) and the job saved as done.
    const job = { id: 'job-r09', kind: 'booklet', feature: 'F4_booklet', status: 'done', attempts: 1, modelIndex: 0, quotaHits: 0, nextTryAt: null,
      claimedBy: null, claimUntil: null, deviceId: core.app.state.prefs.device_id, payload: null, payloadRef: null, bytes: 5, approved: true,
      lastError: null, result, createdAt: 1, updatedAt: 2 };
    await core.app.store.put('work', `work/${p.work_id}/payload.json`, p);
    await core.app.store.put('work', `workid:${job.id}`, p.work_id);
    await core.app.hybrid.jobs.add(job as never);
    const calls = core.app.demo!.calls.length;
    await jobs.applyUnfinished();
    expect(core.app.state.snap.cards.length).toBe(before + 1);
    await jobs.applyUnfinished();
    await jobs.onJobFinished((await core.app.hybrid.jobs.list()).find((j) => j.id === job.id)!);
    expect(core.app.state.snap.cards.length, 'once').toBe(before + 1);
    expect(core.app.demo!.calls.length, 'no new call').toBe(calls);
  });
});
