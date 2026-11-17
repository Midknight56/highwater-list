// Spec 6b. Only confirmed rows count anywhere.

export interface PricedRow {
  qty: number;
  confirmed: boolean;
  price_state: 'none' | 'estimate' | 'confirmed';
  unit_price_minor: number | null;
  est_low_minor: number | null;
  est_high_minor: number | null;
  price_checked?: boolean;
}

/** Round half up midpoint, integers only. */
export function mid(low: number, high: number): number {
  return Math.floor((low + high + 1) / 2);
}

/** What a row adds to a sum: its line total, qty x mid for an estimate, else 0. */
export function rowValue(r: PricedRow): number {
  if (r.price_state === 'confirmed' && r.unit_price_minor != null) return r.qty * r.unit_price_minor;
  if (r.price_state === 'estimate' && r.est_low_minor != null && r.est_high_minor != null)
    return r.qty * mid(r.est_low_minor, r.est_high_minor);
  return 0;
}

export function totals(rows: PricedRow[]) {
  let documented = 0;
  let estimated = 0;
  let items = 0;
  let checked = 0;
  let estimates = 0;
  for (const r of rows) {
    if (!r.confirmed) continue;
    items++;
    if (r.price_state === 'confirmed' && r.unit_price_minor != null) {
      documented += r.qty * r.unit_price_minor;
      if (r.price_checked) checked++;
    } else if (r.price_state === 'estimate') {
      estimated += rowValue(r);
      estimates++;
    }
  }
  return { items, documented, estimated, checked, estimates, fill: items === 0 ? 0 : checked / items };
}
