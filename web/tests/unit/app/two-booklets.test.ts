/// <reference types="node" />
// Spec A R08: two jobs built from different booklet files each keep their own hash, bytes and page map.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

describe('R08 two booklets', () => {
  it('each queued payload keeps its own hash, bytes and page map', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const { enqueue } = await import('../../../src/ai/jobs');
    core.app.hybrid.queue.stop();
    const a = { work_id: crypto.randomUUID(), source_id: 'sa', source_sha256: 'sha-a', pages: [{ page: 1, text: 'Jewelry up to 1,500.' }, { page: 3, text: 'Proof of loss within 60 days.' }], parts: [{ base64: 'JVBERi1h', bytes: 6, map: [1, 3] }] };
    const b = { work_id: crypto.randomUUID(), source_id: 'sb', source_sha256: 'sha-b', pages: [{ page: 2, text: 'Flood is excluded.' }], parts: [{ base64: 'JVBERi1iYmJi', bytes: 9, map: [2] }] };
    const ja = (await enqueue('booklet', 'F4_booklet', a, 6))!;
    const jb = (await enqueue('booklet', 'F4_booklet', b, 9))!;
    expect(ja.id).not.toBe(jb.id);
    const read = async (id: string) => {
      const workId = await core.app.store.get<string>('work', `workid:${id}`);
      return core.app.store.get<typeof a>('work', `work/${workId}/payload.json`);
    };
    const pa = (await read(ja.id))!;
    const pb = (await read(jb.id))!;
    expect([pa.source_sha256, pa.parts[0]!.bytes, pa.parts[0]!.map, pa.parts[0]!.base64]).toEqual(['sha-a', 6, [1, 3], 'JVBERi1h']);
    expect([pb.source_sha256, pb.parts[0]!.bytes, pb.parts[0]!.map, pb.parts[0]!.base64]).toEqual(['sha-b', 9, [2], 'JVBERi1iYmJi']);
  });
});
