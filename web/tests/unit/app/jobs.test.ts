/// <reference types="node" />
// T02 a quote one character off is dropped, T22 the queue on 429, T39 price batch stale rows. Real jobs through the
// app's queue and the fake model; time is moved on by setting a waiting job's next try to now.
import { describe, it, expect, afterEach } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { boot, stop, until, openGate } from './boot';
import strings from '../../../../shared/tables/strings.en.json';
import { fill } from '../../../../shared/logic/fill';
import type { FakeStep } from '../../../kit/fakeModel';

const S = strings as Record<string, string>;
const fx = (n: string) => JSON.parse(readFileSync(fileURLToPath(new URL(`../../../../shared/fixtures/ai/${n}.json`, import.meta.url)), 'utf8'));
const wording = readFileSync(fileURLToPath(new URL('../../../../shared/fixtures/walkthrough/policy-wording.txt', import.meta.url)), 'utf8');
const pages = wording.split(/\n(?=Page \d+\n)/).map((b) => b.trim()).filter(Boolean).map((b) => {
  const [head, ...rest] = b.split('\n');
  return { page: Number(head!.replace('Page ', '')), text: rest.join('\n').trim() };
});

let core: Awaited<ReturnType<typeof boot>>;
afterEach(() => stop(core));
const jobsMod = () => import('../../../src/ai/jobs');

/** Runs the queue now: every waiting job is made due, then ticks (the 4 s gap between calls still holds) until `done`. */
async function runDue(done: () => Promise<boolean> | boolean = () => true, ms = 9000) {
  const end = Date.now() + ms;
  for (;;) {
    for (const j of await core.app.hybrid.jobs.list()) if (j.status === 'waiting' || j.status === 'waiting_quota') await core.app.hybrid.jobs.update(j.id, { nextTryAt: 0 });
    await core.app.hybrid.queue.tick();
    if (await done()) return;
    if (Date.now() > end) throw new Error('runDue: timed out');
    await new Promise((r) => setTimeout(r, 250));
  }
}
const job = async (id: string) => (await core.app.hybrid.jobs.list()).find((j) => j.id === id)!;

async function priceItems(names: string[]) {
  const room = core.app.state.snap.rooms[0]!;
  const out = [];
  for (const n of names) out.push(await core.app.repo.addItem({ room_id: room.id, name: n, category: 'kitchen' as never }));
  return out;
}
async function pricesJob(items: Array<{ id: string; name: string; category: string; price_state: string }>) {
  const { enqueue, rowHash } = await jobsMod();
  const rows = await Promise.all(items.map(async (i) => ({ id: i.id, name: i.name, category: i.category, hash: await rowHash(i) })));
  core.app.hybrid.queue.stop();
  return (await enqueue('prices', 'F8_price', { work_id: crypto.randomUUID(), rows, country: 'US', currency: 'USD' }, 100))!;
}

describe('T02 quote one character off', () => {
  it('3 cards, the first quote says 600.50 where the PDF says 500.50: 2 kept, "2 rules found, 1 dropped."', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const f = fx('t02_quote_off');
    const { checkCards } = await jobsMod();
    const raw = JSON.parse(f.answers[0].text).cards;
    const p = { work_id: 'w', source_id: 's', source_sha256: 'x', pages, parts: [] };
    const r = await checkCards(p, { parts: [{ i: 0, cards: raw, model: 'gemini-3.5-flash-lite' }] }, 2, '2026-11-17T00:00:00Z');
    expect(r.kept.map((c) => c.title)).toEqual(['Proof of loss', 'Repair report']);
    expect(r.dropped).toBe(f.expect.dropped);
    expect(fill(S['policy.rules_found']!, { n: r.kept.length, d: r.dropped })).toBe(`${f.expect.words}.`);    // The dropped rule is kept with its reason, so S11 can show it.
    expect(r.left).toEqual([{ kind: raw[0].kind, title: raw[0].title, quote: raw[0].quote, why: 'quote' }]);
  });
  it('through the queue: the booklet job ends done and the 2 cards are saved', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const f = fx('t02_quote_off');
    const before = core.app.state.snap.cards.length;
    core.app.demo!.scripts.push({ match: 'F4_booklet', steps: f.answers as FakeStep[] });
    const { enqueue } = await jobsMod();
    core.app.hybrid.queue.stop();
    const j = (await enqueue('booklet', 'F4_booklet', { work_id: crypto.randomUUID(), source_id: 's1', source_sha256: 'x', pages, parts: [{ base64: 'JVBERi0=', bytes: 5, map: [1, 2, 3] }] }, 5))!;
    await runDue();
    await until(() => core.app.state.snap.cards.length === before + 2, 8000);
    expect((await job(j.id)).status).toBe('done');
    expect(core.app.state.toast?.text).toBe('2 rules found, 1 dropped.');
    const res = await core.app.store.get<{ dropped: number; left: Array<{ why: string }> }>('private', 'booklet_result');
    expect(res!.left.map((c) => c.why)).toEqual(['quote']);
  }, 20000);
});

describe('T22 queue on 429', () => {
  it('prices on the light list: 429, 429, then 200 on the second name; model_index 1; done', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const f = fx('t22_queue_429');
    const items = await priceItems(['kettle']);
    core.app.demo!.scripts.push({ match: 'F8_price', steps: f.answers as FakeStep[] });
    const j = await pricesJob(items);
    const t0 = Date.now();
    await runDue();
    await until(() => core.app.demo!.calls.length >= 1 && core.app.state.jobs.some((x) => x.id === j.id && x.status === 'waiting' && x.attempts === 1));
    const first = await job(j.id);
    // 5a: min(15 s x 2^n, 15 min) plus 0 to 5 s.
    expect(first.nextTryAt! - t0).toBeGreaterThanOrEqual(15000);
    expect(first.nextTryAt! - Date.now()).toBeLessThanOrEqual(20000);
    expect(first.modelIndex).toBe(0);
    await runDue(async () => (await job(j.id)).attempts === 2);
    expect((await job(j.id)).modelIndex).toBe(1);
    await runDue(async () => (await job(j.id)).status === 'done');
    const done = await job(j.id);
    expect(done.modelIndex).toBe(f.expect.model_index);
    expect(core.app.demo!.calls.map((c) => c.cloudModel)).toEqual(['gemini-3.5-flash-lite', 'gemini-3.5-flash-lite', 'gemini-3.8-flash']);
    await until(() => core.app.state.snap.items.find((i) => i.id === items[0]!.id)!.price_state === 'estimate');
  }, 30000);

  // The kit reads the server's retry delay from the message and, on a one name list, waits for it (waiting_quota).
  it('booklet on a one name heavy list, 429 "Please retry in 11h24m11.89s": waiting_quota at now + that delay', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const f = fx('t22_booklet_429');
    core.app.demo!.scripts.push({ match: 'F4_booklet', steps: f.answers as FakeStep[] });
    const { enqueue } = await jobsMod();
    core.app.hybrid.queue.stop();
    // A one name heavy list: the queue counts the names it may use for the feature.
    const cfg = core.app.hybrid.config;
    const real = cfg.modelList.bind(cfg);
    cfg.modelList = (k: string) => (k === 'cloud_models_heavy' ? f.input.list : real(k));
    const j = (await enqueue('booklet', 'F4_booklet', { work_id: crypto.randomUUID(), source_id: 's2', source_sha256: 'x', pages, parts: [{ base64: 'JVBERi0=', bytes: 5, map: [1, 2, 3] }] }, 5))!;
    const t0 = Date.now();
    await runDue();
    await until(() => core.app.state.jobs.some((x) => x.id === j.id && x.attempts === 1), 8000);
    const w = await job(j.id);
    expect(w.status).toBe(f.expect.state);
    expect(w.nextTryAt! - t0).toBeGreaterThanOrEqual(f.expect.next_try_after_ms);
    expect(w.nextTryAt! - Date.now()).toBeLessThanOrEqual(f.expect.next_try_after_ms);
    const time = new Date(w.nextTryAt!).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
    expect(fill(S['wait.cloud']!, { time })).toBe(`${f.expect.words} ${time}.`);
  }, 20000);
});

describe('T39 price batch stale rows', () => {
  it('3 rows asked; one renamed and one deleted before the answer: only the unchanged row gets its range', async () => {
    core = await boot('&seed=walkthrough');
    await openGate(core);
    const f = fx('t39_stale_rows');
    const items = await priceItems(f.input.rows.map((r: { name: string }) => r.name));
    core.app.demo!.scripts.push({ match: 'F8_price', steps: f.answers as FakeStep[] });
    const j = await pricesJob(items);
    await core.app.repo.updateItem(items[1]!.id, { name: 'big toaster' });
    await core.app.repo.deleteItem(items[2]!.id);
    await runDue();
    await until(() => core.app.state.jobs.some((x) => x.id === j.id && x.status === 'done'), 8000);
    await until(() => core.app.state.toast?.text === S['prices.changed']);
    const snap = core.app.state.snap.items;
    expect(snap.find((i) => i.id === items[0]!.id)).toMatchObject({ price_state: 'estimate', est_low_minor: 2000, est_high_minor: 4000 });
    expect(snap.find((i) => i.id === items[1]!.id)!.price_state).toBe('none');
    expect(core.app.state.toast!.text).toBe(f.expect.words);
  }, 20000);
});

describe('T39 on the price screen (no queue)', () => {
  it('3 rows asked; one renamed and one deleted before the answer: only the unchanged row gets its range, and it says so', async () => {
    core = await boot('&seed=walkthrough');
    const items = await priceItems(['toaster', 'kettle', 'blender']);
    const asked = items.map((i) => core.app.state.snap.items.find((x) => x.id === i.id)!);
    await core.app.repo.updateItem(items[0]!.id, { name: 'big toaster' });
    await core.app.repo.deleteItem(items[1]!.id);
    const { applyRanges } = await jobsMod();
    const ranges = new Map(asked.map((i) => [i.id, { low: 2000, high: 4000, side: 'cloud' }]));
    expect(await applyRanges(asked, ranges)).toBe(2);
    const snap = core.app.state.snap.items;
    expect(snap.find((i) => i.id === items[0]!.id)).toMatchObject({ name: 'big toaster', price_state: 'none' });
    expect(snap.find((i) => i.id === items[1]!.id)).toBeUndefined();
    expect(snap.find((i) => i.id === items[2]!.id)).toMatchObject({ price_state: 'estimate', est_low_minor: 2000, est_high_minor: 4000 });
    await until(() => core.app.state.toast?.text === S['prices.changed']);
  }, 20000);
});
