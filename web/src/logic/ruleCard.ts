// S14 Rule card logic with no screen: when "Use this rule" may be tapped, and the card that is saved.
import type { Card } from '../data/repo';

/** The S14 checks that do not depend on typing: the quote read, the box ticked, a real scope or date rule.
 *  Spec A S14: a limit is used only with Whole claim or items picked. Spec A 6d: a deadline is used only with Calendar
 *  days or Exact date; "Words only" (quote_only) cannot be in use and shows the quote only. The cloud schema and the
 *  Firestore rules refuse both in use, so such a card would never sync. */
export function useBlock(c: Card, o: { readQuote: boolean; tick: boolean }): 'read' | 'tick' | 'limit' | 'date' | null {
  if (!o.readQuote) return 'read';
  if (c.kind === 'sub_limit' && c.scope === 'quote_only') return 'limit';
  if (c.kind === 'deadline' && c.date_mode !== 'calendar_days' && c.date_mode !== 'exact_date') return 'date';
  if (!o.tick) return 'tick';
  return null;
}

/** The card S14 saves: "Use this rule" (inUse true) or "Not mine" (false). */
export function storedCard(c: Card, o: { inUse: boolean; amountMinor: number | null; days: number | null }): Card {
  const isLimit = c.kind === 'sub_limit';
  const isDate = c.kind === 'deadline';
  return {
    ...c, title: c.title.trim().slice(0, 80), in_use: o.inUse, scope_confirmed: o.inUse || c.scope_confirmed,
    amount_minor: isLimit && o.amountMinor != null ? o.amountMinor : c.amount_minor, days: isDate && c.date_mode === 'calendar_days' ? o.days : null,
    scope: isLimit ? c.scope : 'quote_only',
    // The "What is due" select shows Other while nothing is picked: save what it shows.
    deadline_task: isDate ? c.deadline_task ?? 'other' : c.deadline_task,
  };
}
