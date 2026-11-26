import { describe, expect, it } from 'vitest';
import { syncLoop } from '../../src/app/syncLoop';

/** A round that waits until the test lets it go, then throws or finishes. */
function heldRound(outcomes: ('throw' | 'ok')[]) {
  const calls: number[] = [];
  let release: () => void = () => {};
  const round = async () => {
    calls.push(calls.length + 1);
    const outcome = outcomes[calls.length - 1] ?? 'ok';
    if (calls.length === 1) await new Promise<void>((resolve) => { release = resolve; });
    if (outcome === 'throw') throw new Error('round failed');
    return true;
  };
  return { calls, round, release: () => release() };
}

describe('sync loop', () => {
  it('still runs a sync asked for during a round that throws', async () => {
    const held = heldRound(['throw', 'ok']);
    let done = 0;
    const kick = syncLoop(held.round, async () => { done++; });
    const first = kick();
    void kick();
    held.release();
    await first;
    expect(held.calls).toEqual([1, 2]);
    expect(done).toBe(1);
  });

  it('stops after a round that throws when no sync was asked for during it', async () => {
    const held = heldRound(['throw']);
    const kick = syncLoop(held.round, async () => {});
    const first = kick();
    held.release();
    await first;
    expect(held.calls).toEqual([1]);
  });

  it('starts again on the next ask after a round that threw', async () => {
    const held = heldRound(['throw', 'ok']);
    const kick = syncLoop(held.round, async () => {});
    const first = kick();
    held.release();
    await first;
    await kick();
    expect(held.calls).toEqual([1, 2]);
  });

  it('stops when a round says stop, even if a sync was asked for', async () => {
    let calls = 0;
    let release: () => void = () => {};
    const kick = syncLoop(async () => {
      calls++;
      await new Promise<void>((resolve) => { release = resolve; });
      return false;
    }, async () => {});
    const first = kick();
    void kick();
    release();
    await first;
    expect(calls).toBe(1);
  });
});
