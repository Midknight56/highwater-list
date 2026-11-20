// Display helpers: money in the claim's currency, dates, and times with AM and PM in the device's own format.
import { formatMoney, parseMoney, plainAmount } from '@shared/logic/money';
import { totals as sumTotals } from '@shared/logic/totals';
import { app } from './core';

export const money = (minor: number | null | undefined) => {
  const c = app.state.snap.claim;
  if (minor == null) return '';
  return formatMoney(minor, c?.currency ?? 'USD', c?.currency_places ?? 2);
};
export const places = () => app.state.snap.claim?.currency_places ?? 2;
export const parseAmount = (text: string, max?: number) => parseMoney(text, places(), max);
export const plain = (minor: number | null) => (minor == null ? '' : plainAmount(minor, places()));
export const time = (ms: number) => new Date(ms).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' });
export const dateText = (iso: string) => new Date(`${iso}T12:00:00`).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
/** A saved time (ISO) as a short local date, for "saved {date}". */
export const savedText = (iso: string) => new Date(iso).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
export const todayIso = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`; };
export function claimTotals() {
  return sumTotals(app.state.snap.items as never);
}
