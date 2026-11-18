// Spec 6m. The CSV is byte for byte the same on every platform (T20).
import { plainAmount } from './money';
import { mid } from './totals';
import { totals } from './totals';
import strings from '../tables/strings.en.json';

const S = strings as Record<string, string>;

// Column names from the shared strings table (csv.col_*), the one source the three apps read. The golden CSV test
// holds the bytes, so a changed word fails it.
export const CSV_COLUMNS = ['no', 'room', 'item', 'brand', 'qty', 'age', 'condition', 'state', 'each', 'total', 'price_is', 'what', 'category', 'photos', 'checked', 'est_low', 'est_high']
  .map((k) => S[`csv.col_${k}`]!);

export interface Labels {
  category: Record<string, string>;
  condition: Record<string, string>;
  damage_state: Record<string, string>;
  price_is: Record<string, string>;
  yes_no: Record<string, string>;
}

export interface CsvRoom {
  id: string;
  name: string;
  order: number;
}

export interface CsvItem {
  id: string;
  room_id: string;
  name: string;
  brand_model: string;
  qty: number;
  category: string;
  age_years: number | null;
  condition: string | null;
  damage_state: string | null;
  damage_note: string;
  unit_price_minor: number | null;
  price_state: 'none' | 'estimate' | 'confirmed';
  est_low_minor: number | null;
  est_high_minor: number | null;
  price_origin: string;
  price_checked: boolean;
  confirmed: boolean;
  photo_ids: string[];
  created_at: string;
}

/** A text cell that a spreadsheet could read as a formula gets a leading quote mark. */
export function guard(text: string): string {
  return /^[=+\-@\t\r]/.test(text) ? `'${text}` : text;
}

function cell(v: string): string {
  return `"${v.replace(/"/g, '""')}"`;
}

export function priceIs(i: CsvItem, labels: Labels): string {
  if (i.price_state === 'estimate') return labels.price_is.estimate;
  if (i.price_state === 'confirmed') return i.price_origin === 'typed' ? labels.price_is.typed : labels.price_is.accepted;
  return labels.price_is.none;
}

/** Confirmed rows only, sorted by room order, then created_at, then id. */
export function exportRows<T extends CsvItem>(items: T[], rooms: CsvRoom[]): T[] {
  const order = new Map(rooms.map((r) => [r.id, r.order]));
  const cmp = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);
  return items
    .filter((i) => i.confirmed)
    .sort((a, b) => (order.get(a.room_id) ?? 1e9) - (order.get(b.room_id) ?? 1e9) || cmp(a.created_at, b.created_at) || cmp(a.id, b.id));
}

export function buildCsv(items: CsvItem[], rooms: CsvRoom[], places: number, labels: Labels): string {
  const roomName = new Map(rooms.map((r) => [r.id, r.name]));
  const money = (m: number | null) => (m == null ? '' : plainAmount(m, places));
  const lines: string[] = [CSV_COLUMNS.map(cell).join(',')];
  exportRows(items, rooms).forEach((i, n) => {
    const each =
      i.price_state === 'confirmed' ? i.unit_price_minor
      : i.price_state === 'estimate' && i.est_low_minor != null && i.est_high_minor != null ? mid(i.est_low_minor, i.est_high_minor)
      : null;
    const row = [
      String(n + 1),
      guard(roomName.get(i.room_id) ?? ''),
      guard(i.name),
      guard(i.brand_model ?? ''),
      String(i.qty),
      i.age_years == null ? '' : String(i.age_years),
      i.condition ? labels.condition[i.condition] : '',
      i.damage_state ? labels.damage_state[i.damage_state] : '',
      money(each),
      money(each == null ? null : each * i.qty),
      priceIs(i, labels),
      guard(i.damage_note ?? ''),
      labels.category[i.category] ?? '',
      String(i.photo_ids.length),
      labels.yes_no[String(i.price_checked)],
      money(i.est_low_minor),
      money(i.est_high_minor),
    ];
    lines.push(row.map(cell).join(','));
  });
  const t = totals(items);
  lines.push('');
  lines.push([cell(S['csv.total_documented']!), cell(plainAmount(t.documented, places))].join(','));
  lines.push([cell(S['csv.total_estimated']!), cell(plainAmount(t.estimated, places))].join(','));
  return '﻿' + lines.join('\r\n') + '\r\n';
}

/** File names use the export's local date; a name that exists gets " (2)" and so on. */
export function exportName(localDate: string, kind: 'pdf' | 'csv' | 'letter', taken: string[] = []): string {
  const base = `highwater-list-${localDate}${kind === 'letter' ? '-letter' : ''}`;
  const ext = kind === 'csv' ? '.csv' : '.pdf';
  let name = base + ext;
  for (let k = 2; taken.includes(name); k++) name = `${base} (${k})${ext}`;
  return name;
}
