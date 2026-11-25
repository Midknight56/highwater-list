// A model answers in Markdown ("1. **Circle**"). Each field a screen shows is made plain where the answer comes in, so
// every screen, file and export gets the words without the marks. The person's own words and the booklet's quotes are
// never changed.
import { plainAnswer } from '@kit';

export const plainText = (s: string) => plainAnswer(s).trim();

/** One name or title: no list dot either. */
export const plainName = (s: string) => plainText(s).replace(/^•\s*/u, '');

export function plainFields<T extends object>(o: T): T {
  return Object.fromEntries(Object.entries(o).map(([k, v]) => [k, typeof v === 'string' ? plainName(v) : v])) as T;
}
