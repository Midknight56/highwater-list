/// <reference types="node" />
// Release leak guard: reading the whole env object (const env = import.meta.env, or passing import.meta.env on) makes
// Vite put every VITE_ value in the bundle, the App Check debug token too. Each value is read as import.meta.env.X.
import { it, expect } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const SRC = fileURLToPath(new URL('../../src', import.meta.url));
const walk = (d: string): string[] => readdirSync(d).flatMap((e) => { const p = join(d, e); return statSync(p).isDirectory() ? walk(p) : /\.tsx?$/.test(e) ? [p] : []; });

it('no web source reads import.meta.env as a whole object', () => {
  const bad = walk(SRC).flatMap((f) => readFileSync(f, 'utf8').split('\n').map((l, i) => [f.slice(SRC.length + 1), i + 1, l] as const))
    .filter(([, , l]) => /import\.meta\.env(?![.\w])/.test(l) && !/^\s*\/\//.test(l))
    .map(([f, n, l]) => `${f}:${n} ${l.trim()}`);
  expect(bad).toEqual([]);
});
