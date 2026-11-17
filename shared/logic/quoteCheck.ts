// Spec 6g. A rule card exists only when its quote is in the booklet's own words.

export function norm(s: string): string {
  return (s ?? '')
    .normalize('NFKC')
    .replace(/[‘’‚‛′]/g, "'")
    .replace(/[“”„‟″]/g, '"')
    .replace(/[–—−]/g, '-')
    .replace(/ /g, ' ')
    .replace(/­/g, '')
    .replace(/\s+/g, ' ')
    .trim();
}

/** Join words split by a line end hyphen: "replace- ment" becomes "replacement". */
export function joinHyphens(s: string): string {
  return s.replace(/([a-z])- ([a-z])/g, '$1$2');
}

export interface SentPage {
  page: number; // the original page number in the booklet
  text: string;
}

export type QuoteResult =
  | { found: true; page: number; endPage: number; places: number }
  | { found: false; reason: 'not_found' | 'amount' | 'timing' };

const DIGIT_AFTER = /^(\d|[.,]\d)/;

/** amount_text must sit in the quote as a whole token, not part of a longer number. */
export function amountInQuote(amountText: string, quote: string): boolean {
  const a = norm(amountText);
  const q = norm(quote);
  if (!a) return false;
  let at = q.indexOf(a);
  while (at >= 0) {
    const before = at === 0 ? '' : q[at - 1];
    const after = q.slice(at + a.length);
    if (!/\d/.test(before) && !DIGIT_AFTER.test(after)) return true;
    at = q.indexOf(a, at + 1);
  }
  return false;
}

/** True when q starts before the join point and ends after it, so it truly crosses the two pages. */
function crosses(joined: string, q: string, splitAt: number): boolean {
  let at = joined.indexOf(q);
  while (at >= 0) {
    if (at < splitAt && at + q.length > splitAt + 1) return true;
    at = joined.indexOf(q, at + 1);
  }
  return false;
}

export function findQuote(
  pages: SentPage[],
  quote: string,
  opts: { amountText?: string | null; timingText?: string | null } = {},
): QuoteResult {
  const q = norm(quote);
  if (!q) return { found: false, reason: 'not_found' };
  if (opts.amountText != null && !amountInQuote(opts.amountText, quote)) return { found: false, reason: 'amount' };
  if (opts.timingText != null && !q.includes(norm(opts.timingText))) return { found: false, reason: 'timing' };
  const hits: Array<[number, number]> = [];
  const byNumber = new Map(pages.map((p) => [p.page, norm(p.text)]));
  for (const p of pages) {
    const t = byNumber.get(p.page)!;
    if (t.includes(q) || joinHyphens(t).includes(q)) hits.push([p.page, p.page]);
  }
  // Two pages are joined only when they were next to each other in the original booklet.
  for (const p of pages) {
    const a = byNumber.get(p.page)!;
    const b = byNumber.get(p.page + 1);
    if (b == null) continue;
    const plain = a + ' ' + b;
    if (crosses(plain, q, a.length) || crosses(joinHyphens(plain), q, joinHyphens(a).length)) hits.push([p.page, p.page + 1]);
  }
  if (hits.length === 0) return { found: false, reason: 'not_found' };
  hits.sort((x, y) => x[0] - y[0]);
  return { found: true, page: hits[0][0], endPage: hits[0][1], places: hits.length };
}

const ONES: Record<string, number> = { one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9 };
const TEENS: Record<string, number> = {
  ten: 10, eleven: 11, twelve: 12, thirteen: 13, fourteen: 14, fifteen: 15, sixteen: 16, seventeen: 17, eighteen: 18, nineteen: 19,
};
const TENS: Record<string, number> = { twenty: 20, thirty: 30, forty: 40, fifty: 50, sixty: 60, seventy: 70, eighty: 80, ninety: 90 };

/** Reads "one" to "nine hundred ninety nine" (with or without "and") or 1 to 3 digits. */
function readNumber(t: string[]): { value: number; used: number } | null {
  if (/^\d{1,3}$/.test(t[0] ?? '')) return { value: Number(t[0]), used: 1 };
  let i = 0;
  let value = 0;
  let any = false;
  if (ONES[t[i]] && t[i + 1] === 'hundred') {
    value += ONES[t[i]] * 100;
    i += 2;
    any = true;
    while (t[i] === 'and') i++;
  }
  if (TENS[t[i]]) {
    value += TENS[t[i]];
    i++;
    any = true;
    if (ONES[t[i]]) {
      value += ONES[t[i]];
      i++;
    }
  } else if (TEENS[t[i]]) {
    value += TEENS[t[i]];
    i++;
    any = true;
  } else if (ONES[t[i]]) {
    value += ONES[t[i]];
    i++;
    any = true;
  }
  return any ? { value, used: i } : null;
}

function tokens(s: string): string[] {
  return norm(s).toLowerCase().replace(/-/g, ' ').split(' ').filter(Boolean);
}

export function numberFromWords(s: string): number | null {
  const t = tokens(s);
  const r = readNumber(t);
  if (!r || r.value < 1 || r.value > 999) return null;
  const next = t[r.used];
  if (next && /^\(\d+\)$/.test(next) && Number(next.slice(1, -1)) !== r.value) return null;
  return r.value;
}

/** Every count a text states: digit runs, and number words read by the 6g reader ("two", "ninety nine"). */
export function numbersIn(text: string): number[] {
  const out: number[] = [];
  const t = tokens(text.replace(/[^\p{L}\p{N}\s-]/gu, ' '));
  for (let i = 0; i < t.length; ) {
    if (/^\d+$/.test(t[i])) {
      out.push(Number(t[i]));
      i++;
      continue;
    }
    const r = readNumber(t.slice(i));
    if (r && r.used > 0 && !/^\d/.test(t[i])) {
      out.push(r.value);
      i += r.used;
    } else i++;
  }
  return out;
}

/** Days only for a plain count of calendar days. Business days, months and years stay quote only. */
export function timingDays(text: string): { days: number | null; date_mode: 'calendar_days' | 'quote_only' } {
  const none = { days: null, date_mode: 'quote_only' as const };
  let t = tokens(text);
  if (t[0] === 'within') t = t.slice(1);
  const r = readNumber(t);
  if (!r || r.value < 1 || r.value > 999) return none;
  let i = r.used;
  if (t[i] && /^\(\d+\)$/.test(t[i])) {
    if (Number(t[i].slice(1, -1)) !== r.value) return none;
    i++;
  }
  if (t[i] === 'calendar') i++;
  if (t[i] !== 'days' && t[i] !== 'day') return none;
  return { days: r.value, date_mode: 'calendar_days' };
}

/** A PDF whose sent pages hold fewer than 200 characters in total is a scan (S13 stops). */
export function isScan(pageTexts: string[]): boolean {
  return pageTexts.reduce((n, t) => n + norm(t).length, 0) < 200;
}

/** "No readable text": fewer than 20 letters or digits on the page. */
export function pageReadable(text: string): boolean {
  return (text.match(/[\p{L}\p{N}]/gu) ?? []).length >= 20;
}
