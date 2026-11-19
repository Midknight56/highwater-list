// Spec C T08, web half: schema parity. The same accept and reject cases that Android runs (shared/fixtures/schema-cases/
// ai-schema-cases.json, SchemaParityTest) pass and fail here, through the schema guard the app checks every model answer
// with (web/kit/schemaGuard.ts, loaded as src/ai/hybrid.ts loads it) and through ajv as the reference.
import { describe, it, expect } from 'vitest';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
import Ajv2020 from 'ajv/dist/2020.js';
import addFormats from 'ajv-formats';
import { createSchemaGuard } from '../../kit/schemaGuard';
import type { JsonSchema } from '../../kit/interfaces';

const root = join(__dirname, '../../../shared');
const schemaDir = join(root, 'schemas');
const files: Record<string, JsonSchema> = {};
(function walk(d: string) {
  for (const f of readdirSync(d)) {
    const p = join(d, f);
    if (statSync(p).isDirectory()) walk(p);
    else if (f.endsWith('.json')) files[relative(schemaDir, p).split(sep).join('/')] = JSON.parse(readFileSync(p, 'utf8'));
  }
})(schemaDir);

const guard = createSchemaGuard(files);
const ajv = new Ajv2020({ strict: false, allErrors: true });
addFormats(ajv);
for (const s of Object.values(files)) ajv.addSchema(s as object);

type Case = { schema: string; feature: string; accept: unknown[]; reject: unknown[] };
const cases = (JSON.parse(readFileSync(join(root, 'fixtures/schema-cases/ai-schema-cases.json'), 'utf8')) as { cases: Record<string, Case> }).cases;

describe('T08 schema parity with Android', () => {
  it('the case file covers every AI schema the app uses', () => {
    const ai = Object.keys(files).filter((k) => k.startsWith('ai/') && k.endsWith('.schema.json'));
    expect(ai.length).toBeGreaterThan(0);
    for (const k of ai) expect(Object.values(cases).some((c) => c.schema === k), `${k} has cases`).toBe(true);
  });

  for (const [name, c] of Object.entries(cases)) {
    it(`${name}: every accept case passes and every reject case fails`, () => {
      expect(guard.has(c.schema), `${c.schema} is loaded`).toBe(true);
      const id = (files[c.schema] as { $id?: string }).$id ?? c.schema;
      const ref = ajv.getSchema(id)!;
      c.accept.forEach((v, i) => {
        const r = guard.check(c.schema, v);
        expect(r.ok, `${name} accept[${i}] in the app guard: ${JSON.stringify(r.errors)}`).toBe(true);
        expect(ref(v), `${name} accept[${i}] in ajv`).toBe(true);
      });
      c.reject.forEach((v, i) => {
        expect(guard.check(c.schema, v).ok, `${name} reject[${i}] in the app guard`).toBe(false);
        expect(ref(v), `${name} reject[${i}] in ajv`).toBe(false);
      });
    });
  }
});
