/// <reference types="node" />
// 16.A2: every send checks consent again, right before it goes. A queued job sends only with its own Send (a grant
// for its exact content) while the cloud is open. Cloud help off takes the grants back; a later yes does not revive
// them. A job with no grant never sends.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';
import type { FakeStep } from '../../../kit/fakeModel';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));
const jobsMod = () => import('../../../src/ai/jobs');
const payload = () => ({ work_id: crypto.randomUUID(), source_id: 's1', source_sha256: 'x', pages: [{ page: 1, text: 'Proof of loss within 60 days.' }], parts: [{ base64: 'JVBERi0=', bytes: 5, map: [1] }] });
const sends = () => core.app.demo!.calls.filter((c) => c.feature === 'F4_booklet').length;

/** Ticks the queue until no job is waiting or running (the queue may already be running one on its own). */
async function runOnce() {
  const end = Date.now() + 9000;
  for (;;) {
    const jobs = await core.app.hybrid.jobs.list();
    if (!jobs.some((j) => j.status === 'waiting' || j.status === 'running')) return;
    if (Date.now() > end) throw new Error('runOnce: timed out');
    for (const j of jobs) if (j.status === 'waiting') await core.app.hybrid.jobs.update(j.id, { nextTryAt: 0 });
    await core.app.hybrid.queue.tick();
    await new Promise((r) => setTimeout(r, 250));
  }
}
const jobOf = async (id: string) => (await core.app.hybrid.jobs.list()).find((j) => j.id === id);

describe('a queued job sends only with a yes that still stands', () => {
  it('with its own Send it sends (control)', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    core.app.demo!.scripts.push({ match: 'F4_booklet', steps: [{ text: '{"cards":[],"more_possible":false}' }] as FakeStep[] });
    const { enqueue } = await jobsMod();
    core.app.hybrid.queue.stop();
    await enqueue('booklet', 'F4_booklet', payload(), 5);
    await runOnce();
    expect(sends()).toBe(1);
  });

  it('a job whose yes is gone (no grant) never sends, and fails', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const { enqueue } = await jobsMod();
    core.app.hybrid.queue.stop();
    const j = (await enqueue('booklet', 'F4_booklet', payload(), 5))!;
    await core.saveConsent({ file_grants: [] });
    await runOnce();
    expect(sends()).toBe(0);
    expect((await jobOf(j.id))?.status).toBe('failed');
  });

  it('Cloud help off then on again: a job left in the queue does not send on the new yes', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const { grantJob, grantFor } = await jobsMod();
    core.app.hybrid.queue.stop();
    const p = payload();
    await grantJob(p);
    await core.saveConsent({ cloud_help_on: false });
    expect(core.app.state.consent.file_grants).toEqual([]);
    expect(await grantFor(p)).toBeNull();
    // A job that outlived the off (the Signed First case): queued straight into the kit queue with its payload.
    await core.app.store.put('work', `work/${p.work_id}/payload.json`, p);
    const j = await core.app.hybrid.queue.enqueue('booklet', 'F4_booklet', p as never, { private: true, bytes: 5 });
    await core.saveConsent({ cloud_help_on: true });
    for (let i = 0; i < 3; i++) { await core.app.hybrid.jobs.update(j.id, { nextTryAt: 0 }); await core.app.hybrid.queue.tick(); }
    // The kit runs only an approved job or one a standing yes covers (kit 882ee5a); the handler's grant check is the
    // second guard. Either way it never sends.
    expect(sends()).toBe(0);
    expect((await jobOf(j.id))?.status).not.toBe('done');
  });

  it('a retry of the same content keeps its yes only while the yes stands', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const { grantJob, grantFor } = await jobsMod();
    const p = payload();
    await grantJob(p);
    expect(await grantFor({ ...p, work_id: crypto.randomUUID() })).not.toBeNull();
    await core.saveConsent({ cloud_help_on: false });
    await core.saveConsent({ cloud_help_on: true });
    expect(await grantFor({ ...p, work_id: crypto.randomUUID() })).toBeNull();
  });
});
