// Spec 6l and the F6 opening check. The app writes the letter body and fills every slot.
// The fixed words come from shared/tables/strings.en.json.
import strings from '../tables/strings.en.json';
import writing from '../rules/writing-words.json';
import { fill } from './fill';

const say = (key: string, vars: Record<string, string | number> = {}) => fill((strings as Record<string, string>)[key]!, vars);

export const SLOTS = [
  'LOSS_DATE', 'ITEM_COUNT', 'ROOM_COUNT', 'TOTAL_CONFIRMED', 'TOTAL_ESTIMATED', 'POLICY_NUMBER', 'PROOF_DUE_DATE',
] as const;
export type Slot = (typeof SLOTS)[number];
export type Ask = 'advance' | 'adjuster_visit' | 'more_time';
export const ASKS: Ask[] = ['advance', 'adjuster_visit', 'more_time'];

const SLOT_RE = /\{\{([A-Z_]+)\}\}/g;

/** Lines wrapped inside a paragraph become one line; paragraphs stay apart. */
function paragraphs(text: string): string[] {
  return text
    .replace(/\r\n/g, '\n')
    .split(/\n\s*\n/)
    .map((p) => p.replace(/\s*\n\s*/g, ' ').replace(/ {2,}/g, ' ').trim())
    .filter((p) => p !== '');
}

/** The built in letter with its bracketed parts kept only when their condition holds. Slots stay as tokens. */
export function builtinBody(template: string, opts: { estimates: boolean; asks: Ask[] }): string {
  const on = new Set<string>([...opts.asks, ...(opts.estimates ? ['estimates'] : [])]);
  const kept = template.replace(/\[(estimates|advance|adjuster_visit|more_time): ([^\]]*)\]/g, (_m, key: string, body: string) =>
    on.has(key) ? body : '',
  );
  return paragraphs(kept).join('\n\n');
}

export function letterCauseWord(cause: string): string {
  const word = cause.trim().toLowerCase().replace(/^(an?|the) /, '');
  return writing.causes.includes(word) ? word : 'loss';
}

/** Validate the raw answer before any text is shown or saved. */
export function checkLetterOpening(answer: string, cause: string): { ok: true; text: string } | { ok: false; reason: string } {
  const text = answer.trim();
  if (/\p{Nd}/u.test(text)) return { ok: false, reason: 'digits' };
  if (!text.startsWith(writing.prefix + ' ') || !/^[A-Za-z]+(?: +[A-Za-z]+)*\.$/.test(text)) {
    return { ok: false, reason: 'schema' };
  }
  const words = text.slice(0, -1).toLowerCase().split(/ +/);
  if (words.length > writing.maxWords) return { ok: false, reason: 'words' };
  const expected = letterCauseWord(cause);
  if (!words.includes(expected) || words.some((word) => word !== expected && !writing.words.includes(word))) {
    return { ok: false, reason: 'schema' };
  }
  return { ok: true, text };
}

export type SlotValues = Partial<Record<Slot, string>>;

/** Parts of the filled text, so a screen can underline the app's numbers. A missing value stays a slot part. */
export function fillParts(body: string, values: SlotValues): Array<{ text: string; slot?: Slot; missing?: boolean }> {
  const out: Array<{ text: string; slot?: Slot; missing?: boolean }> = [];
  let last = 0;
  for (const m of body.matchAll(SLOT_RE)) {
    if (m.index! > last) out.push({ text: body.slice(last, m.index) });
    const slot = m[1] as Slot;
    const v = values[slot];
    out.push(v != null && v !== '' ? { text: v, slot } : { text: slot === 'POLICY_NUMBER' ? '[policy number]' : '', slot, missing: true });
    last = m.index! + m[0].length;
  }
  if (last < body.length) out.push({ text: body.slice(last) });
  return out;
}

export function fillSlots(body: string, values: SlotValues): string {
  return fillParts(body, values).map((p) => p.text).join('');
}

export interface LetterHead {
  insured_name?: string;
  address?: string;
  policy_number?: string;
  claim_number?: string;
  today: string; // already formatted in the locale's long date
}

/** Head block, greeting, body and close. Empty lines are left out. */
export function composeLetter(head: LetterHead, filledBody: string): string {
  const lines = [
    head.insured_name,
    ...(head.address ?? '').split(/\r?\n/),
    head.policy_number ? say('pdf.policy_number', { v: head.policy_number }) : '',
    head.claim_number ? say('pdf.claim_number', { v: head.claim_number }) : '',
    head.today,
  ].filter((l): l is string => !!l && l.trim() !== '');
  const close = [say('letter.close'), head.insured_name ?? ''].filter((l) => l !== '');
  return [lines.join('\n'), say('letter.greeting'), filledBody, close.join('\n')].join('\n\n');
}

/** The earliest proof of loss due date among in use deadline cards, or the fixed words. */
export function proofDueText(dues: string[], format: (iso: string) => string): string {
  const sorted = [...dues].sort();
  return sorted.length ? format(sorted[0]) : say('letter.date_fallback');
}
