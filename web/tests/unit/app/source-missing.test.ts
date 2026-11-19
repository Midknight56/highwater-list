/// <reference types="node" />
// Spec C R40, web half (Android needs none: firebase-ai's response always carries a source). The SDK answer names no
// source: the kit says cloud with sourceReported false, and the app shows "Source not reported" (chip.unknown), never
// "On this device", and the ledger counts no device success.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));
const features = () => import('../../../src/ai/features');

describe('R40 the returned source is missing', () => {
  it('a note whose answer names no source shows the unknown source and claims no device success', async () => {
    core = await boot('&device=available&seed=walkthrough');
    await openGate(core);
    const item = core.app.state.snap.items[0]!;
    core.app.demo!.scripts.push({ match: 'F3_note', steps: [{ text: `The ${item.name.toLowerCase()} was soaked by the flood.`, sourceReported: false }] as never });
    const f = await features();
    const out = await f.writeNote(item, 'soaked by the flood');
    expect(out.side).toBe('unknown');
    const counts = await core.app.hybrid.ledger.counts();
    expect(counts.F3_note?.device ?? 0, 'no device success is counted').toBe(0);
  });

  it('S20 Try it with no source reported shows the unknown source', async () => {
    core = await boot('&device=available');
    await openGate(core);
    core.app.demo!.scripts.push({ match: 'F3_note', steps: [{ text: 'A wet sofa.', sourceReported: false }] as never });
    const f = await features();
    const r = await f.tryDevice('Write one plain sentence for an insurance contents list. Item: sofa');
    expect(r).toMatchObject({ side: 'unknown' });
  });
});
