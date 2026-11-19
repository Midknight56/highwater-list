// shared/ is complete and stable: every schema compiles, every table parses, every prompt exists,
// and the cloud region list matches the Remote Config template (lead ruling 3, 17 Nov).
import { describe, it, expect } from 'vitest';
import { readFileSync, readdirSync, statSync, existsSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import Ajv2020 from 'ajv/dist/2020.js';
import addFormats from 'ajv-formats';

const here = fileURLToPath(new URL('.', import.meta.url));
const read = (p: string) => readFileSync(join(here, p), 'utf8');
const json = (p: string) => JSON.parse(read(p));

function walk(d: string, out: string[] = []): string[] {
  for (const f of readdirSync(d)) {
    const p = join(d, f);
    if (statSync(p).isDirectory()) walk(p, out);
    else out.push(p);
  }
  return out;
}

describe('schemas', () => {
  const files = walk(join(here, 'schemas')).filter((f) => f.endsWith('.json'));
  it('there are 25', () => expect(files.length).toBe(25));
  it('all compile in strict draft 2020-12', () => {
    const ajv = new Ajv2020({ strict: true, allErrors: true });
    addFormats(ajv);
    const schemas = files.map((f) => JSON.parse(readFileSync(f, 'utf8')));
    for (const s of schemas) ajv.addSchema(s);
    for (const s of schemas) expect(() => ajv.getSchema(s.$id)).not.toThrow();
  });
});

describe('prompts', () => {
  for (const p of ['f1_photo', 'f2_line', 'f2_line_tool', 'f3_note', 'f4_booklet', 'f5_page', 'f6_letter', 'f7_room', 'f8_price']) {
    it(p, () => expect(read(`prompts/${p}.txt`).trim().length).toBeGreaterThan(40));
  }
});

describe('tables', () => {
  it('app.json holds the name and the maker in one place', () => {
    const a = json('tables/app.json');
    expect(a.app_name).toBe('Highwater List');
    expect(a.maker).toBe('Midknight Entertainment Ltd.');
    expect(a.app_id).toBe('com.midknightltd.highwaterlist');
  });
  it('model allow list has the three cloud models', () =>
    expect(json('tables/model-allowlist.json')).toEqual(['gemini-3.5-flash-lite', 'gemini-3.8-flash', 'gemini-4-hydrogen']));
  it('room reminders cover every room kind with known categories', () => {
    const enums = json('schemas/enums.json').$defs;
    const r = json('tables/room_reminders.json').rooms;
    expect(Object.keys(r).sort()).toEqual([...enums.room_kind.enum].sort());
    for (const list of Object.values(r) as any[]) for (const i of list) expect(enums.category.enum).toContain(i.category);
  });
  it('events carry only enums and counts, never text (kit telemetry format)', () => {
    const e = json('tables/events.json');
    // 63 until 16.A9 added the 20 action start and end events (dfd0385). Every event is on the privacy page.
    expect(Object.keys(e).length).toBe(83);
    const privacy = read('../PRIVACY.md');
    expect(Object.keys(e).filter((k) => !privacy.includes(k))).toEqual([]);
    for (const params of Object.values(e) as any[])
      for (const v of Object.values(params)) expect(v === 'int' || (Array.isArray(v) && v.every((x) => typeof x === 'string'))).toBe(true);
  });
  it('currencies list has 0 to 3 places', () => {
    const c = json('tables/currencies.json');
    for (const v of Object.values(c.places)) expect([0, 1, 2, 3]).toContain(v);
    for (const code of c.listed) expect(c.places[code]).toBe(2);
  });
  it('letter text has every slot', () => {
    const t = read('tables/letter_builtin.txt');
    for (const s of ['LOSS_DATE', 'ITEM_COUNT', 'ROOM_COUNT', 'TOTAL_CONFIRMED', 'TOTAL_ESTIMATED']) expect(t).toContain(`{{${s}}}`);
  });
});

describe('cloud regions (lead ruling 3)', () => {
  const regions = json('rules/cloud-regions.json');
  const rc = JSON.parse(readFileSync(join(here, '../firebase/remoteconfig.template.json'), 'utf8'));
  it('has a source and a read date', () => {
    expect(regions.source).toMatch(/^https:\/\//);
    expect(regions.readOn).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });
  it('the template condition lists the same countries', () => {
    const cond = rc.conditions.find((c: any) => c.name === 'cloud_allow_region');
    const codes = [...cond.expression.matchAll(/'([a-z]{2})'/g)].map((m: RegExpMatchArray) => m[1].toUpperCase()).sort();
    expect(codes).toEqual([...regions.codes].sort());
  });
  it('cloud_enabled defaults to false', () => expect(rc.parameters.cloud_enabled.defaultValue.value).toBe('false'));
});

describe('ai fixtures', () => {
  const dir = join(here, 'fixtures/ai');
  const files = readdirSync(dir).filter((f) => f.endsWith('.json'));
  const schemaFor: Record<string, string> = {
    f1: 'ai/f1_photo_items.schema.json', f2: 'ai/f2_line_items.schema.json', f4: 'ai/f4_rule_cards.schema.json',
    f5: 'ai/f5_personal_page.schema.json', f7: 'ai/f7_room_prompts.schema.json', f8: 'ai/f8_prices.schema.json',
  };
  const ajv = new Ajv2020({ strict: true, allErrors: true });
  addFormats(ajv);
  for (const f of walk(join(here, 'schemas')).filter((p) => p.endsWith('.json'))) ajv.addSchema(JSON.parse(readFileSync(f, 'utf8')));
  it('there are 25, each with answers and an expect', () => {
    expect(files.length).toBe(25);
    for (const f of files) {
      const x = JSON.parse(readFileSync(join(dir, f), 'utf8'));
      expect(x.answers.length).toBeGreaterThan(0);
      expect(x.expect).toBeTruthy();
    }
  });
  for (const f of files.filter((n) => n.endsWith('_good.json'))) {
    it(`${f} answers pass their schema`, () => {
      const x = JSON.parse(readFileSync(join(dir, f), 'utf8'));
      const id = schemaFor[x.feature];
      if (!id) return; // text features (f3, f6)
      for (const a of x.answers) expect(ajv.validate(id, JSON.parse(a.text)), JSON.stringify(ajv.errors)).toBe(true);
    });
  }
  it('T01 answer fails its schema', () => {
    const x = JSON.parse(readFileSync(join(dir, 't01_no_name.json'), 'utf8'));
    expect(ajv.validate(schemaFor.f2, JSON.parse(x.answers[0].text))).toBe(false);
  });
});

describe('fixtures', () => {
  it('every logic fixture parses and has cases', () => {
    const dir = join(here, 'fixtures/logic');
    const files = readdirSync(dir).filter((f) => f.endsWith('.json'));
    expect(files.length).toBeGreaterThanOrEqual(16);
    for (const f of files) expect(JSON.parse(readFileSync(join(dir, f), 'utf8')).cases.length).toBeGreaterThan(0);
  });
  it('no .env or key file sits in shared', () => {
    for (const f of walk(here)) expect(/\.env$|\.p8$|\.p12$|\.keystore$|google-services\.json$/.test(f)).toBe(false);
  });
  it('the index file exists', () => expect(existsSync(join(here, '../firebase/firestore.indexes.json'))).toBe(true));
});
