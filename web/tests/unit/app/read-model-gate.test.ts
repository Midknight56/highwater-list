// @vitest-environment happy-dom
import { h, render } from 'preact';
import { act } from 'preact/test-utils';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import * as core from '../../../src/app/core';
import { PhotoCapture } from '../../../src/screens/S05Photo';
import { LineSheet } from '../../../src/screens/S06Line';
import { ItemScreen } from '../../../src/screens/S07Item';
import { ElseSheet } from '../../../src/screens/S09Else';
import { PageScreen } from '../../../src/screens/S12Page';
import { LetterScreen } from '../../../src/screens/S16Letter';
import { t } from '../../../src/ui/parts';
import { openGate } from './boot';

const { app, set, start } = core;

let root: HTMLElement;
let roomId: string;
beforeEach(async () => {
  history.replaceState(null, '', '/?fake=1&seed=walkthrough&device=downloadable');
  root = document.createElement('main');
  document.body.append(root);
  await start();
  app.hybrid.queue.stop();
  roomId = app.state.snap.rooms[0]!.id;
  expect(app.state.gate.kind).toBe('downloadable');
});
afterEach(async () => {
  await act(() => render(null, root));
  root.remove();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

const screens = {
  'item photo': () => h(PhotoCapture, { roomId }),
  'typed line': () => h(LineSheet, { roomId, onClose: () => {} }),
  'damage note': () => h(ItemScreen, { id: app.state.snap.items[0]!.id, roomId }),
  letter: () => h(LetterScreen, {}),
  'policy page': () => h(PageScreen, {}),
  'room suggestions': () => h(ElseSheet, { roomId, onClose: () => {} }),
};

it.each(Object.entries(screens))('%s explains a downloadable model and offers manual entry', async (_name, screen) => {
  const get = vi.spyOn(app.hybrid.gate, 'get').mockResolvedValue(app.state.gate);
  await act(() => render(screen(), root));
  const card = document.querySelector('[data-state="model-missing"]');
  expect(card?.textContent ?? '').toContain(t('gate.downloadable'));
  expect(card?.textContent).toContain(t('gate.type_it'));
  const download = [...card!.querySelectorAll('button')].find((b) => b.textContent === t('gate.get'));
  expect(download).toBeDefined();
  expect(get).not.toHaveBeenCalled();
  expect(app.demo!.calls).toEqual([]);
  await act(() => download!.click());
  expect(get).toHaveBeenCalledTimes(1);
});

it.each(['item photo', 'policy page'] as const)('%s uses image readiness when text is available', async (name) => {
  set({ gate: { kind: 'available' } });
  const check = vi.spyOn(app.hybrid.gate, 'check').mockResolvedValue({ kind: 'unavailable' });
  await act(() => render(screens[name](), root));
  expect(check).toHaveBeenCalledWith(['text', 'image']);
  await vi.waitFor(() => expect(document.querySelector('[data-state="model-missing"]')?.textContent ?? '').toContain(t('gate.unavailable')));
  expect(root.textContent).not.toContain(t('page.read_photo'));
});

function button(word: string) {
  return [...document.querySelectorAll('button')].find((b) => b.textContent?.trim() === t(word));
}

it('allows manual policy entry in every unavailable state and keeps it private', async () => {
  await openGate(core);
  await act(() => render(screens['policy page'](), root));
  expect(button('gate.use_cloud')).toBeUndefined();
  await act(() => button('gate.type_it')!.click());
  expect(root.querySelector('#p-insured_name')).not.toBeNull();
  for (const [gate, reason] of [
    [{ kind: 'downloading', progress: 0.5 }, t('gate.downloading', { pct: 50 })],
    [{ kind: 'unavailable' }, t('gate.unavailable')],
    [{ kind: 'error', message: 'Download failed' }, t('gate.error')],
  ] as const) {
    await act(() => set({ gate }));
    expect(root.textContent).toContain(reason);
    expect(button('gate.get')).toBeUndefined();
    expect(button('gate.use_cloud')).toBeUndefined();
    expect(root.querySelector('#p-insured_name')).not.toBeNull();
  }
});

it('opens the standard letter for editing without calling a model', async () => {
  await act(() => render(screens.letter(), root));
  await act(() => button('gate.type_it')!.click());
  await vi.waitFor(() => expect(root.querySelector('textarea.letter-edit')).not.toBeNull());
  expect(app.demo!.calls).toEqual([]);
});

it('saves a picked photo and offers a crop only when cloud help is on', async () => {
  vi.stubGlobal('createImageBitmap', async () => ({ width: 64, height: 48 }));
  vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:test-photo');
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ drawImage() {} } as unknown as CanvasRenderingContext2D);
  vi.spyOn(HTMLCanvasElement.prototype, 'toBlob').mockImplementation((finish) => finish(new Blob(['jpeg'], { type: 'image/jpeg' })));
  await act(() => render(screens['item photo'](), root));
  const picker = root.querySelector('input[type="file"]')!;
  const file = new File(['photo'], 'garage.jpg', { type: 'image/jpeg' });
  Object.defineProperty(picker, 'files', { value: [file] });
  await act(() => { picker.dispatchEvent(new Event('change', { bubbles: true })); });
  await vi.waitFor(() => expect(root.querySelector('[data-step="saved"]')).not.toBeNull());
  await vi.waitFor(() => expect(root.querySelector('.photo-top')).not.toBeNull());
  expect(button('photo.type_them')).toBeDefined();
  expect(button('photo.review')).toBeUndefined();
  expect(root.textContent).not.toContain(t('photo.error'));
  expect(app.demo!.calls).toEqual([]);
  await act(() => openGate(core));
  expect(button('photo.review')).toBeDefined();
  expect(app.demo!.calls).toEqual([]);
});

it('the form for typing a new item shows no model card until there are note words', async () => {
  await act(() => render(h(ItemScreen, { id: 'new', roomId }), root));
  expect(document.querySelector('[data-state="model-missing"]')).toBeNull();
});

it('adds a typed line by hand when cloud help is on until the person chooses cloud', async () => {
  await openGate(core);
  await act(() => render(screens['typed line'](), root));
  const field = document.querySelector<HTMLInputElement>('input[maxlength="300"]')!;
  await act(() => {
    field.value = '2 lamps';
    field.dispatchEvent(new Event('input', { bubbles: true }));
  });
  expect(button('gate.use_cloud')?.disabled).toBe(false);
  await act(() => button('line.add')!.click());
  await vi.waitFor(() => expect(document.querySelector('[data-proposal="2 lamps"]')).not.toBeNull());
  expect(document.body.textContent).not.toContain(t('line.error'));
  expect(app.demo!.calls).toEqual([]);
});
