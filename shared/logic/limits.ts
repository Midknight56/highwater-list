// Spec 6c. The person decides which items a limit covers. Each rule is checked on its own.
import { rowValue, type PricedRow } from './totals';

export type LimitStatus = { status: 'over' | 'at' | 'under' | 'nothing'; diff: number };

export function limitStatus(listed: number, amount: number, covered: number): LimitStatus {
  if (covered === 0) return { status: 'nothing', diff: 0 };
  if (listed > amount) return { status: 'over', diff: listed - amount };
  if (listed === amount) return { status: 'at', diff: 0 };
  return { status: 'under', diff: amount - listed };
}

export interface LimitCard {
  scope: 'quote_only' | 'selected_items' | 'whole_claim';
  item_ids: string[];
  amount_minor: number | null;
}

/** null when the card cannot be computed (quote only or no amount). */
export function limitListed(card: LimitCard, items: Array<PricedRow & { id: string }>) {
  if (card.scope === 'quote_only' || card.amount_minor == null) return null;
  const byId = new Map(items.map((i) => [i.id, i]));
  let covered = 0;
  let missing = 0;
  let listed = 0;
  const rows = card.scope === 'whole_claim' ? items : card.item_ids.map((id) => {
    const r = byId.get(id);
    if (!r) missing++;
    return r;
  }).filter((r): r is PricedRow & { id: string } => !!r);
  for (const r of rows) {
    if (!r.confirmed) continue;
    covered++;
    listed += rowValue(r);
  }
  return { listed, covered, missing, ...limitStatus(listed, card.amount_minor, covered) };
}
