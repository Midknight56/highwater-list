// Where the web kit lives. KIT vendors it into web/kit/. Until then, the hybrid-kit checkout next to this repo.
import { existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { resolve, dirname } from 'node:path';
const here = dirname(fileURLToPath(import.meta.url));
const vendored = resolve(here, 'web/kit/index.ts');
const sibling = resolve(here, process.env.HYBRID_KIT_WEB ?? '../hybrid-kit/web/src/index.ts');
export const kitEntry = existsSync(vendored) ? vendored : sibling;
