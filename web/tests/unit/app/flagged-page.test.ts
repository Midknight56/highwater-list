/// <reference types="node" />
// Spec A R05 (S13): a PDF page flagged "Looks personal" that is ticked back in anyway is never queued. enqueue scans
// every booklet page again with the personal page values; a page with none of them still goes (the control).
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));
const jobsMod = () => import('../../../src/ai/jobs');
const payload = (pages: Array<{ page: number; text: string }>) => ({ work_id: crypto.randomUUID(), source_id: 's1', source_sha256: 'x', pages, parts: [{ base64: 'JVBERi0=', bytes: 5, map: pages.map((p) => p.page) }] });

describe('R05 a flagged page is never sent', () => {
  it('a page with a personal value, ticked back in, makes no job', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    await core.savePersonal({ insured_name: '', address: '', policy_number: 'HX-4471-0092', claim_number: '', contents_limit_minor: null, updated_at: 'x' } as never);
    const { enqueue } = await jobsMod();
    core.app.hybrid.queue.stop();
    const j = await enqueue('booklet', 'F4_booklet', payload([{ page: 1, text: 'Proof of loss within 60 days.' }, { page: 2, text: 'Policy number HX-4471-0092. Named insured.' }]), 5);
    expect(j).toBeNull();
    expect(await core.app.hybrid.jobs.list()).toEqual([]);
  });

  it('pages with no personal value are queued (control)', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    await core.savePersonal({ insured_name: '', address: '', policy_number: 'HX-4471-0092', claim_number: '', contents_limit_minor: null, updated_at: 'x' } as never);
    const { enqueue } = await jobsMod();
    core.app.hybrid.queue.stop();
    const j = await enqueue('booklet', 'F4_booklet', payload([{ page: 1, text: 'Proof of loss within 60 days.' }]), 5);
    expect(j).not.toBeNull();
    expect((await core.app.hybrid.jobs.list()).length).toBe(1);
  });
});
