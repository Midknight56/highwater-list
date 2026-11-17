// Spec 6e. Decimal units, round half up, move up a unit at 1,000. Integer math, so 9,950,000 cannot round down.

const UNITS: Array<[string, number]> = [['KB', 1e3], ['MB', 1e6], ['GB', 1e9], ['TB', 1e12]];

/** Round n / size half up to d decimals, as an integer count of 10^-d units. */
function scaled(n: number, size: number, d: number): number {
  const f = 10 ** d;
  return Math.floor((n * f * 2 + size) / (size * 2));
}

export function bytesText(n: number): string {
  if (n < 1000) return `${n} bytes`;
  for (let u = 0; u < UNITS.length; u++) {
    const [unit, size] = UNITS[u];
    let d = unit === 'KB' ? 0 : 1;
    let s = scaled(n, size, d);
    if (unit === 'MB' && s >= 100) {
      d = 0; // 10 MB and up: no decimal. 9.95 MB rounds to "10 MB".
      s = scaled(n, size, 0);
    }
    if (s >= 1000 * 10 ** d && u < UNITS.length - 1) continue;
    const text = d === 0 ? String(s) : `${Math.floor(s / 10)}.${s % 10}`;
    return `${text} ${unit}`;
  }
  return `${n} bytes`;
}

/** The S3 bytes line: what stays on the device first, then what was sent. No photos, no photo words. */
export function bytesLine(sentBytes: number, keptPhotoBytes: number): { key: 'list.bytes' | 'list.bytes_no_photos'; vars: { sent: string; kept: string } } {
  return { key: keptPhotoBytes > 0 ? 'list.bytes' : 'list.bytes_no_photos', vars: { sent: bytesText(sentBytes), kept: bytesText(keptPhotoBytes) } };
}
