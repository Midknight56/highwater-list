import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop } from './boot';

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));

// A judge may press Copy on the ledger and paste it: no feature id, state word or error code may show raw.
describe('the ledger copy', () => {
  it('names the feature, the state and the last error in words', async () => {
    core = await boot('');
    const { ledgerText } = await import('../../../src/screens/S22Ledger');
    const base = { id: 'j1', feature: 'F4_booklet', kind: 'booklet', attempts: 2, nextTryAt: Date.now() + 60_000, bytes: 10, deviceId: 'd' };
    const jobs = ['rate_limited', 'server_busy', 'offline', 'timeout', 'auth'].map((lastError, i) => ({ ...base, id: `j${i}`, status: 'waiting_quota', lastError }));
    const text = ledgerText({}, jobs as never);
    for (const code of ['F4_booklet', 'waiting_quota', 'rate_limited', 'server_busy', 'timeout', '\toffline', '\tauth']) expect(text, code).not.toContain(code);
  });
});
