// Spec 6d. Dates with no time of day, so a clock change cannot move them. Words from shared/tables/strings.en.json.
import strings from '../tables/strings.en.json';
import { fill } from './fill';

const say = (key: string, vars: Record<string, string | number> = {}) => fill((strings as Record<string, string>)[key]!, vars);

const DAY = 86_400_000;

export function dayNumber(iso: string): number {
  const [y, m, d] = iso.split('-').map(Number);
  return Math.round(Date.UTC(y, m - 1, d) / DAY);
}

export function isoFromDay(n: number): string {
  return new Date(n * DAY).toISOString().slice(0, 10);
}

export function isRealDate(iso: string | null | undefined): boolean {
  if (!iso || !/^\d{4}-\d{2}-\d{2}$/.test(iso)) return false;
  return isoFromDay(dayNumber(iso)) === iso;
}

export function addDays(iso: string, days: number): string {
  return isoFromDay(dayNumber(iso) + days);
}

export function leftWords(left: number): string {
  if (left > 0) return say('policy.days_left', { n: left });
  if (left === 0) return say('policy.due_today');
  return say('policy.days_late', { n: -left });
}

export function dueTone(left: number): 'normal' | 'amber' | 'flare' {
  if (left <= 3) return 'flare';
  if (left <= 14) return 'amber';
  return 'normal';
}

export interface DueInput {
  date_mode: 'calendar_days' | 'exact_date' | 'quote_only' | null;
  start: string | null; // the loss date or the card's start date, already chosen by counts_from
  days: number | null;
  exact_due_date: string | null;
}

export function dueFor(c: DueInput, today: string): { due: string | null; left: number | null; words: string } {
  if (c.date_mode === 'exact_date') {
    if (!isRealDate(c.exact_due_date)) return { due: null, left: null, words: say('policy.needs_date') };
    const left = dayNumber(c.exact_due_date!) - dayNumber(today);
    return { due: c.exact_due_date, left, words: leftWords(left) };
  }
  if (c.date_mode === 'calendar_days') {
    if (!isRealDate(c.start) || c.days == null) return { due: null, left: null, words: say('policy.needs_start') };
    const due = addDays(c.start!, c.days);
    const left = dayNumber(due) - dayNumber(today);
    return { due, left, words: leftWords(left) };
  }
  return { due: null, left: null, words: say('policy.read_rule') };
}

/** The start date a deadline card counts from (counts_from loss_date uses the claim's loss date). */
export function startFor(card: { counts_from: string | null; start_date: string | null }, lossDate: string): string | null {
  return card.counts_from === 'loss_date' ? lossDate : card.start_date;
}
