// @vitest-environment happy-dom
import { h, render } from 'preact';
import { act } from 'preact/test-utils';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { HybridError, type Job } from '@kit';
import * as core from '../../../src/app/core';
import { enqueue, rowHash } from '../../../src/ai/jobs';
import { Ledger } from '../../../src/screens/S22Ledger';
import { BookletState } from '../../../src/screens/S11Policy';
import { ElseSheet } from '../../../src/screens/S09Else';
import { ItemScreen } from '../../../src/screens/S07Item';
import { WaitCard } from '../../../src/ui/modelCard';
import { openGate, until } from './boot';

const { app, set, start } = core;
const timeout = 'This device could not read it. Try again or type it.';
const signIn = 'Still waiting for sign in.';
const signal = 'Waiting for signal';
const pending = 'Waiting to send.';
let root: HTMLElement;

beforeEach(async () => {
  history.replaceState(null, '', '/?fake=1&seed=walkthrough&device=available');
  root = document.createElement('main');
  document.body.append(root);
  await start();
  app.hybrid.queue.stop();
  set({ account: 'none' });
});

afterEach(async () => {
  await act(() => render(null, root));
  root.remove();
  app.hybrid.queue.stop();
  vi.restoreAllMocks();
});

function waitingJob(): Job {
  return {
    id: 'booklet-waiting', kind: 'booklet', feature: 'F4_booklet', status: 'waiting',
    attempts: 0, modelIndex: 0, quotaHits: 0, nextTryAt: null, claimedBy: null, claimUntil: null,
    deviceId: app.state.prefs.device_id, payload: null, payloadRef: null, bytes: 0,
    lastError: 'offline', result: null, createdAt: Date.now(), updatedAt: Date.now(),
  };
}

async function checkWaitWords() {
  expect(root.textContent).toContain(signIn);
  await act(() => set({ online: false }));
  expect(root.textContent).toContain(signal);
  expect(root.textContent).not.toContain(signIn);
  await act(() => set({ online: true, account: 'anonymous' }));
  expect(root.textContent).toContain(pending);
  expect(root.textContent).not.toContain(signal);
}

it('shows whether a saved job row is waiting for signal, sign in, or a send', async () => {
  set({ jobs: [waitingJob()] });
  await act(() => render(h(Ledger, {}), root));
  await checkWaitWords();
});

it('shows the same waiting reasons on the booklet chip', async () => {
  set({ jobs: [waitingJob()] });
  await act(() => render(h(BookletState, {}), root));
  await checkWaitWords();
});

it('shows the same waiting reasons on a card for a queued send without a retry time', async () => {
  await act(() => render(h(WaitCard, { saved: true }), root));
  await checkWaitWords();
});

it('keeps a queued device price timeout in the job list and links to hand pricing', async () => {
  await openGate(core);
  const item = app.state.snap.items[0]!;
  const error = new HybridError('timeout', 'the model did not answer in time');
  error.source = 'device';
  vi.spyOn(app.hybrid.router, 'run').mockRejectedValueOnce(error);
  const row = { id: item.id, name: item.name, category: item.category, hash: await rowHash(item) };
  const job = (await enqueue('prices', 'F8_price', { work_id: crypto.randomUUID(), rows: [row], country: 'CA', currency: 'CAD' }, 0))!;
  await until(() => app.state.jobs.some((j) => j.id === job.id && j.lastError === 'timeout'));
  expect((await app.hybrid.jobs.get(job.id))?.attempts).toBe(1);
  await act(() => render(h(Ledger, {}), root));
  const card = root.querySelector('[data-job="waiting"]')!;
  expect(card.textContent).toContain(timeout);
  expect(card.textContent).not.toContain('The cloud would not take this request');
  await act(() => click('Type it in', card));
  expect(location.hash).toBe('#/prices');

  const { deviceTimedOut: _source, ...olderJob } = app.state.jobs.find((j) => j.id === job.id)! as Job & { deviceTimedOut?: boolean };
  await act(() => set({ jobs: [olderJob] }));
  expect(root.querySelector('[data-job="waiting"]')?.textContent).toContain('The price read did not finish. Try again or type it.');
});

function deviceTimeout() {
  vi.spyOn(app.hybrid.router, 'runChecked').mockResolvedValueOnce({
    ok: false, tries: 1, reason: 'timeout', source: 'device',
  });
}

function type(input: HTMLInputElement | HTMLTextAreaElement, value: string) {
  input.value = value;
  input.dispatchEvent(new Event('input', { bubbles: true }));
}

function click(label: string, within: Element = root) {
  const button = [...within.querySelectorAll('button')].find((b) => b.textContent?.trim() === label);
  expect(button, label).toBeDefined();
  button!.click();
}

it('shows the damage note timeout and keeps the words in the editable note', async () => {
  deviceTimeout();
  const roomId = app.state.snap.rooms[0]!.id;
  await act(() => render(h(ItemScreen, { id: 'new', roomId }), root));
  await act(() => type(root.querySelector<HTMLInputElement>('input[maxlength="200"]')!, 'wet and swollen'));
  await act(() => click('Write it for me'));
  await until(() => root.querySelector<HTMLTextAreaElement>('#inote')?.value === 'wet and swollen');
  expect(root.textContent).toContain(timeout);
  const note = root.querySelector<HTMLTextAreaElement>('#inote')!;
  expect(note.value).toBe('wet and swollen');
  await act(() => type(note, 'The wood swelled.'));
  expect(note.value).toBe('The wood swelled.');
});

it('shows the room timeout and saves a typed item from the same sheet', async () => {
  deviceTimeout();
  const roomId = app.state.snap.rooms[0]!.id;
  await act(() => render(h(ElseSheet, { roomId, onClose: () => {} }), root));
  const sheet = document.querySelector('[data-screen="S9"]')!;
  await until(() => !sheet.querySelector('[role="status"]'));
  expect(sheet.textContent).toContain(timeout);
  await act(() => type(sheet.querySelector<HTMLInputElement>('input')!, 'Woven basket'));
  await act(() => click('Add item', sheet));
  await until(() => app.state.snap.items.some((i) => i.room_id === roomId && i.name === 'Woven basket'));
  expect(app.state.snap.items.find((i) => i.name === 'Woven basket')?.source).toBe('typed');
});
