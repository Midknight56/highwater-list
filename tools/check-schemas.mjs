// Compiles every schema in shared/schemas with Ajv (JSON Schema 2020-12) and lists the keywords each uses.
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';
import Ajv2020 from 'ajv/dist/2020.js';
import addFormats from 'ajv-formats';

const root = new URL('../shared/schemas/', import.meta.url).pathname.replace(/^\/([A-Z]:)/, '$1');
const files = [];
(function walk(d) { for (const f of readdirSync(d)) { const p = join(d, f); statSync(p).isDirectory() ? walk(p) : f.endsWith('.json') && files.push(p); } })(root);
const ajv = new Ajv2020({ strict: true, allErrors: true });
addFormats(ajv);
const schemas = files.map((p) => JSON.parse(readFileSync(p, 'utf8')));
for (const s of schemas) ajv.addSchema(s);
let bad = 0;
for (const s of schemas) {
  try { ajv.getSchema(s.$id) || ajv.compile(s); } catch (e) { bad++; console.log('FAIL', s.$id, e.message); }
}
console.log(`${schemas.length} schemas, ${bad} failed`);
process.exit(bad ? 1 : 0);
