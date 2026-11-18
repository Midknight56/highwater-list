// The letter's stored body (slots kept as tokens) and the slot values code fills at draw time (6l).
import { fillSlots, composeLetter, proofDueText, type SlotValues, type Ask } from '@shared/logic/letter';
import { dueFor, startFor } from '@shared/logic/dueDates';
import { app, type AppState } from './core';
import { money, todayIso, claimTotals } from './format';

export interface LetterRec { body: string; side: 'device' | 'cloud' | 'unknown' | null; builtin: boolean; asks: Ask[]; updated_at: string }

export const longDate = (iso: string) => new Date(`${iso}T12:00:00`).toLocaleDateString(undefined, { day: 'numeric', month: 'long', year: 'numeric' });
export const mediumDate = (iso: string) => new Date(`${iso}T12:00:00`).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' });

export function slotValues(s: AppState): SlotValues {
  const claim = s.snap.claim!;
  const tot = claimTotals();
  const rooms = new Set(s.snap.items.filter((i) => i.confirmed).map((i) => i.room_id));
  const dues: string[] = [];
  for (const c of s.snap.cards) {
    if (c.kind !== 'deadline' || !c.in_use || c.deadline_task !== 'proof_of_loss') continue;
    const d = dueFor({ date_mode: c.date_mode, start: startFor(c, claim.loss_date), days: c.days, exact_due_date: c.exact_due_date }, todayIso());
    if (d.due) dues.push(d.due);
  }
  return {
    LOSS_DATE: longDate(claim.loss_date), ITEM_COUNT: String(tot.items), ROOM_COUNT: String(rooms.size), TOTAL_CONFIRMED: money(tot.documented),
    TOTAL_ESTIMATED: money(tot.estimated), POLICY_NUMBER: s.personal?.policy_number ?? '', PROOF_DUE_DATE: proofDueText(dues, longDate),
  };
}

export async function loadLetter(): Promise<{ letter: LetterRec | null; draft: LetterRec | null }> {
  return { letter: (await app.store.get<LetterRec>('private', 'letter')) ?? null, draft: (await app.store.get<LetterRec>('private', 'letter_draft')) ?? null };
}

export function fullLetter(s: AppState, body: string): string {
  const p = s.personal;
  return composeLetter({ insured_name: p?.insured_name, address: p?.address, policy_number: p?.policy_number, claim_number: p?.claim_number, today: longDate(todayIso()) }, fillSlots(body, slotValues(s)));
}
