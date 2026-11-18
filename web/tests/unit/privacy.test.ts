/// <reference types="node" />
// Analytics privacy (spec 7d and 16.A9, PRIVACY.md): every event is listed in the privacy text, and no value can hold
// free text, an id, a name, an amount or a time.
import { describe, it, expect, afterEach } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import events from '../../../shared/tables/events.json';
import { createTelemetry } from '../../kit/telemetry';
import { guardCounts } from '../../src/app/telemetry';
import { boot, stop } from './app/boot';

const table = events as unknown as Record<string, Record<string, 'int' | string[]>>;
const here = (p: string) => fileURLToPath(new URL(p, import.meta.url));
const privacy = readFileSync(here('../../../PRIVACY.md'), 'utf8');

const walk = (dir: string): string[] => readdirSync(dir).flatMap((e) => {
  const p = join(dir, e);
  return statSync(p).isDirectory() ? walk(p) : /\.tsx?$/.test(e) ? [p] : [];
});

/** Event names written in the web code: telemetry.log('x', ...). */
function namesInCode(): string[] {
  const out = new Set<string>();
  for (const f of walk(here('../../src'))) for (const m of readFileSync(f, 'utf8').matchAll(/telemetry\.log\('([a-z_]+)'/g)) out.add(m[1]!);
  return [...out].sort();
}

// A parameter whose name says it could hold personal data, an id, an amount or a time.
const BANNED_KEY = /(^|_)(id|ids|uid|name|text|words|email|phone|address|country|time|date|at|ts|token|key|url|note|quote|amount|cents|price|value|policy)$/;

let core: Awaited<ReturnType<typeof boot>> | null = null;
afterEach(() => { if (core) stop(core); core = null; });

// Every stored record (spec 9 and 10) and where the cloud parts run (lead's order, 18 Nov): the policy names each.
const schemaDir = here('../../../shared/schemas');
const STORED = ['claim', 'room', 'item', 'rule_card', 'job', ...readdirSync(join(schemaDir, 'local')).map((f) => 'local/' + f.replace('.schema.json', ''))];
const strings = JSON.parse(readFileSync(here('../../../shared/tables/strings.en.json'), 'utf8')) as Record<string, string>;
const regions = JSON.parse(readFileSync(here('../../../shared/rules/cloud-regions.json'), 'utf8')) as { codes: string[] };
// Read 18 Nov 2026: `firebase firestore:databases:get "(default)" --project highwater-list` gave "locationId": "nam5".
const FIRESTORE_LOCATION = 'nam5';

describe('the privacy policy names every stored field and where the cloud runs', () => {
  it('each stored record has a row, and the row names every field of its schema', () => {
    const gaps: string[] = [];
    for (const rec of STORED) {
      const schema = JSON.parse(readFileSync(join(schemaDir, rec + '.schema.json'), 'utf8')) as { properties?: Record<string, unknown> };
      const row = privacy.split(String.fromCharCode(10)).find((l) => l.startsWith('|') && l.includes(`(\`${rec}\`)`));
      if (!row) { gaps.push(`${rec}: no row`); continue; }
      for (const f of Object.keys(schema.properties ?? {})) if (!row.includes(`\`${f}\``)) gaps.push(`${rec}.${f}`);
    }
    expect(STORED.length).toBeGreaterThan(15);
    expect(gaps).toEqual([]);
  });

  it('names every Cloud help country, the Firestore location and the free tier warning the app shows', () => {
    for (const c of regions.codes) expect(privacy, c).toContain(strings[`country.${c}`]!);
    expect(privacy).toContain(FIRESTORE_LOCATION);
    expect(privacy).toContain(strings['up.free_line']!.split('. ')[1]!);
  });
});

describe('analytics privacy', () => {
  it('every event in the table is listed in PRIVACY.md', () => {
    const missing = Object.keys(table).filter((n) => !privacy.includes(`| \`${n}\` |`));
    expect(missing).toEqual([]);
  });

  it('every event the code logs is in the table, so it is also in PRIVACY.md', () => {
    const found = namesInCode();
    expect(found.length).toBeGreaterThan(25);
    expect(found.filter((n) => !(n in table))).toEqual([]);
  });

  it('no value can hold free text, an id or a time: every value is a count or one of a few fixed words', () => {
    const bad: string[] = [];
    for (const [name, spec] of Object.entries(table)) {
      for (const [k, rule] of Object.entries(spec ?? {})) {
        if (BANNED_KEY.test(k)) bad.push(`${name}.${k}: the name says it may hold personal data, an id or a time`);
        if (rule === 'int') continue;
        if (!Array.isArray(rule)) { bad.push(`${name}.${k}: ${JSON.stringify(rule)} is not a fixed list`); continue; }
        if (rule.length === 0 || rule.length > 32) bad.push(`${name}.${k}: ${rule.length} words; a fixed list has 1 to 32`);
        for (const w of rule) if (!/^[a-z0-9_]{1,24}$/.test(w)) bad.push(`${name}.${k}: "${w}" is not a short fixed word`);
      }
    }
    expect(bad).toEqual([]);
  });

  it('a number above 999, a negative or a fraction is refused in a test build and capped in a release', () => {
    const tbl = { export_end: { format: ['csv'], rows: 'int', ok: ['0', '1'] } } as never;
    const got: Array<Record<string, string | number>> = [];
    const mk = (strict: boolean) => guardCounts(createTelemetry({ events: tbl, sink: (_n, p) => got.push(p), strict }), strict);
    const test = mk(true);
    expect(() => test.log('export_end', { format: 'csv', rows: 1763412345678, ok: '1' })).toThrow(/0 to 999/);
    expect(() => test.log('export_end', { format: 'csv', rows: -1, ok: '1' })).toThrow(/0 to 999/);
    expect(() => test.log('export_end', { format: 'csv', rows: 2.5, ok: '1' })).toThrow(/0 to 999/);
    expect(test.log('export_end', { format: 'csv', rows: 3, ok: '1' })).toBe(true);
    mk(false).log('export_end', { format: 'csv', rows: 1763412345678, ok: '1' });
    expect(got.at(-1)).toEqual({ format: 'csv', rows: 999, ok: '1' });
  });

  it('the local event log keeps no time: each entry is only a name and its values, and it holds at most 500', async () => {
    core = await boot('');
    const log = core.app.events;
    log.length = 0;
    core.app.telemetry.log('cloud_switch', { on: '1' });
    expect(log).toEqual([{ name: 'cloud_switch', params: { on: '1' } }]);
    for (let i = 0; i < 600; i++) core.app.telemetry.log('cloud_switch', { on: '0' });
    expect(log.length).toBe(500);
  });
});
