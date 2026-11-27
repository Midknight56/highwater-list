// The plain code checks on model answers (spec 5c), run after the schema guard. Same rules on every platform.
import { normal } from './names';
import { numbersIn, sizeOrAgeOnly } from './quoteCheck';
import { parseMoney, majorToMinor, UNIT_MAX } from './money';
import { isRealDate } from './dueDates';
import measurements from '../rules/line-measurements.json';
import emptyNames from '../rules/line-empty-names.json';
import noDamage from '../rules/note-no-damage.json';
import noteContext from '../rules/note-device-context.json';
import pageMoney from '../rules/page-money-labels.json';
import noLoss from '../rules/line-device-no-loss.json';
import pageFields from '../rules/page-device-fields.json';

const words = (s: string) => normal(s).split(' ').filter(Boolean);

// ---------- F1 photo rows ----------
export interface PhotoRow { name: string; qty: number; cat: string }

export function checkF1(items: PhotoRow[], stop: string[], max: number): PhotoRow[] {
  const stopSet = new Set(stop);
  const merged = new Map<string, PhotoRow>();
  for (const r of items) {
    const name = r.name.trim();
    if (!name || stopSet.has(name.toLowerCase())) continue;
    const key = normal(name);
    const prev = merged.get(key);
    if (prev) prev.qty = Math.min(99, prev.qty + r.qty);
    else merged.set(key, { name, qty: r.qty, cat: r.cat });
  }
  return [...merged.values()].slice(0, max);
}

// ---------- F2 typed line rows ----------
export interface LineRow { name: string; qty: number; cat: string; age_years: number | null; room: string | null }
export interface RoomRef { id: string; name: string; kind: string }

/** R14: a native answer may leave out nullable fields. They become null; a missing name still fails the schema. */
export function normalizeF2(obj: any): any {
  if (!obj || !Array.isArray(obj.items)) return obj;
  return {
    ...obj,
    items: obj.items.map((r: any) =>
      r && typeof r === 'object' ? { ...r, age_years: r.age_years ?? null, room: r.room ?? null } : r,
    ),
  };
}

/** A row the checks left out, kept so the person is shown it and why (a valid row is never dropped unseen). */
export interface LeftRow { name: string; qty: number; age_years: number | null; why: 'name' | 'qty' | 'age' | 'measurement' }

type CheckedLineRow = LineRow & { room_id: string | null };

export type F2Result =
  | { ok: true; rows: CheckedLineRow[]; dropped: number; left: LeftRow[] }
  | { ok: false; reason: 'empty'; dropped: number; left: LeftRow[] };

const measurementOnly = new RegExp('^(?:' + measurements.pattern + ')$', 'i');
const emptyName = new RegExp('^(?:' + emptyNames.pattern + ')$', 'i');
const noLossLine = new RegExp('^(?:' + noLoss.line + ')$', 'iu');
const lossName = new RegExp('^(?:' + noLoss.name + ')$', 'iu');
const deviceCountValues = new Map<string, number | null>(Object.entries(noLoss.counts)
  .flatMap(([qty, phrases]) => phrases.map((phrase) => [phrase, Number(qty)] as const)));
// This wording signals a count without supplying a value we can trust.
deviceCountValues.set('tree', null);
const deviceCountWords = [...deviceCountValues.keys()].sort((a, b) => b.length - a.length)
  .map((phrase) => phrase.replace(/ /g, '[ \\t-]+')).join('|');
const deviceCountPattern = new RegExp(
  `(?<![\\p{L}\\p{M}\\p{N}_])(${deviceCountWords})(?=[ \\t]+([\\p{L}\\p{M}\\p{N} \\t'’-]+))`, 'giu',
);

const countContainer = /^(?:bags?|box(?:es)?|cases?|cartons?|crates?|packs?|pallets?)[ \t]+of[ \t]+/i;

function deviceCounts(line: string) {
  const counts: Array<{ qty: number | null; following: string }> = [];
  for (const [, count, following] of line.normalize('NFC').matchAll(deviceCountPattern)) {
    const qty = deviceCountValues.get(count!.toLowerCase().replace(/[ \t-]+/g, ' '));
    if (qty === undefined) continue;
    counts.push({ qty, following: normal(following!) + ' ' });
    if (qty === null && countContainer.test(following!)) {
      counts.push({ qty, following: normal(following!.replace(countContainer, '')) + ' ' });
    }
  }
  return counts;
}

const boundedName = (name: string) => ' ' + normal(name.replace(/×/g, ' x ')) + ' ';

/** Match the item named after the size in the typed line. Model row order can differ. */
function joinMeasurements(line: string, rows: CheckedLineRow[], left: LeftRow[]): CheckedLineRow[] {
  const sizes = rows.filter((r) => measurementOnly.test(r.name));
  const items = rows.filter((r) => !measurementOnly.test(r.name));
  if (!sizes.length || !items.length) return rows;
  const segments = line.split(/[,;\r\n]+/).map(boundedName);
  const names = items.map((r) => boundedName(r.name));
  for (const size of sizes) {
    const key = boundedName(size.name);
    const matches = items.filter((item, i) => {
      const following = names[i]!.replace(key, ' ').trim();
      const fits = names[i]!.includes(key) || size.name.length + 1 + item.name.length <= 80;
      return fits && segments.some((segment) => segment.includes(key + following + ' '));
    });
    if (matches.length !== 1) {
      left.push({ name: size.name, qty: size.qty, age_years: size.age_years, why: 'measurement' });
      continue;
    }
    const item = matches[0]!;
    if (!boundedName(item.name).includes(key)) item.name = size.name + ' ' + item.name;
  }
  return items;
}

export function checkF2(line: string, items: LineRow[], rooms: RoomRef[], device = false): F2Result {
  if (device && noLossLine.test(line.trim())) return { ok: true, rows: [], dropped: 0, left: [] };
  const isEmpty = (r: LineRow) => emptyName.test(r.name.trim()) || (device && lossName.test(r.name.trim()));
  const lineWords = new Set(words(line));
  const stated = new Set(numbersIn(line));
  const sizes = sizeOrAgeOnly(line);
  const counts = device ? deviceCounts(line) : [];
  const rows: CheckedLineRow[] = [];
  const left: LeftRow[] = [];
  let needsQtyReview = false;
  for (const read of items) {
    if (isEmpty(read)) continue;
    // A size or an age read as the count ("55 inch tv" read as 55 TVs) is one thing, and the row is kept.
    const r = sizes.has(read.qty) ? { ...read, qty: 1 } : read;
    // Every word normal() keeps (it drops a an the of my our old new) must be in the line: short real names like "tv"
    // stay, a short word the line never said ("pc") is invented (R16b, a real device answer of 17 Nov 2026).
    const content = words(r.name);
    const invented = content.length === 0 || content.some((w) => !lineWords.has(w));
    const namePrefix = content.join(' ') + ' ';
    const countConflict = !invented && counts.some(({ qty, following }) =>
      qty !== r.qty && following.startsWith(namePrefix));
    const badQty = countConflict || (r.qty !== 1 && !stated.has(r.qty));
    needsQtyReview ||= countConflict;
    const badAge = r.age_years != null && !stated.has(r.age_years);
    if (invented || badQty || badAge) {
      left.push({ name: (r.name ?? '').trim(), qty: r.qty, age_years: r.age_years ?? null, why: invented ? 'name' : badQty ? 'qty' : 'age' });
      continue;
    }
    const want = r.room ? r.room.trim().toLowerCase() : null;
    const room = want ? rooms.find((x) => x.name.toLowerCase() === want || x.kind.replace(/_/g, ' ') === want.replace(/_/g, ' ')) : undefined;
    rows.push({ ...r, name: r.name.trim(), room: room ? room.name : null, room_id: room ? room.id : null });
  }
  // Every row the model gave is a word for no item ("nothing"): there is nothing to add, and no failed read.
  if (items.length && items.every(isEmpty)) {
    return { ok: true, rows: [], dropped: 0, left: [] };
  }
  const joined = joinMeasurements(line, rows, left);
  return joined.length || needsQtyReview
    ? { ok: true, rows: joined, dropped: left.length, left }
    : { ok: false, reason: 'empty', dropped: left.length, left };
}

/** S6 with no model and no cloud: the line becomes one row by plain code. */
export function plainRow(line: string): LineRow & { original_words: string } {
  const t = line.trim();
  return { name: t.slice(0, 80), qty: 1, cat: 'other', age_years: null, room: null, original_words: t };
}

// ---------- F3 damage note ----------
const noDamagePhrase = new RegExp(noDamage.pattern, 'i');
export const keepOriginalNote = (text: string) => noDamagePhrase.test(text);

const missingNoteInformation = new RegExp(noteContext.missingInformation.join('|'), 'i');
const uncertainNote = new RegExp(noteContext.uncertainNote, 'iu');
const lossClaims = noteContext.lossClaims.map((claim) => new RegExp(`(${noteContext.negatedLoss})?(?:${claim})`, 'giu'));
const noteJoins = new Set(noteContext.joins);
const noteSkip = new Set(noteContext.skip);
const noteWord = /[\p{L}\p{M}\p{N}]+(?:['’][\p{L}\p{M}\p{N}]+)*/gu;
const noteCurrency = /[$€£¥₹¢][ \t]*\d+(?:[.,]\d+)*|(?<!\d)\d+(?:[.,]\d+)*[ \t]*[$€£¥₹¢](?![ \t]*\d)|[$€£¥₹¢]/g;

function statesLoss(text: string, claim: RegExp): boolean {
  for (const match of text.matchAll(claim)) {
    if (match[1] === undefined) return true;
  }
  return false;
}

function noteJoinPairs(text: string): Array<string | null> {
  const content = (text.toLowerCase().match(noteWord) ?? []).filter((word) => !noteSkip.has(word));
  return content.flatMap((word, i) => {
    if (!noteJoins.has(word)) return [];
    const next = content[i + 1];
    return [next === undefined ? null : word + ' ' + next];
  });
}

export type NoteCheck = { ok: true; text: string } | { ok: false; reason: 'length' | 'words' | 'lines' | 'currency' | 'digits' | 'forbidden' | 'damage' | 'context' };

export function checkF3Candidate(answer: string, notes: string, itemName: string): NoteCheck {
  const t = (answer ?? '').trim().replace(/^["'“‘]+|["'”’]+$/g, '').trim();
  if (/\r|\n/.test(t)) return { ok: false, reason: 'lines' };
  if (t.length < 10 || t.length > 200) return { ok: false, reason: 'length' };
  if (t.split(/\s+/).length > 25) return { ok: false, reason: 'words' };
  const signedAmounts = new Set((notes.match(noteCurrency) ?? []).map((amount) => amount.replace(/[ \t]/g, '')));
  if ((t.match(noteCurrency) ?? []).some((amount) =>
    !/\d/.test(amount) || !signedAmounts.has(amount.replace(/[ \t]/g, '')))) return { ok: false, reason: 'currency' };
  if (/http/i.test(t)) return { ok: false, reason: 'forbidden' };
  if (keepOriginalNote(notes) || noDamagePhrase.test(t)) return { ok: false, reason: 'damage' };
  const allowedDigits = new Set(`${notes} ${itemName}`.match(/\d+/g) ?? []);
  if ((t.match(/\d+/g) ?? []).some((run) => !allowedDigits.has(run))) return { ok: false, reason: 'digits' };
  return { ok: true, text: t };
}

export function checkF3(answer: string, notes: string, itemName: string, deviceContext = true): NoteCheck {
  const candidate = checkF3Candidate(answer, notes, itemName);
  if (!candidate.ok) return candidate;
  const t = candidate.text;
  const answerDigits = new Set(t.match(/\d+/g) ?? []);
  const missingDigits = (notes.match(/\d+/g) ?? []).filter((run) => !answerDigits.has(run));
  if (missingDigits.length) {
    const spelledNumbers = new Set(numbersIn(t.replace(/\d+/g, 'x')));
    if (missingDigits.some((run) => run.length > 3 || !spelledNumbers.has(Number(run)))) {
      return { ok: false, reason: 'digits' };
    }
  }
  if (deviceContext) {
    const statedJoins = new Set(noteJoinPairs(notes));
    if (uncertainNote.test(notes.trim()) || missingNoteInformation.test(t) ||
        lossClaims.some((claim) => statesLoss(t, claim) && !statesLoss(notes, claim)) ||
        noteJoinPairs(t).some((pair) => pair === null || !statedJoins.has(pair))) {
      return { ok: false, reason: 'context' };
    }
  }
  return { ok: true, text: t };
}

// ---------- F5 personal page ----------
export interface PageAnswer {
  insured_name: string | null;
  address: string | null;
  policy_number: string | null;
  contents_limit_text: string | null;
  deductible_text: string | null;
  period_start: string | null;
  period_end: string | null;
}

const moneyLine = new RegExp('^' + pageMoney.line + '$', 'i');
const contentsLabel = new RegExp('^' + pageMoney.contents + '$', 'i');
const deductibleLabel = new RegExp('^' + pageMoney.deductible + '$', 'i');
const coverHeading = new RegExp('^(?:' + pageFields.cover + ')+$', 'iu');
const fieldAmount = /(?:[$€£][ \t\u00a0\u202f]*)?(?:[0-9]{1,3}(?:[ \u00a0\u202f][0-9]{3})+\b|[0-9]+)(?:[.,][0-9]+)*(?:[ \t\u00a0\u202f]*[$€£])?/g;
const fieldCurrency = /[$€£]/g;
const otherContents = /\b(?:dwelling|building|coverage a|premium|deductible|deducible|franchise)\b/i;
const otherDeductible = /\b(?:wind|hail|hurricane|earthquake|flood|water damage|all (?:other )?perils|premium|contents|contenido|contenu|personal property)\b/i;

export function checkF5(a: PageAnswer, places: number, device = false) {
  let start = a.period_start;
  let end = a.period_end;
  if (!isRealDate(start) || !isRealDate(end) || !(start! < end!)) {
    start = null;
    end = null;
  }
  const money = (text: string | null, label: RegExp, otherLabel: RegExp) => {
    const field = text?.trim() ?? '';
    const match = moneyLine.exec(field);
    let amount: string;
    if (match && label.test(match[1].replace(/[^a-z]+/gi, ' ').trim())) {
      amount = match[2];
    } else {
      if (!device || otherLabel.test(field) || /%/.test(field)) return null;
      const amounts = [...field.matchAll(fieldAmount)];
      if (amounts.length !== 1) return null;
      const [only] = amounts;
      if ((only[0].match(fieldCurrency) ?? []).length !== 1 || /[-−]$/.test(field.slice(0, only.index).trimEnd())) return null;
      amount = only[0];
    }
    const r = parseMoney(amount, places, Number.MAX_SAFE_INTEGER);
    return r.ok ? r.minor : null;
  };
  const name = a.insured_name?.trim() || '';
  const form = {
    insured_name: device && coverHeading.test(name) ? '' : name,
    address: a.address?.trim() || '',
    policy_number: a.policy_number?.trim() || '',
    contents_limit_minor: money(a.contents_limit_text, contentsLabel, otherContents),
    deductible_minor: money(a.deductible_text, deductibleLabel, otherDeductible),
    period_start: start,
    period_end: end,
  };
  const marks = Object.entries(form).filter(([, v]) => v !== '' && v != null).map(([k]) => k);
  return { form, marks };
}

// ---------- F7 room reminders ----------
export interface Pill { name: string; source: 'model' | 'builtin'; category: string }

export function checkF7(
  suggestions: string[],
  onList: string[],
  shown: string[],
  builtin: Array<{ name: string; category: string }>,
  max = 8,
): Pill[] {
  const taken = new Set([...onList, ...shown].map(normal));
  const catOf = new Map(builtin.map((b) => [normal(b.name), b.category]));
  const out: Pill[] = [];
  for (const s of suggestions) {
    const k = normal(s);
    if (!k || taken.has(k) || /\d|[$€£¥₹¢]/.test(s)) continue;
    taken.add(k);
    out.push({ name: s.trim(), source: 'model', category: catOf.get(k) ?? 'other' });
  }
  if (out.length < 3) {
    for (const b of builtin) {
      if (out.length >= 3) break;
      const k = normal(b.name);
      if (taken.has(k)) continue;
      taken.add(k);
      out.push({ name: b.name, source: 'builtin', category: b.category });
    }
  }
  return out.slice(0, max);
}

/** No model and no cloud: the built in list only. */
export function builtinPills(onList: string[], shown: string[], builtin: Array<{ name: string; category: string }>, max = 8): Pill[] {
  return checkF7([], onList, shown, builtin, max).length < 3 && builtin.length === 0
    ? []
    : builtin
        .filter((b) => ![...onList, ...shown].map(normal).includes(normal(b.name)))
        .slice(0, max)
        .map((b) => ({ name: b.name, source: 'builtin' as const, category: b.category }));
}

// ---------- F8 prices ----------
export interface PriceEntry { n: number; low: number | null; high: number | null }

export type F8Result =
  | { ok: true; ranges: Record<number, { low: number; high: number }>; noPrice: number[] }
  | { ok: false; reason: 'ids' };

export function checkF8(sent: number[], estimates: PriceEntry[], places: number): F8Result {
  const seen = estimates.map((e) => e.n);
  const unique = new Set(seen);
  const sentSet = new Set(sent);
  if (unique.size !== seen.length || seen.length !== sent.length || seen.some((n) => !sentSet.has(n))) return { ok: false, reason: 'ids' };
  const ranges: Record<number, { low: number; high: number }> = {};
  const noPrice: number[] = [];
  for (const e of estimates) {
    const ok = e.low != null && e.high != null && e.low <= e.high && e.high <= 10 * e.low;
    const low = ok ? majorToMinor(e.low!, places) : null;
    const high = ok ? majorToMinor(e.high!, places) : null;
    if (low == null || high == null || high > UNIT_MAX) noPrice.push(e.n);
    else ranges[e.n] = { low, high };
  }
  return { ok: true, ranges, noPrice };
}

// ---------- 6f merge ----------
export interface MergeRow {
  id: string;
  created_at: string;
  qty: number;
  photo_ids: string[];
  price_state: 'none' | 'estimate' | 'confirmed';
  unit_price_minor: number | null;
  est_low_minor: number | null;
  est_high_minor: number | null;
  price_origin: string;
  price_checked: boolean;
  age_years: number | null;
  condition: string | null;
  brand_model: string;
  damage_note: string;
}

const RANK = { confirmed: 2, estimate: 1, none: 0 } as const;

/** "Same item": the older row stays with the merged values; the newer row's id is deleted. */
export function mergeRows<T extends MergeRow>(a: T, b: T): { keep: T; deleteId: string } {
  const [older, newer] = a.created_at < b.created_at || (a.created_at === b.created_at && a.id <= b.id) ? [a, b] : [b, a];
  const price = RANK[newer.price_state] > RANK[older.price_state] ? newer : older;
  const keep: T = {
    ...older,
    qty: Math.max(older.qty, newer.qty),
    photo_ids: [...new Set([...older.photo_ids, ...newer.photo_ids])].slice(0, 12),
    price_state: price.price_state,
    unit_price_minor: price.unit_price_minor,
    est_low_minor: price.est_low_minor,
    est_high_minor: price.est_high_minor,
    price_origin: price.price_origin,
    price_checked: price.price_checked,
    age_years: older.age_years ?? newer.age_years,
    condition: older.condition ?? newer.condition,
    brand_model: older.brand_model || newer.brand_model,
    damage_note: newer.damage_note.length > older.damage_note.length ? newer.damage_note : older.damage_note,
  };
  return { keep, deleteId: newer.id };
}
