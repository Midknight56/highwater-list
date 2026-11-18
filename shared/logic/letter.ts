// Spec 6l and the F6 plain code check. Every number in a letter is put in by code, never by a model.
// The fixed words come from shared/tables/strings.en.json.
import strings from '../tables/strings.en.json';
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

export type LetterCheck = { ok: true } | { ok: false; reason: string };

/** F6 plain code check on a model draft, before it is ever shown. */
export function checkLetterDraft(text: string, opts: { estimates: boolean }): LetterCheck {
  const t = (text ?? '').trim();
  if (t.length < 200 || t.length > 1400) return { ok: false, reason: 'length' };
  const paras = paragraphs(t);
  if (paras.length > 4) return { ok: false, reason: 'paragraphs' };
  if (t.split(/\s+/).filter(Boolean).length > 180) return { ok: false, reason: 'words' };
  const used = [...t.matchAll(SLOT_RE)].map((m) => m[1]);
  if (used.some((s) => !(SLOTS as readonly string[]).includes(s))) return { ok: false, reason: 'unknown_slot' };
  const bare = t.replace(SLOT_RE, '');
  if (/\d/.test(bare)) return { ok: false, reason: 'digit' };
  if (/[{}@]/.test(bare) || /http/i.test(bare)) return { ok: false, reason: 'forbidden' };
  if (!used.includes('ITEM_COUNT') || !used.includes('TOTAL_CONFIRMED')) return { ok: false, reason: 'missing_slot' };
  if (!opts.estimates && used.includes('TOTAL_ESTIMATED')) return { ok: false, reason: 'estimate_slot' };
  return { ok: true };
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
