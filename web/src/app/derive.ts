// Values several screens read: the proof of loss due date, pairs waiting, bytes kept, room totals.
import { dueFor, startFor, dueTone } from '@shared/logic/dueDates';
import { findPairs } from '@shared/logic/names';
import { rowValue } from '@shared/logic/totals';
import type { AppState } from './core';
import { todayIso } from './format';

export function proofDue(s: AppState): { words: string; tone: 'normal' | 'amber' | 'flare'; due: string } | null {
  const claim = s.snap.claim;
  if (!claim) return null;
  let best: { due: string; left: number } | null = null;
  for (const c of s.snap.cards) {
    if (c.kind !== 'deadline' || !c.in_use || c.deadline_task !== 'proof_of_loss') continue;
    const d = dueFor({ date_mode: c.date_mode, start: startFor(c, claim.loss_date), days: c.days, exact_due_date: c.exact_due_date }, todayIso());
    if (d.due && d.left != null && (!best || d.due < best.due)) best = { due: d.due, left: d.left };
  }
  if (!best) return null;
  const l = best.left;
  const words = l >= 2 ? `in ${l} days` : l === 1 ? 'in 1 day' : l === 0 ? 'today' : l === -1 ? '1 day ago' : `${-l} days ago`;
  return { words, tone: dueTone(l), due: best.due };
}

export const pairsOf = (s: AppState) => findPairs(s.snap.items);

export function keptPhotoBytes(s: AppState) {
  return s.photos.filter((p) => !p.shared_crop).reduce((n, p) => n + p.original_bytes, 0);
}

export function roomStats(s: AppState, roomId: string) {
  const rows = s.snap.items.filter((i) => i.room_id === roomId);
  const live = rows.filter((i) => i.confirmed);
  return { count: live.length, waiting: rows.length - live.length, total: live.reduce((n, i) => n + rowValue(i), 0) };
}
