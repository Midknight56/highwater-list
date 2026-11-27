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
import { ModelScreen } from '../../../src/screens/S20Model';
import { readLine, readPage, readPhoto } from '../../../src/ai/features';
import { ModelMissing } from '../../../src/ui/modelCard';
import { t } from '../../../src/ui/parts';
import { openGate } from './boot';

const { app, start } = core;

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

const card = () => document.querySelector('[data-state="model-missing"]');
const button = (word: string, within: ParentNode = document) =>
  [...within.querySelectorAll('button')].find((b) => b.textContent?.trim() === t(word));

async function enter(selector: string, value: string) {
  const field = document.querySelector<HTMLInputElement>(selector)!;
  await act(() => {
    field.value = value;
    field.dispatchEvent(new Event('input', { bubbles: true }));
  });
}

async function click(word: string, within: ParentNode = document) {
  const control = button(word, within);
  expect(control?.disabled).toBe(false);
  await act(() => { control!.click(); });
}

async function pickPhoto() {
  vi.stubGlobal('createImageBitmap', async () => ({ width: 64, height: 48 }));
  vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:test-photo');
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ drawImage() {} } as unknown as CanvasRenderingContext2D);
  vi.spyOn(HTMLCanvasElement.prototype, 'toBlob').mockImplementation((finish) => finish(new Blob(['jpeg'], { type: 'image/jpeg' })));
  const picker = root.querySelector('input[type="file"]')!;
  Object.defineProperty(picker, 'files', { value: [new File(['photo'], 'garage.jpg', { type: 'image/jpeg' })] });
  await act(() => { picker.dispatchEvent(new Event('change', { bubbles: true })); });
}

const controls = {
  'item photo': 'photo.pick',
  'typed line': 'line.add',
  'damage note': 'item.write_it',
  letter: 'letter.write',
  'policy page': 'page.type_it',
  'room suggestions': 'else.more',
} as const;

async function fillReadWords(name: keyof typeof screens) {
  if (name === 'typed line') await enter('input[maxlength="300"]', '55 inch tv, 3 years old');
  if (name === 'damage note') await enter('input[maxlength="200"]', 'water reached it');
}

it.each(Object.keys(screens) as Array<keyof typeof screens>)('%s keeps the normal controls when neither route can read', async (name) => {
  if (name === 'policy page') await openGate(core);
  const get = vi.spyOn(app.hybrid.gate, 'get').mockResolvedValue(app.hybrid.gate.current());
  await act(() => render(screens[name](), root));
  await fillReadWords(name);
  if (name === 'item photo') {
    expect(button('photo.pick')?.disabled).toBe(false);
    await pickPhoto();
    await vi.waitFor(() => expect(root.querySelector('[data-step="saved"]')).not.toBeNull());
    expect(button('photo.type_them', root.querySelector('[data-step="saved"] > .row-btns') ?? document.createElement('div'))?.disabled).toBe(false);
    expect(button('photo.review')).toBeUndefined();
  } else {
    await vi.waitFor(() => expect(button(controls[name])?.disabled).toBe(false));
    if (name === 'typed line' || name === 'damage note') await click(controls[name]);
    if (name === 'policy page') {
      expect(card()?.contains(button('page.type_it') ?? null)).toBe(false);
      await click('page.type_it');
      expect(root.querySelector('#p-insured_name')).not.toBeNull();
    }
  }
  expect(card()?.textContent).toContain(t('gate.downloadable'));
  expect(button('gate.type_it', card()!) ?? button('photo.type_them', card()!)).toBeDefined();
  expect(button('gate.use_cloud')).toBeUndefined();
  for (const word of ['photo.error', 'line.error', 'page.error']) expect(document.body.textContent).not.toContain(t(word));
  expect(app.state.ask).toBeNull();
  expect(app.demo!.calls).toEqual([]);
  expect(get).not.toHaveBeenCalled();
  await click('gate.get', card()!);
  expect(get).toHaveBeenCalledTimes(1);
});

const cloudReads = [
  ['typed line', 'F2_line', '{"items":[{"name":"tv","qty":1,"cat":"electronics","age_years":3,"room":null}]}'],
  ['damage note', 'F3_note', 'Water reached it.'],
  ['letter', 'F6_letter', null],
  ['room suggestions', 'F7_room', '{"suggestions":["spare lamp"]}'],
  ['item photo', 'F1_photo', '{"items":[{"name":"lamp","qty":1,"cat":"other"}]}'],
] as const;

it.each(cloudReads)('%s uses the normal cloud action and waits for Send', async (name, feature, answer) => {
  await openGate(core);
  if (answer) app.demo!.scripts.unshift({ match: feature, steps: [{ text: answer, source: 'cloud' }] });
  await act(() => render(screens[name](), root));
  await fillReadWords(name);
  expect(card()).toBeNull();
  if (name === 'item photo') {
    await pickPhoto();
    await vi.waitFor(() => expect(root.querySelector('[data-step="saved"]')).not.toBeNull());
    await click('photo.review');
    await click('common.next');
  } else if (name !== 'room suggestions') {
    await click(controls[name]);
  }
  await vi.waitFor(() => expect(app.state.ask?.desc.feature).toBe(feature));
  expect(app.demo!.calls).toEqual([]);
  await act(() => { app.state.ask!.resolve('send'); });
  await vi.waitFor(() => expect(app.demo!.calls.some((call) => call.feature === feature && call.source === 'cloud')).toBe(true));
  await vi.waitFor(() => expect(document.body.textContent).toContain('In the cloud'));
  expect(card()).toBeNull();
});

const checkFailedLine = 'Could not check the on device model. Try again.';
const failedCheck = { kind: 'error', reason: 'check_failed', message: checkFailedLine } as const;

it('uses one heading on the room card and keeps Type and Use the cloud in order', async () => {
  await openGate(core);
  const onType = vi.fn();
  const onCloud = vi.fn();
  core.set({ gate: failedCheck });
  await act(() => render(h(ModelMissing, { onType, onCloud }), root));

  expect(card()?.querySelector('strong')?.textContent).toBe(checkFailedLine);
  expect(card()?.querySelector('.small')).toBeNull();
  expect([...card()!.querySelectorAll('button')].map((b) => b.textContent)).toEqual([t('gate.type_it'), t('gate.use_cloud')]);
  await click('gate.type_it', card()!);
  await click('gate.use_cloud', card()!);
  expect(onType).toHaveBeenCalledTimes(1);
  expect(onCloud).toHaveBeenCalledTimes(1);
});

it('shows Check again after a timeout and announces still none only after a missing result', async () => {
  const timeout = { ...failedCheck, timedOut: true } as const;
  core.set({ gate: timeout });
  const missing = { kind: 'unavailable' } as const;
  let finishCheck!: (result: typeof timeout) => void;
  const pending = new Promise<typeof timeout>((resolve) => { finishCheck = resolve; });
  const refresh = vi.spyOn(app.hybrid.gate, 'refresh').mockReturnValueOnce(pending).mockResolvedValueOnce(missing);
  await act(() => render(h(ModelScreen, {}), root));

  expect(root.querySelector('[data-gate="error"]')).not.toBeNull();
  await click('gate.check');
  expect(refresh).toHaveBeenCalledTimes(1);
  expect(root.querySelector('#gate-words')?.textContent).toBe(t('gate.checking'));
  expect(button('gate.get')).toBeUndefined();
  expect(button('gate.try')).toBeUndefined();
  await act(async () => { finishCheck(timeout); await pending; });
  expect(root.querySelector('[data-live="gate-check"]')?.textContent).toBe('');
  expect(root.querySelector('[data-line="still-none"]')).toBeNull();
  expect(root.querySelector('#gate-words')?.textContent).toBe(checkFailedLine);

  await click('gate.check');
  expect(refresh).toHaveBeenCalledTimes(2);
  await vi.waitFor(() => expect(root.querySelector('[data-line="still-none"]')).not.toBeNull());
  expect(root.querySelector('[data-live="gate-check"]')?.textContent).toBe(t('gate.still_none'));
  expect(root.querySelector('[data-line="still-none"]')?.textContent).toBe(t('gate.still_none'));
});

it('keeps manual reads available without asking the browser again while the model check is pending', async () => {
  core.set({ gate: { kind: 'checking' }, online: false });
  const check = vi.spyOn(app.hybrid.gate, 'check');

  await expect(readLine('55 inch tv', app.state.snap.rooms)).resolves.toMatchObject({ plain: true });
  await expect(readPhoto('', 0, 'garage')).resolves.toMatchObject({ why: 'no_model' });
  await expect(readPage('', 0, 2)).resolves.toBeNull();
  expect(check).not.toHaveBeenCalled();
  expect(app.demo!.calls).toEqual([]);
});

it('keeps the usual line read with cloud help and shows the failed check with Type when cloud help is off', async () => {
  await openGate(core);
  core.set({ gate: failedCheck });
  vi.spyOn(app.hybrid.gate, 'check').mockResolvedValue(failedCheck);
  app.demo!.scripts.unshift({ match: 'F2_line', steps: [{ text: cloudReads[0][2], source: 'cloud' }] });
  await act(() => render(screens['typed line'](), root));
  await fillReadWords('typed line');

  expect(card()).toBeNull();
  await click('line.add');
  await vi.waitFor(() => expect(app.state.ask?.desc.feature).toBe('F2_line'));
  expect(app.demo!.calls).toEqual([]);
  await act(() => { app.state.ask!.resolve('send'); });
  await vi.waitFor(() => expect(document.body.textContent).toContain('In the cloud'));
  expect(card()).toBeNull();

  await act(() => core.saveConsent({ cloud_help_on: false }));
  expect(card()?.querySelector('strong')?.textContent).toBe(checkFailedLine);
  expect(button('gate.get', card()!)).toBeUndefined();
  await click('gate.type_it', card()!);
  expect(document.activeElement).toBe(document.querySelector('input[maxlength="300"]'));
  expect(document.body.textContent).not.toContain(t('line.error'));
});

it('keeps the saved photo and manual actions if the image check fails during the read', async () => {
  vi.spyOn(app.hybrid.gate, 'check').mockResolvedValue(failedCheck)
    .mockResolvedValueOnce({ kind: 'available' });
  await act(() => render(screens['item photo'](), root));
  await pickPhoto();
  await vi.waitFor(() => expect(root.querySelector('[data-step="saved"]')).not.toBeNull());

  expect(card()?.querySelector('strong')?.textContent).toBe(checkFailedLine);
  expect(button('gate.type_it', card()!)?.disabled).toBe(false);
  expect(button('photo.type_them')?.disabled).toBe(false);
  expect(button('common.done')?.disabled).toBe(false);
  expect(button('photo.review')).toBeUndefined();
  expect(root.textContent).not.toContain(t('photo.error'));
});
