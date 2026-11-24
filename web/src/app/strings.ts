import strings from '@shared/tables/strings.en.json';
import { fill } from '@shared/logic/fill';

const S = strings as Record<string, string>;

/** A string by key, with {name} slots filled. A missing key shows the key, so a test can find it. */
export function t(key: string, vars: Record<string, string | number> = {}): string {
  const s = S[key] ?? key;
  return fill(s, vars);
}
