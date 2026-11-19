/// <reference types="node" />
// Spec A R12: a price result arrives after the person confirmed a price. Their price stays; the late range is skipped
// and counted, so the screen says some items changed.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

describe('R12 a late price range after a confirmed price', () => {
  it('keeps the confirmed price and skips the range', async () => {
    core = await boot('&seed=walkthrough');
    const item = core.app.state.snap.items.find((i) => i.price_state === 'none') ?? core.app.state.snap.items[0]!;
    await core.app.repo.updateItem(item.id, { price_state: 'none', unit_price_minor: null, est_low_minor: null, est_high_minor: null });
    const asked = [core.app.state.snap.items.find((i) => i.id === item.id)!];
    // The person confirms 125.00 before the answer lands.
    await core.app.repo.updateItem(item.id, { price_state: 'confirmed', unit_price_minor: 12500 });
    const { applyRanges } = await import('../../../src/ai/jobs');
    expect(await applyRanges(asked, new Map([[item.id, { low: 2000, high: 4000, side: 'cloud' }]]))).toBe(1);
    expect(core.app.state.snap.items.find((i) => i.id === item.id)).toMatchObject({ price_state: 'confirmed', unit_price_minor: 12500, est_low_minor: null, est_high_minor: null });
  });
});
