// Spec 6h. Exact ratios, compared with big integers. Display rounding is half up to one decimal.

export function offerRow(line: number, paid: number) {
  const cut = Math.max(0, line - paid);
  const tenths = line === 0 ? 0 : Math.floor((cut * 2000 + line) / (2 * line));
  return { cut, paidInFull: paid >= line, cutPctTenths: tenths, cutPctText: `${Math.floor(tenths / 10)}.${tenths % 10}` };
}

type Eligible = { line: number; paid: number };

/** cut_a / line_a > cut_b / line_b, by cross multiplication. */
function greater(ca: bigint, la: bigint, cb: bigint, lb: bigint): boolean {
  return ca * lb > cb * la;
}

/** "Same cut on every item": 5 or more rows with a cut, exact ratio range 0.005 or less. */
export function flatFlag(rows: Eligible[]): boolean {
  const cut = rows
    .map((r) => ({ c: BigInt(Math.max(0, r.line - r.paid)), l: BigInt(r.line) }))
    .filter((r) => r.c > 0n && r.l > 0n);
  if (cut.length < 5) return false;
  let hi = cut[0];
  let lo = cut[0];
  for (const r of cut) {
    if (greater(r.c, r.l, hi.c, hi.l)) hi = r;
    if (greater(lo.c, lo.l, r.c, r.l)) lo = r;
  }
  return 200n * (hi.c * lo.l - lo.c * hi.l) <= hi.l * lo.l;
}

export const NOT_USUALLY_CUT = ['art_antiques', 'jewelry_watches', 'books_media_software'];

export interface OfferItem {
  id: string;
  qty: number;
  confirmed: boolean;
  price_state: string;
  unit_price_minor: number | null;
  insurer_paid_minor: number | null;
  category: string;
}

export function offerSummary(items: OfferItem[]) {
  const eligible = items.filter(
    (i) => i.confirmed && i.price_state === 'confirmed' && i.unit_price_minor != null && i.insurer_paid_minor != null,
  );
  const rows = eligible.map((i) => {
    const line = i.qty * i.unit_price_minor!;
    return { id: i.id, category: i.category, line, paid: i.insurer_paid_minor!, ...offerRow(line, i.insurer_paid_minor!) };
  });
  const heldBack = rows.reduce((n, r) => n + r.cut, 0);
  const flat = flatFlag(rows);
  return {
    rows,
    heldBack,
    flat,
    flatRows: flat ? rows.filter((r) => r.cut > 0).map((r) => r.id) : [],
    notCut: rows.filter((r) => r.cut > 0 && NOT_USUALLY_CUT.includes(r.category)).map((r) => r.id),
  };
}
