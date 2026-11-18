// Room order (spec A 16.A9): Move up and Move down, as iPhone AppModel+Claim.swift moveRoom. The order is saved, so it
// holds after a reload, and the first room cannot move up nor the last down.
import { describe, it, expect, afterAll } from 'vitest';
import { boot, stop } from './boot';

const core = await boot('&device=available');
afterAll(() => stop(core));

const names = () => core.app.repo.snap().rooms.map((r) => r.name);

describe('room order', () => {
  it('Move up and Move down swap neighbours, keep the order on reload, and stop at the ends', async () => {
    if (!core.app.repo.snap().claim) {
      await core.app.repo.createClaim({ loss_date: '2026-11-01', cause: 'flood', currency: 'CAD', currency_places: 2, home_kind: 'house' });
    }
    const before = names();
    expect(before.length).toBeGreaterThan(2);
    const second = core.app.repo.snap().rooms[1]!;
    await core.app.repo.moveRoom(second.id, -1);
    expect(names()).toEqual([before[1], before[0], ...before.slice(2)]);
    await core.app.repo.moveRoom(second.id, -1); // already first: nothing moves
    expect(names()).toEqual([before[1], before[0], ...before.slice(2)]);
    const last = core.app.repo.snap().rooms.at(-1)!;
    await core.app.repo.moveRoom(last.id, 1); // already last: nothing moves
    await core.app.repo.moveRoom(second.id, 1);
    expect(names()).toEqual(before);
    await core.app.repo.moveRoom(second.id, 1);
    await core.app.repo.load();
    expect(names()).toEqual([before[0], before[2], before[1], ...before.slice(3)]);
  });

  it('the room sheet offers Move up and Move down', async () => {
    const { readFileSync } = await import('node:fs');
    const src = readFileSync(new URL('../../../src/screens/S04Room.tsx', import.meta.url), 'utf8');
    expect(src).toContain("t('room.move_up')");
    expect(src).toContain("t('room.move_down')");
  });
});
