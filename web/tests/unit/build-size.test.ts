/// <reference types="node" />
// T31 first load size: the files the browser needs to show S3 total 600 KB or less compressed. T10 one copy of each
// prompt: the first line of every prompt file is found only in shared/prompts and the build output, and the built copy
// carries the source text whole.
import { describe, it, expect, beforeAll } from 'vitest';
import { execSync } from 'node:child_process';
import { readFileSync, readdirSync, existsSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { gzipSync } from 'node:zlib';
import { fileURLToPath } from 'node:url';

const WEB = fileURLToPath(new URL('../..', import.meta.url));
const OUT = join(WEB, 'dist-size');
type Chunk = { file: string; imports?: string[]; dynamicImports?: string[]; css?: string[]; isEntry?: boolean };

beforeAll(() => {
  if (existsSync(OUT)) rmSync(OUT, { recursive: true, force: true });
  // A production build stops without its Firebase keys (requireKeys); stand-in values are enough to measure sizes.
  const keys = ['VITE_FIREBASE_API_KEY', 'VITE_FIREBASE_APP_ID', 'VITE_FIREBASE_AUTH_DOMAIN', 'VITE_FIREBASE_PROJECT_ID', 'VITE_RECAPTCHA_ENTERPRISE_SITE_KEY'];
  const env = { ...process.env, ...Object.fromEntries(keys.map((k) => [k, process.env[k] || 'stand-in'])) };
  execSync(`npx vite build --outDir dist-size --manifest --logLevel error`, { cwd: WEB, stdio: 'pipe', env });
}, 180000);

describe('T31 first load size', () => {
  it('index.html, the entry chunk, its static imports and their CSS: 600 KB or less gzipped', () => {
    const man = JSON.parse(readFileSync(join(OUT, '.vite', 'manifest.json'), 'utf8')) as Record<string, Chunk>;
    const entry = Object.values(man).find((c) => c.isEntry)!;
    const files = new Set<string>(['index.html']);
    const take = (c: Chunk) => {
      if (files.has(c.file)) return;
      files.add(c.file);
      (c.css ?? []).forEach((f) => files.add(f));
      (c.imports ?? []).forEach((k) => take(man[k]!));
    };
    take(entry);
    const sizes = [...files].map((f) => ({ f, gz: gzipSync(readFileSync(join(OUT, f))).length }));
    const total = sizes.reduce((n, s) => n + s.gz, 0);
    expect(total, sizes.map((s) => `${s.f} ${s.gz}`).join('\n')).toBeLessThanOrEqual(600 * 1024);
  });
});

describe('release build has no model trace', () => {
  // The device proof receipt (src/ai/trace.ts) is for dev and test builds only; a release build must not keep answers.
  it('no file of the production build names __modelTrace', () => {
    const walk = (d: string): string[] => readdirSync(d, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(join(d, e.name)) : [join(d, e.name)]));
    const hits = walk(OUT).filter((f) => /\.(js|html)$/.test(f) && readFileSync(f, 'utf8').includes('__modelTrace'));
    expect(hits).toEqual([]);
  });
});

describe('T10 one copy of each prompt', () => {
  const PROMPTS = fileURLToPath(new URL('../../../shared/prompts/', import.meta.url));
  const walk = (d: string): string[] => readdirSync(d, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(join(d, e.name)) : [join(d, e.name)]));
  const files = readdirSync(PROMPTS).filter((f) => f.endsWith('.txt'));
  // The prompts the web app reads (f2_line_tool is the Android and iPhone tool calling form of F2).
  const used = files.filter((f) => walk(join(WEB, 'src')).some((x) => readFileSync(x, 'utf8').includes(`shared/prompts/${f}`)));
  it('no web source holds a prompt\'s first line; it is read from shared/prompts', () => {
    const src = walk(join(WEB, 'src')).map((f) => readFileSync(f, 'utf8'));
    const hits = files.filter((f) => { const first = readFileSync(join(PROMPTS, f), 'utf8').split('\n')[0]!.trim(); return src.some((s) => s.includes(first)); });
    expect(hits).toEqual([]);
  });
  it('the built app carries each prompt whole', () => {
    const js = walk(join(OUT, 'assets')).filter((f) => f.endsWith('.js')).map((f) => readFileSync(f, 'utf8')).join('\n');
    expect(used.length).toBe(8);
    const missing = used.filter((f) => {
      const text = readFileSync(join(PROMPTS, f), 'utf8');
      return !js.includes(JSON.stringify(text).slice(1, -1)) && !js.includes(text.replace(/`/g, '\\`'));
    });
    expect(missing).toEqual([]);
  });
});
