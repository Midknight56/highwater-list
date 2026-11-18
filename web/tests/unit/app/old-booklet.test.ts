/// <reference types="node" />
// Spec A R25: a new booklet completes before the old job. The old job's result cannot add cards or replace the new
// booklet's result line.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

describe('R25 an old booklet job finishing late', () => {
  it('adds no cards and leaves the new result line', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const jobs = await import('../../../src/ai/jobs');
    core.app.hybrid.queue.stop();
    const quote = 'Jewelry is covered up to 1,500 dollars.';
    const old = { work_id: crypto.randomUUID(), source_id: 'src-old', source_sha256: 'a', pages: [{ page: 1, text: `Section 1. ${quote}` }], parts: [{ base64: 'JVBERi0=', bytes: 5, map: [1] }] };
    // The new booklet is in use, and its result is saved.
    await core.app.store.put('private', 'policy_source', { source_id: 'src-new', left_out: 0, unreadable: 0, pages: 1 });
    const newLine = { source_id: 'src-new', found: 2, dropped: 0, left: [], failedParts: 0, pages_sent: 1, at: 'x' };
    await core.app.store.put('private', 'booklet_result', newLine);
    const before = core.app.state.snap.cards.length;
    const result = { parts: [{ i: 0, cards: [{ kind: 'sub_limit', title: 'Jewelry limit', quote, page: 1, amount_text: '1,500 dollars', timing_text: null }], model: 'm' }] };
    const job = { id: 'job-r25', kind: 'booklet', feature: 'F4_booklet', status: 'done', attempts: 1, modelIndex: 0, quotaHits: 0, nextTryAt: null,
      claimedBy: null, claimUntil: null, deviceId: core.app.state.prefs.device_id, payload: null, payloadRef: null, bytes: 5, approved: true,
      lastError: null, result, createdAt: 1, updatedAt: 2 };
    await core.app.store.put('work', `work/${old.work_id}/payload.json`, old);
    await core.app.store.put('work', `workid:${job.id}`, old.work_id);
    await jobs.onJobFinished(job as never);
    expect(core.app.state.snap.cards.length, 'no cards from the old booklet').toBe(before);
    expect(await core.app.store.get('private', 'booklet_result')).toEqual(newLine);
  });
});
