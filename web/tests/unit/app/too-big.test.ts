/// <reference types="node" />
// Spec C R15 (context overflow). On the free tier one prompt over the 250,000 input tokens per minute quota gets HTTP 429
// RESOURCE_EXHAUSTED, quotaId GenerateContentInputTokensPerModelPerMinute-FreeTier (receipt: kit INTERFACE.md, kit
// InputTokensTest.kt). A booklet that big fails after 1 call, as too_big, onto the typed manual path, with no rule cards.
// A small booklet that meets the same 429 is only rate limited and waits to try again.
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';
import strings from '../../../../shared/tables/strings.en.json';

const S = strings as Record<string, string>;
let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

const QUOTA_429 = {
  status: 429,
  message: 'You exceeded your current quota, please check your plan and billing details. * Quota exceeded for metric: ' +
    'generativelanguage.googleapis.com/generate_content_free_tier_input_token_count, limit: 250000, model: gemini-3.5-flash-lite, ' +
    'description: Generate content input tokens per minute limit exceeded on Free Tier. Please retry in 16.917853573s.',
  details: [
    { '@type': 'type.googleapis.com/google.rpc.QuotaFailure', violations: [{
      quotaMetric: 'generativelanguage.googleapis.com/generate_content_free_tier_input_token_count',
      quotaId: 'GenerateContentInputTokensPerModelPerMinute-FreeTier',
      quotaDimensions: { location: 'global', model: 'gemini-3.5-flash-lite' }, quotaValue: '250000' }] },
    { '@type': 'type.googleapis.com/google.rpc.RetryInfo', retryDelay: '16s' },
  ],
};

async function bookletJob(bytes: number) {
  core = await boot('&seed=walkthrough');
  await openGate(core);
  core.app.hybrid.queue.stop();
  core.app.demo!.scripts.push({ match: 'F4_booklet', steps: [{ error: QUOTA_429 }, { error: QUOTA_429 }, { error: QUOTA_429 }] });
  const { enqueue } = await import('../../../src/ai/jobs');
  const payload = { work_id: crypto.randomUUID(), source_id: 's1', source_sha256: 'x', pages: [{ page: 1, text: 'Contents limit $50,000.' }],
    parts: [{ base64: 'JVBERi0=', bytes, map: [1] }] };
  const job = (await enqueue('booklet', 'F4_booklet', payload as never, bytes))!;
  return job.id;
}

/** Queue passes with every waiting job due now, until done() holds (as jobs.test.ts runDue). */
async function runUntil(done: () => Promise<boolean>, ms = 9000) {
  const end = Date.now() + ms;
  for (;;) {
    for (const j of await core.app.hybrid.jobs.list()) if (j.status === 'waiting' || j.status === 'waiting_quota') await core.app.hybrid.jobs.update(j.id, { nextTryAt: 0 });
    await core.app.hybrid.queue.tick();
    if (await done()) return;
    if (Date.now() > end) throw new Error('runUntil: timed out');
    await new Promise((r) => setTimeout(r, 250));
  }
}

describe('R15 a booklet over the free tier input quota', () => {
  it('fails after 1 call as too big, onto the typed manual path, with no rule cards', async () => {
    const id = await bookletJob(3 * 250_000); // bytes / 3 reaches the 250,000 token quota
    const before = core.app.demo!.calls.length;
    const cards = Object.keys(core.app.state.snap.cards ?? {}).length;
    await runUntil(async () => (await core.app.hybrid.jobs.get(id))!.lastError !== null);
    // More passes: a too big job is never sent again.
    for (let i = 0; i < 3; i++) await runUntil(async () => true);
    const j = (await core.app.hybrid.jobs.get(id))!;
    expect(core.app.demo!.calls.length - before, 'one call, no retry').toBe(1);
    expect([j.status, j.lastError]).toEqual(['failed', 'too_big']);
    expect(Object.keys(core.app.state.snap.cards ?? {}).length, 'no rule cards').toBe(cards);
    expect(S['booklet.failed']).toBe('Could not read the booklet. Add your limits by hand.');
  }, 20000);

  it('a small booklet with the same 429 is rate limited and waits to try again', async () => {
    const id = await bookletJob(5_000);
    await runUntil(async () => (await core.app.hybrid.jobs.get(id))!.lastError !== null);
    const j = (await core.app.hybrid.jobs.get(id))!;
    expect(j.lastError).toBe('rate_limited');
    expect(j.status).not.toBe('failed');
  }, 20000);
});
