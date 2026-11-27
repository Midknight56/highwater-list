// The eight calls (5c): prompt fill, the mode decision of 16.A2, the router call, the plain code check, fallbacks.
import { nextHourTop, type CheckResult, type CheckedResult, type Attachment, type GateState } from '@kit';
import f1 from '@shared/prompts/f1_photo.txt?raw';
import f2 from '@shared/prompts/f2_line.txt?raw';
import f3 from '@shared/prompts/f3_note.txt?raw';
import f5 from '@shared/prompts/f5_page.txt?raw';
import f6 from '@shared/prompts/f6_letter.txt?raw';
import f7 from '@shared/prompts/f7_room.txt?raw';
import f8 from '@shared/prompts/f8_price.txt?raw';
import stop from '@shared/tables/stop_words.json';
import reminders from '@shared/tables/room_reminders.json';
import labels from '@shared/tables/labels.json';
import letterBuiltin from '@shared/tables/letter_builtin.txt?raw';
import { app, checkModel, cloudOpen, closedReason, askUp, saveConsent, personalValues } from '../app/core';
import { t } from '../ui/parts';
import { personalHit } from '@shared/logic/personalScan';
import { checkF1, normalizeF2, checkF2, plainRow, checkF3, checkF3Candidate, keepOriginalNote, checkF5, checkF7, checkF8, type LineRow, type LeftRow, type PhotoRow, type PriceEntry, type Pill, type PageAnswer } from '@shared/logic/aiChecks';
import { checkLetterOpening, letterCauseWord, builtinBody, type Ask } from '@shared/logic/letter';
import type { Item, Room } from '../data/repo';
import type { TextFeature } from './consent';
import { plainFields, plainName, plainText } from './modelWords';

export type Side = 'device' | 'cloud' | 'unknown';
export type Fallback = { kind: 'fallback'; why: 'no_model' | 'declined' | 'quota' | 'offline' | 'checks' | 'closed' | 'personal' | 'refused' | 'stopped' | 'device_timeout'; nextTry?: number };
export type Got<T> = { kind: 'ok'; value: T; side: Side; model: string | null } | Fallback;

const fill = (tpl: string, v: Record<string, string>) => tpl.replace(/\{(\w+)\}/g, (m, k) => (k in v ? v[k]! : m)).trimEnd();
const AFTER_YES: Record<TextFeature, 'PREFER_ON_DEVICE' | 'PREFER_IN_CLOUD'> = { F2_line: 'PREFER_ON_DEVICE', F3_note: 'PREFER_ON_DEVICE', F6_letter: 'PREFER_ON_DEVICE', F7_room: 'PREFER_ON_DEVICE', F8_price: 'PREFER_IN_CLOUD' };

/** The side the answer reports. No reported source (the kit then says cloud, sourceReported false) is unknown (R40). */
function sideOf(r: { source?: string; sourceReported?: boolean }): Side {
  if (r.sourceReported === false) return 'unknown';
  return r.source === 'device' ? 'device' : r.source === 'cloud' ? 'cloud' : 'unknown';
}

async function deviceReady(inputs: Array<'text' | 'image'> = ['text']) {
  return (await checkModel(inputs)).kind === 'available';
}

function failOf(reason: string): Fallback {
  if (reason === 'rate_limited' || reason === 'server_busy') return { kind: 'fallback', why: 'quota', nextTry: nextHourTop(Date.now()) };
  if (reason === 'offline') return { kind: 'fallback', why: 'offline' };
  if (reason === 'declined') return { kind: 'fallback', why: 'declined' };
  if (reason === 'device_missing') return { kind: 'fallback', why: 'no_model' };
  if (reason === 'app_check' || reason === 'unauthenticated' || reason === 'forbidden') return { kind: 'fallback', why: 'refused' };
  if (reason === 'aborted' || reason === 'cancelled') return { kind: 'fallback', why: 'stopped' };
  return { kind: 'fallback', why: 'checks' };
}

/**
 * Spec C R33: Stop ends the wait at once. The router races a call only against its own timeout (90 s on the device), so
 * a model that does not honour the abort would keep the screen on "Writing" until then. The stopped answer is dropped.
 */
function untilStopped<T>(p: Promise<CheckedResult<T>>, signal?: AbortSignal): Promise<CheckedResult<T>> {
  if (!signal) return p;
  const stopped = { ok: false, reason: 'aborted' } as unknown as CheckedResult<T>;
  if (signal.aborted) { p.catch(() => {}); return Promise.resolve(stopped); }
  return new Promise((resolve, reject) => {
    const onStop = () => resolve(stopped);
    signal.addEventListener('abort', onStop, { once: true });
    p.then((r) => { signal.removeEventListener('abort', onStop); resolve(signal.aborted ? stopped : r); },
      (e) => { signal.removeEventListener('abort', onStop); if (signal.aborted) resolve(stopped); else reject(e); });
  });
}

/** A text feature: device first; the cloud only with the text yes, an open gate, and a clean scan (16.A2, 5a). */
async function textCall<T>(feature: TextFeature, prompt: string, scanText: string, check: (v: T, text: string) => CheckResult, extra: { signal?: AbortSignal; onText?: (s: string) => void; deviceCandidate?: (v: T) => boolean } = {}): Promise<Got<T>> {
  const personal = personalHit(scanText, personalValues());
  const cloudOk = () => cloudOpen() && app.state.online && !personal;
  const input = { prompt };
  const checking = app.state.gate.kind === 'checking';
  const take = (r: Extract<CheckedResult<T>, { ok: true }>): Got<T> => ({
    kind: 'ok', value: (r.value ?? (r.text as unknown)) as T, side: sideOf(r), model: r.modelName,
  });
  const fallback = (r: Extract<CheckedResult<T>, { ok: false }>): Fallback => {
    // With three tries the last call was in the cloud, even though the kit reports the first side after a check retry.
    if ((feature === 'F3_note' || feature === 'F7_room') && r.reason === 'timeout' && r.source === 'device' && r.tries < 3) {
      return { kind: 'fallback', why: 'device_timeout' };
    }
    return failOf(r.reason);
  };

  if (await deviceReady()) {
    let checkingDeviceAttempt = true;
    const r = await untilStopped(app.hybrid.router.runChecked<T>(feature, input, {
      check: (v, text) => {
        const result = check(v, text);
        if (!result.ok && checkingDeviceAttempt && extra.deviceCandidate?.(v)) return { ok: true };
        return result;
      },
      opts: { mode: 'ONLY_ON_DEVICE', signal: extra.signal, onText: extra.onText ? (s) => extra.onText!(s) : undefined },
      escalateToCloud: () => {
        checkingDeviceAttempt = false;
        return cloudOk() && app.state.consent.text_features.includes(feature);
      },
    }), extra.signal);
    if (r.ok) return take(r);
    if (r.reason !== 'device_missing' && r.reason !== 'device_busy' && r.reason !== 'device_quota') return fallback(r);
  }
  if (personal) return { kind: 'fallback', why: 'personal' };
  if (!app.state.online) return { kind: 'fallback', why: 'offline' };
  if (!cloudOpen()) {
    // No model, and the cloud gate is closed: S21 still opens once so the person can answer the two questions.
    const why = closedReason();
    if (why === 'age' && app.state.consent.adult === 'no') return { kind: 'fallback', why: 'closed' };
    if (why === 'age' || why === 'country_missing') {
      const d = await askUp(app.hybrid.router.describe(feature, input));
      if (d !== 'send' || !cloudOpen()) return { kind: 'fallback', why: 'closed' };
    } else return { kind: 'fallback', why: 'closed' };
  }
  let consentGiven = false;
  if (!app.state.consent.text_features.includes(feature)) {
    const d = await askUp(app.hybrid.router.describe(feature, input));
    if (d !== 'send') return { kind: 'fallback', why: 'declined' };
    await saveConsent({ text_features: [...new Set([...app.state.consent.text_features, feature])] });
    consentGiven = true;
  }
  if (!cloudOk()) return { kind: 'fallback', why: 'closed' };
  const mode = checking || app.state.gate.kind === 'checking' ? 'ONLY_IN_CLOUD' : AFTER_YES[feature];
  const r = await untilStopped(app.hybrid.router.runChecked<T>(feature, input, { check, opts: { mode, consentGiven, signal: extra.signal } }), extra.signal);
  return r.ok ? take(r) : fallback(r);
}

// ---------- F2 typed line ----------
export interface LineOut { rows: Array<LineRow & { room_id: string | null; original_words?: string }>; side: Side | null; plain: boolean; why?: Fallback['why']; nextTry?: number; left: LeftRow[] }

export async function readLine(line: string, rooms: Room[], signal?: AbortSignal): Promise<LineOut> {
  const text = line.trim().slice(0, 300);
  const prompt = fill(f2, { line: text, line_json_string: JSON.stringify(text), room_names_json: JSON.stringify(rooms.map((r) => r.name)) });
  const refs = rooms.map((r) => ({ id: r.id, name: r.name, kind: r.kind }));
  const checkLine = (v: { items: LineRow[] }, device = false) =>
    checkF2(text, normalizeF2(v).items.map((r: LineRow) => ({ ...r, name: plainName(r.name) })), refs, device);
  const got = await textCall<{ items: LineRow[] }>('F2_line', prompt, `${text} ${rooms.map((r) => r.name).join(' ')}`, (v) => {
    if (checkLine(v).ok) return { ok: true };
    return { ok: false, reason: 'empty', rule: 'use only items the line names, with the line\'s own numbers' };
  }, {
    signal,
    // Let an empty no-loss answer reach the result so its reported source can be checked.
    deviceCandidate: (v) => checkLine(v, true).ok,
  });
  if (got.kind === 'ok') {
    const c = checkLine(got.value, got.side === 'device');
    if (c.ok) return { rows: c.rows, side: got.side, plain: false, left: c.left };
  }
  const fail = got.kind === 'fallback' ? got : { why: 'checks' as const, nextTry: undefined };
  return { rows: [{ ...plainRow(text), room_id: null }], side: null, plain: true, why: fail.why, nextTry: fail.nextTry, left: [] };
}

// ---------- F3 damage note ----------
export async function writeNote(item: Item, words: string, signal?: AbortSignal): Promise<{ text: string; side: Side | null; why?: Fallback['why'] }> {
  const w = words.trim().slice(0, 200);
  if (keepOriginalNote(w)) return { text: w, side: null };
  const state = item.damage_state ? (labels.damage_state as Record<string, string>)[item.damage_state] : undefined;
  const template = state ? f3 : f3.replace(/^State: \{damage_state\}\r?\n/m, '');
  const prompt = fill(template, { name: item.name, damage_state: state ?? '', words: w });
  let kept = '';
  const got = await textCall<string>('F3_note', prompt, `${item.name} ${w}`, (_v, text) => {
    const c = checkF3Candidate(plainText(text), w, item.name);
    if (!c.ok && c.reason === 'damage') return { ok: false, reason: 'context', rule: 'do not add a claim about damage' };
    if (!c.ok) return { ok: false, reason: c.reason === 'digits' ? 'digits' : 'length', rule: 'one sentence, no new numbers' };
    kept = c.text;
    return { ok: true };
  }, { signal });
  if (got.kind === 'ok') {
    // A rewrite that drops a number keeps the original note after one answer.
    if (!checkF3(kept, w, item.name, got.side === 'device').ok) return { text: w, side: null, why: 'checks' };
    return { text: kept, side: got.side };
  }
  return { text: w, side: null, why: got.why };
}

// ---------- F7 what else ----------
export async function whatElse(room: Room, onList: string[], shown: string[], signal?: AbortSignal): Promise<{ pills: Pill[]; why?: Fallback['why'] }> {
  const builtin = (reminders as { rooms: Record<string, Array<{ name: string; category: string }>> }).rooms[room.kind] ?? [];
  const names = onList.slice(0, 40).map((n) => n.slice(0, 30));
  const prompt = fill(f7, { room_kind: (labels.room_kind as Record<string, string>)[room.kind] ?? room.kind, names: names.join(', ') || 'nothing yet' });
  let pills: Pill[] = [];
  const got = await textCall<{ suggestions: string[] }>('F7_room', prompt, names.join(' '), (v) => {
    pills = checkF7(v.suggestions.map(plainName), onList, shown, builtin);
    return { ok: true };
  }, { signal });
  if (got.kind === 'ok') return { pills: pills.map((p) => (p.source === 'model' ? { ...p, side: got.side } : p)) as Pill[] };
  return { pills: checkF7([], onList, shown, builtin), why: got.why };
}

// ---------- F6 letter ----------
export interface LetterIn { cause: string; asks: Ask[]; has_estimates: boolean; has_over_limit: boolean }
export function letterPrompt(i: LetterIn): string {
  return fill(f6, { cause: letterCauseWord(i.cause) });
}

export function standardLetter(estimates: boolean, asks: Ask[]): string {
  return builtinBody(letterBuiltin, { estimates, asks });
}

export async function writeLetter(i: LetterIn, signal?: AbortSignal): Promise<{ body: string; side: Side | null; builtin: boolean; why?: Fallback['why'] }> {
  const body = standardLetter(i.has_estimates, i.asks);
  let opening = '';
  const got = await textCall<string>('F6_letter', letterPrompt(i), '', (_v, text) => {
    const c = checkLetterOpening(text, i.cause);
    if (!c.ok) return { ok: false, reason: c.reason, rule: 'return only the requested opening sentence' };
    opening = c.text;
    return { ok: true };
  }, { signal });
  if (got.kind === 'ok') return { body: opening + '\n\n' + body, side: got.side, builtin: false };
  return { body, side: null, builtin: true, why: got.why };
}

// ---------- F8 prices (interactive) ----------
export async function suggestPrices(rows: Item[], country: string | null, currency: string, places: number, signal?: AbortSignal): Promise<{ ranges: Map<string, { low: number; high: number; side: Side }>; noPrice: string[]; why?: Fallback['why']; nextTry?: number }> {
  const ranges = new Map<string, { low: number; high: number; side: Side }>();
  const noPrice: string[] = [];
  const device = await deviceReady();
  const cloud = cloudOpen() && app.state.online && app.state.consent.text_features.includes('F8_price');
  const size = cloud ? Number(app.hybrid.config.number('price_batch_cloud')) || 20 : Number(app.hybrid.config.number('price_batch_device')) || 5;
  let why: Fallback['why'] | undefined;
  let nextTry: number | undefined;
  for (let i = 0; i < rows.length; i += size) {
    const batch = rows.slice(i, i + size);
    const prompt = pricePrompt(batch, country, currency);
    let res: { ranges: Record<number, { low: number; high: number }>; noPrice: number[] } | null = null;
    const got = await textCall<{ estimates: PriceEntry[] }>('F8_price', prompt, batch.map((b) => b.name).join(' '), (v) => {
      const c = checkF8(batch.map((_, n) => n + 1), v.estimates, places);
      if (!c.ok) return { ok: false, reason: 'ids', rule: 'one entry for each n sent, each n once' };
      res = c;
      return { ok: true };
    }, { signal });
    if (got.kind !== 'ok' || !res) { why = got.kind === 'fallback' ? got.why : 'checks'; nextTry = got.kind === 'fallback' ? got.nextTry : undefined; batch.forEach((b) => noPrice.push(b.id)); if (!device && !cloud) break; continue; }
    const r = res as { ranges: Record<number, { low: number; high: number }>; noPrice: number[] };
    batch.forEach((b, n) => { const x = r.ranges[n + 1]; if (x) ranges.set(b.id, { ...x, side: got.side }); else noPrice.push(b.id); });
  }
  return { ranges, noPrice, why, nextTry };
}

export function pricePrompt(batch: Array<{ name: string; category: string }>, country: string | null, currency: string): string {
  const rowsText = batch.map((b, n) => `${n + 1}. ${b.name}|${b.category}`).join('\n');
  let p = f8.replace(/\{currency\}/g, currency).replace('{rows}', rowsText);
  p = country ? p.replace('{country}', country) : p.replace(' in {country}', '');
  return p.trimEnd();
}

// ---------- F1 photo ----------
export function photoInput(jpegBase64: string, bytes: number, roomKind: string) {
  const max = Number(app.hybrid.config.number('photo_rows_max')) || 8;
  const prompt = fill(f1, { MAX: String(max), room_kind: (labels.room_kind as Record<string, string>)[roomKind] ?? roomKind });
  const attachments: Attachment[] = [{ mimeType: 'image/jpeg', base64: jpegBase64, bytes, label: t('up.feature_F1_photo') }];
  return { max, prompt, attachments };
}

export async function readPhoto(jpegBase64: string, bytes: number, roomKind: string, opts: { cloud?: boolean; signal?: AbortSignal } = {}): Promise<{ rows: PhotoRow[]; side: Side | null; cut: boolean; why?: Fallback['why']; gate?: GateState }> {
  const { max, prompt, attachments } = photoInput(jpegBase64, bytes, roomKind);
  let rows: PhotoRow[] = [];
  let cut = false;
  const check = (v: { items: PhotoRow[] }) => {
    cut = v.items.length > max;
    rows = checkF1(v.items.map((r) => ({ ...r, name: plainName(r.name) })), (stop as { photo_stop: string[] }).photo_stop, max);
    return { ok: true } as CheckResult;
  };
  if (!opts.cloud) {
    const gate = await checkModel(['text', 'image']);
    if (gate.kind === 'checking') return { rows: [], side: null, cut, why: 'no_model' };
    if (gate.kind !== 'available') return { rows: [], side: null, cut, why: 'no_model', gate };
    const r = await app.hybrid.router.runChecked<{ items: PhotoRow[] }>('F1_photo', { prompt, attachments }, { check, opts: { mode: 'ONLY_ON_DEVICE', signal: opts.signal } });
    return r.ok ? { rows, side: sideOf(r), cut } : { rows: [], side: null, cut, why: failOf(r.reason).why };
  }
  // Cloud: one reviewed crop; S21 was shown by the caller with the image tick, so consent is given here.
  if (!cloudOpen() || !app.state.online) return { rows: [], side: null, cut, why: 'closed' };
  const r = await app.hybrid.router.runChecked<{ items: PhotoRow[] }>('F1_photo', { prompt, attachments }, { check, opts: { mode: 'ONLY_IN_CLOUD', consentGiven: true, signal: opts.signal } });
  return r.ok ? { rows, side: sideOf(r), cut } : { rows: [], side: null, cut, why: failOf(r.reason).why };
}

// ---------- F5 personal page (device only, never anything else) ----------
export async function readPage(jpegBase64: string, bytes: number, places: number): Promise<{ form: ReturnType<typeof checkF5>['form']; marks: string[] } | null> {
  if (!(await deviceReady(['text', 'image']))) return null;
  const r = await app.hybrid.router.runChecked<PageAnswer>('F5_page', { prompt: f5.trimEnd(), attachments: [{ mimeType: 'image/jpeg', base64: jpegBase64, bytes }] }, { opts: { mode: 'ONLY_ON_DEVICE' } });
  if (!r.ok || !r.value) return null;
  return checkF5(plainFields(r.value), places, sideOf(r) === 'device');
}

/** S20 "Try it": a full sentence test, device only, never the cloud. */
export async function tryDevice(prompt: string): Promise<{ text: string; side: Side; ms: number } | { error: string }> {
  if (app.state.gate.kind === 'checking') return { error: 'device_missing' };
  try {
    const r = await app.hybrid.router.run<string>('F3_note', { prompt }, { mode: 'ONLY_ON_DEVICE' });
    return { text: r.text, side: sideOf(r), ms: r.ms };
  } catch (e) {
    return { error: (e as { kind?: string }).kind ?? 'error' };
  }
}
