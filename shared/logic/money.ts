// Spec 6a. Money is whole minor units with the claim's decimal places (0 to 3). Integer math only.

export const UNIT_MAX = 99_999_999; // enums.json unit_minor
export const QTY_MAX = 999;
export const ROWS_MAX = 2000;
// 999 x 99,999,999 = 99,899,999,001 (enums.json paid_minor)
export const LINE_MAX = QTY_MAX * UNIT_MAX;
// 2,000 x 99,899,999,001 = 199,799,998,002,000, below 2^53 = 9,007,199,254,740,992 (enums.json policy_minor)
export const CLAIM_MAX = ROWS_MAX * LINE_MAX;

export type MoneyResult = { ok: true; minor: number } | { ok: false; reason: 'empty' | 'invalid' | 'decimals' | 'zero' | 'cap' };

const SIGNS = /[\s  $€£¥₹¢]/g;

function groupsOk(parts: string[]): boolean {
  return parts[0].length >= 1 && parts[0].length <= 3 && parts.slice(1).every((g) => /^\d{3}$/.test(g));
}

/** Typed price to minor units. `max` defaults to the unit cap. */
export function parseMoney(text: string, places: number, max: number = UNIT_MAX): MoneyResult {
  // A booklet may write the currency code: "USD 500.50" or "500.50 USD".
  const s = (text ?? '').trim().replace(/^[A-Z]{3}(?=[\s\d$€£¥₹¢])|(?<=[\d\s])[A-Z]{3}$/, '').replace(SIGNS, '');
  if (s === '') return { ok: false, reason: 'empty' };
  if (!/^[0-9.,]+$/.test(s) || !/\d/.test(s)) return { ok: false, reason: 'invalid' };
  let int = s;
  let frac = '';
  const lastComma = s.lastIndexOf(',');
  const lastDot = s.lastIndexOf('.');
  if (lastComma >= 0 && lastDot >= 0) {
    const dec = lastComma > lastDot ? ',' : '.';
    const at = s.lastIndexOf(dec);
    int = s.slice(0, at).replace(/[.,]/g, '');
    frac = s.slice(at + 1);
    if (/[.,]/.test(frac)) return { ok: false, reason: 'invalid' };
  } else if (lastComma >= 0 || lastDot >= 0) {
    const mark = lastComma >= 0 ? ',' : '.';
    const parts = s.split(mark);
    const many = parts.length > 2;
    let thousands: boolean;
    if (many) {
      if (!groupsOk(parts)) return { ok: false, reason: 'invalid' };
      thousands = true;
    } else if (places === 0) {
      if (!groupsOk(parts)) return { ok: false, reason: 'invalid' };
      thousands = true;
    } else if (places === 3) {
      thousands = false;
    } else {
      thousands = parts[1].length === 3 && parts[0].length >= 1;
    }
    if (thousands) {
      int = parts.join('');
    } else {
      int = parts[0];
      frac = parts[1];
    }
  }
  if (frac.length > places) return { ok: false, reason: 'decimals' };
  if (int === '' && frac === '') return { ok: false, reason: 'invalid' };
  const whole = Number(int === '' ? '0' : int);
  const fracMinor = Number((frac + '0'.repeat(places)).slice(0, places) || '0');
  const minor = whole * 10 ** places + fracMinor;
  if (!Number.isSafeInteger(minor)) return { ok: false, reason: 'cap' };
  if (minor <= 0) return { ok: false, reason: 'zero' };
  if (minor > max) return { ok: false, reason: 'cap' };
  return { ok: true, minor };
}

/** Plain number with exactly `places` decimals, no sign or grouping (CSV, spec 6m). */
export function plainAmount(minor: number, places: number): string {
  if (places === 0) return String(minor);
  const neg = minor < 0;
  const s = String(Math.abs(minor)).padStart(places + 1, '0');
  return (neg ? '-' : '') + s.slice(0, -places) + '.' + s.slice(-places);
}

/** Display money with the platform formatter. Never parsed back. */
export function formatMoney(minor: number, currency: string, places: number, locale?: string): string {
  const major = minor / 10 ** places;
  try {
    return new Intl.NumberFormat(locale, {
      style: 'currency', currency, minimumFractionDigits: places, maximumFractionDigits: places,
    }).format(major);
  } catch {
    return `${currency} ${plainAmount(minor, places)}`;
  }
}

/** Whole major units from a model (F8) to minor units, or null past the cap. */
export function majorToMinor(major: number, places: number): number | null {
  if (!Number.isInteger(major) || major < 1) return null;
  const minor = major * 10 ** places;
  return minor <= UNIT_MAX ? minor : null;
}
