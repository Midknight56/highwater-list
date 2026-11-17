// T13 second half: each keysExact list in firestore.rules equals the required list of its schema.
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
const rules = readFileSync(`${root}firebase/firestore.rules`, 'utf8');
const PAIRS: Record<string, string> = { validClaim: 'claim', validRoom: 'room', validItem: 'item', validCard: 'rule_card', validJob: 'job' };

export function keyLists(text: string): Record<string, string[]> {
  const out: Record<string, string[]> = {};
  for (const m of text.matchAll(/function (valid\w+)\(d\)\s*\{\s*return keysExact\(d, \[([^\]]*)\]\)/g)) {
    out[m[1]] = [...m[2].matchAll(/'([a-z0-9_]+)'/g)].map((x) => x[1]);
  }
  return out;
}

export function parity(text: string): string[] {
  const lists = keyLists(text);
  const bad: string[] = [];
  for (const [fn, schema] of Object.entries(PAIRS)) {
    const req: string[] = JSON.parse(readFileSync(`${root}shared/schemas/${schema}.schema.json`, 'utf8')).required;
    const got = lists[fn];
    if (!got) { bad.push(`${fn}: no keysExact list`); continue; }
    const a = [...got].sort().join(','), b = [...req].sort().join(',');
    if (a !== b) bad.push(`${fn} vs ${schema}.schema.json: rules [${got.filter((k) => !req.includes(k))}] schema [${req.filter((k) => !got.includes(k))}]`);
  }
  return bad;
}

describe('T13 rules_parity', () => {
  it('every keysExact list equals its schema required list', () => { expect(parity(rules)).toEqual([]); });
  it('the check catches a dropped key and a renamed key', () => {
    expect(parity(rules.replace("'brand_model',", ''))).toHaveLength(1);
    expect(parity(rules.replace("'payload_ref'", "'payload_path'"))[0]).toContain('payload_path');
  });
});
