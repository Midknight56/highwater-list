// Two cloud asks at once (a typed line and a damage note): the What goes up sheet shows one at a time, the second
// waits its turn, and both get their answer. Before, the second overwrote the first, and the first waited forever.
import { describe, it, expect, afterAll } from 'vitest';
import { boot, stop } from './boot';

const core = await boot('&device=available');
afterAll(() => stop(core));

const tick = () => new Promise((r) => setTimeout(r, 0));
const within = <T>(p: Promise<T>) => Promise.race([p, new Promise<'hung'>((r) => setTimeout(() => r('hung'), 2000))]);

describe('What goes up: two asks at once', () => {
  it('shows one sheet at a time and both asks end', async () => {
    const { askUp, app } = await import('../../../src/app/core');
    const desc = (feature: string) => ({ feature, text: 'x', textBytes: 1, attachments: [] }) as never;
    const line = askUp(desc('F2_line'));
    const note = askUp(desc('F3_note'));
    await tick();
    expect((app.state.ask?.desc as { feature: string } | undefined)?.feature).toBe('F2_line');
    app.state.ask!.resolve('send');
    await tick();
    expect((app.state.ask?.desc as { feature: string } | undefined)?.feature).toBe('F3_note');
    app.state.ask!.resolve('not_now');
    expect(await within(line)).toBe('send');
    expect(await within(note)).toBe('not_now');
    expect(app.state.ask).toBeNull();
  });
});
