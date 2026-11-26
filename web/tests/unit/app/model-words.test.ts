/// <reference types="node" />
// A phone model answers in Markdown ("1. **Circle**"). Every place that shows model words shows plain text: the marks
// go and the words stay, in what is shown and in what is kept. The person's own words are never changed.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, it, expect, afterEach } from 'vitest';
import { boot, stop, openGate } from './boot';

const wording = readFileSync(resolve(process.cwd(), '..', 'shared', 'fixtures', 'walkthrough', 'policy-wording.txt'), 'utf8');
const pages = wording.split(/\n(?=Page \d+\n)/).map((b) => b.trim()).filter(Boolean).map((b) => {
  const [head, ...rest] = b.split('\n');
  return { page: Number(head!.replace('Page ', '')), text: rest.join('\n').trim() };
});

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));
const script = async (feature: string, value: unknown) => {
  core = await boot('&seed=walkthrough&device=available');
  await openGate(core);
  const text = typeof value === 'string' ? value : JSON.stringify(value);
  core.app.demo!.scripts.push({ match: feature, steps: [{ text, source: 'device' as const }] });
};
const features = () => import('../../../src/ai/features');

describe('model words are shown as plain text', () => {
  it('Sweep 2: saves the recorded no-damage words without calling a model', async () => {
    await script('F3_note', 'The bike is damaged.');
    const item = { ...core.app.state.snap.items[0]!, name: 'Bike', damage_state: null };
    expect(await (await features()).writeNote(item, 'fine, no damage')).toEqual({ text: 'fine, no damage', side: null });
    expect(core.app.demo!.calls.filter((call) => call.feature === 'F3_note')).toEqual([]);
  });
  it('Sweep 2: leaves State out of the prompt when the item has none', async () => {
    await script('F3_note', 'The bike is damaged.');
    const item = { ...core.app.state.snap.items[0]!, name: 'Bike', damage_state: null };
    core.app.demo!.scripts.unshift({ match: 'State: Damaged', steps: [{ text: 'The bike is badly damaged.' }] });
    expect((await (await features()).writeNote(item, 'damaged')).text).toBe('The bike is damaged.');
  });
  it('photo rows', async () => {
    await script('F1_photo', { items: [{ name: '**kettle**', qty: 1, cat: 'kitchenware' }] });
    const out = await (await features()).readPhoto('/9j/4AAQ', 6, 'kitchen');
    expect(out.rows.map((r) => r.name)).toEqual(['kettle']);
  });
  it('typed line rows, and a left out row', async () => {
    await script('F2_line', { items: [{ name: '**kettle**', qty: 1, cat: 'other', age_years: null, room: null }, { name: '*toaster*', qty: 1, cat: 'other', age_years: null, room: null }] });
    const out = await (await features()).readLine('a kettle', core.app.state.snap.rooms);
    expect(out.rows.map((r) => r.name)).toEqual(['kettle']);
    expect(out.left.map((r) => r.name)).toEqual(['toaster']);
  });
  it('damage note', async () => {
    await script('F3_note', '**Water** reached the *sofa*.');
    const item = core.app.state.snap.items[0]!;
    const out = await (await features()).writeNote({ ...item, name: 'sofa' }, 'water reached it');
    expect(out.text).toBe('Water reached the sofa.');
  });
  it('what else pills', async () => {
    await script('F7_room', { suggestions: ['**bath mat**', '`shower curtain`'] });
    const room = core.app.state.snap.rooms[0]!;
    const out = await (await features()).whatElse(room, [], []);
    expect(out.pills.filter((p) => p.source === 'model').map((p) => p.name)).toEqual(['bath mat', 'shower curtain']);
  });
  it('letter opening with markup is rejected as sent', async () => {
    core = await boot('&seed=walkthrough&device=available');
    core.app.demo!.scripts.push({ match: 'F6_letter', steps: [
      { text: 'Please help me with my claim after the **hurricane**.' },
      { text: 'Please help me with my claim after the **hurricane**.' },
    ] });
    const out = await (await features()).writeLetter({ cause: 'a hurricane', asks: ['advance'], has_estimates: false, has_over_limit: false });
    expect(out.builtin).toBe(true);
    expect(out.body).not.toContain('Please help me with my claim');
  });
  it('your page fields', async () => {
    await script('F5_page', { insured_name: '**Sam Lee**', address: null, policy_number: '`HL_22017`', contents_limit_text: '**50,000**', deductible_text: null, period_start: null, period_end: null });
    const out = await (await features()).readPage('/9j/4AAQ', 6, 2);
    expect(JSON.stringify(out!.form)).not.toMatch(/\*|`/);
    expect(JSON.stringify(out!.form)).toContain('HL_22017');
  });
  it('booklet card titles; the quote stays as the booklet has it', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const f = JSON.parse(readFileSync(resolve(process.cwd(), '..', 'shared', 'fixtures', 'ai', 't02_quote_off.json'), 'utf8'));
    const raw = JSON.parse(f.answers[0].text).cards.map((c: { title: string }) => ({ ...c, title: `**${c.title}**` }));
    const { checkCards } = await import('../../../src/ai/jobs');
    const r = await checkCards({ work_id: 'w', source_id: 's', source_sha256: 'x', pages, parts: [] } as never, { parts: [{ i: 0, cards: raw, model: 'gemini-3.5-flash-lite' }] }, 2, '2026-11-17T00:00:00Z');
    expect([...r.kept, ...r.left].map((c) => c.title).filter((t) => /\*/.test(t))).toEqual([]);
    expect(r.left.map((c) => c.quote)).toEqual(raw.slice(0, 1).map((c: { quote: string }) => c.quote));
  });
});
