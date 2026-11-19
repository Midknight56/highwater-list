/// <reference types="node" />
// Spec A R10: the app dies after dispatch with no saved response. The job shows an uncertain prior attempt and is not
// sent again by itself; only Try now sends it.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';
import strings from '../../../../shared/tables/strings.en.json';

const S = strings as Record<string, string>;
let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

describe('R10 a run that lapsed with no saved answer', () => {
  it('is held as uncertain, with no automatic resend, and says so', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const { jobNote } = await import('../../../src/ai/jobNote');
    core.app.hybrid.queue.stop();
    // What the crash leaves: a job still "running" whose lease has run out, with no saved answer.
    const job = { id: 'job-r10', kind: 'booklet', feature: 'F4_booklet', status: 'running', attempts: 1, modelIndex: 0, quotaHits: 0, nextTryAt: null,
      claimedBy: core.app.state.prefs.device_id, claimUntil: 1, deviceId: core.app.state.prefs.device_id, payload: { x: 1 }, payloadRef: null, bytes: 5,
      approved: true, lastError: null, result: null, createdAt: 1, updatedAt: 1 };
    await core.app.hybrid.jobs.add(job as never);
    const calls = core.app.demo!.calls.length;
    await core.app.hybrid.queue.tick();
    await core.app.hybrid.queue.tick();
    const held = (await core.app.hybrid.jobs.get(job.id))!;
    expect(core.app.demo!.calls.length, 'no automatic resend').toBe(calls);
    expect([held.status, held.uncertain]).toEqual(['failed', true]);
    expect(jobNote(held)).toBe(S['job.uncertain']);
    expect(S['job.uncertain']).toMatch(/may have reached the cloud/);
    expect(jobNote({ ...held, uncertain: false })).toBe(null);
  });

  it('is held as uncertain while offline too', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    core.app.hybrid.queue.stop();
    const job = { id: 'job-r10-off', kind: 'booklet', feature: 'F4_booklet', status: 'running', attempts: 1, modelIndex: 0, quotaHits: 0, nextTryAt: null,
      claimedBy: core.app.state.prefs.device_id, claimUntil: 1, deviceId: core.app.state.prefs.device_id, payload: { x: 1 }, payloadRef: null, bytes: 5,
      approved: true, lastError: null, result: null, createdAt: 1, updatedAt: 1 };
    await core.app.hybrid.jobs.add(job as never);
    (core.app.signal as unknown as { set(on: boolean): void }).set(false);
    expect(core.app.signal.online()).toBe(false);
    const calls = core.app.demo!.calls.length;
    await core.app.hybrid.queue.tick();
    const held = (await core.app.hybrid.jobs.get(job.id))!;
    expect([held.status, held.uncertain]).toEqual(['failed', true]);
    expect(core.app.demo!.calls.length).toBe(calls);
  });
});
