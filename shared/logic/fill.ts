// Fills a string from strings.en.json. Count forms first, then plain names.
// Form {name|one|many}: the middle words when the value is exactly 1, else the last (0 and 2 take the last).
// A missing value leaves the text as it is, so a gap shows instead of a wrong word.
export function fill(template: string, vars: Record<string, string | number> = {}): string {
  return template
    .replace(/\{(\w+)\|([^|{}]*)\|([^|{}]*)\}/g, (m, k: string, one: string, many: string) => (k in vars ? (Number(vars[k]) === 1 ? one : many) : m))
    .replace(/\{(\w+)\}/g, (m, k: string) => (k in vars ? String(vars[k]) : m));
}

/** Plural nouns that must never follow a bare count: "{n} items" needs "{n} {n|item|items}". */
export const COUNT_NOUNS = ['items', 'pairs', 'rules', 'parts', 'days', 'changes', 'photos', 'pages', 'links', 'rows', 'cards', 'jobs'];

/** Keys whose text puts a bare count in front of a plural noun. */
export function bareCounts(strings: Record<string, string>): string[] {
  const re = new RegExp(`\\{\\w+\\}\\s+(${COUNT_NOUNS.join('|')})\\b`);
  return Object.entries(strings).filter(([, v]) => re.test(v)).map(([k]) => k);
}
