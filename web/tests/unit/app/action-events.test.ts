/// <reference types="node" />
// Spec A 16.A9: each action logs <name>_start, then exactly one <name>_end with result success, failed, cancelled or
// blocked. The app's telemetry is strict (an unlisted name or value throws), so these calls also check the values.
import { describe, it, expect, afterAll } from 'vitest';
import { readFileSync } from 'node:fs';
import { boot, stop } from './boot';

const core = await boot('&device=available');
afterAll(() => stop(core));
const names = () => core.app.events.map((e) => e.name);
const last = (n: string) => core.app.events.filter((e) => e.name === n).at(-1)!;

describe('16.A9 action events', () => {
  it('act logs start, then one end with the result; a failed save ends as failed', async () => {
    const { act } = await import('../../../src/app/act');
    const before = names().length;
    const r = await act('claim_edit', {}, async () => 7);
    expect(r).toBe(7);
    expect(names().slice(before)).toEqual(['claim_edit_start', 'claim_edit_end']);
    expect(last('claim_edit_end').params).toEqual({ result: 'success' });
    await act('room_change', { action: 'delete' }, async () => ({ has: 2 }), (x) => ('has' in x ? 'blocked' : 'success'));
    expect(last('room_change_end').params).toEqual({ action: 'delete', result: 'blocked' });
    const bad = await act('room_change', { action: 'rename' }, async () => { throw new Error('disk'); });
    expect(bad).toBeUndefined();
    expect(last('room_change_end').params).toEqual({ action: 'rename', result: 'failed' });
  });

  it('loading the walkthrough logs its pair', async () => {
    const { loadWalkthrough } = await import('../../../src/app/account');
    for (const i of core.app.repo.snap().items) await core.app.repo.deleteItem(i.id);
    expect(await loadWalkthrough()).toBe(true);
    expect(last('walkthrough_end').params).toEqual({ result: 'success' });
    expect(names().lastIndexOf('walkthrough_start')).toBeLessThan(names().lastIndexOf('walkthrough_end'));
  });

  it('every 16.A9 action is logged where it happens', () => {
    const src = (f: string) => readFileSync(new URL(`../../../src/${f}`, import.meta.url), 'utf8');
    const sites: Array<[string, string]> = [
      ['screens/S02Setup.tsx', "act('claim_create'"],
      ['screens/S19More.tsx', "act('claim_edit'"],
      ['screens/S03List.tsx', "act('room_change', { action: 'add' }"],
      ['screens/S04Room.tsx', "act('room_change', { action: 'rename' }"],
      ['screens/S04Room.tsx', "act('room_change', { action: 'move' }"],
      ['screens/S04Room.tsx', "act('room_change', { action: 'delete' }"],
      ['screens/S04Room.tsx', "act('item_change', { action: 'keep'"],
      ['screens/S04Room.tsx', "act('item_change', { action: 'drop'"],
      ['screens/S04Room.tsx', "act('item_change', { action: 'delete'"],
      ['screens/S05Photo.tsx', "act('item_change', { action: 'keep'"],
      ['screens/S06Line.tsx', "act('item_change', { action: 'keep'"],
      ['screens/S07Item.tsx', "act('item_change', { action: isNew ? 'manual' : 'edit'"],
      ['screens/S07Item.tsx', "act('item_change', { action: 'delete'"],
      ['screens/S07Item.tsx', "act('photo_action', { action: 'attach' }"],
      ['screens/S24Photo.tsx', "act('photo_action', { action: 'remove' }"],
      ['screens/S14Card.tsx', "act('rule_change', { action: inUse ? 'activate' : 'deactivate'"],
      ['screens/S19More.tsx', "act('sync_change', { on: '1' }"],
      ['screens/S19More.tsx', "act('sync_change', { on: '0' }"],
      ['app/account.ts', "act('walkthrough'"],
      ['app/copy.ts', "act('archive', { action: 'save' }"],
      ['screens/S22Ledger.tsx', "act('job_action', { action: 'retry'"],
      ['screens/S22Ledger.tsx', "act('job_action', { action: 'cancel'"],
    ];
    const missing = sites.filter(([f, s]) => !src(f).includes(s)).map(([f, s]) => `${f}: ${s}`);
    expect(missing).toEqual([]);
  });
});
