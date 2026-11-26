/// <reference types="node" />
// Spec C R37, web half (Android: no URL; release_gate refuses a fake engine in the release APK). A production URL with
// ?fake=1 activates no test model: isFake() is false outside a test build, and the production build holds no test model
// at all (no demoBackend file, none of its answer text).
import { describe, it, expect, vi, beforeAll, afterEach } from 'vitest';
import { execSync } from 'node:child_process';
import { readFileSync, readdirSync, existsSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const WEB = fileURLToPath(new URL('../../..', import.meta.url));
const OUT = join(WEB, 'dist-r37');
// A line only the test model writes (src/ai/demoBackend.ts plainAnswer for F3).
const MARK = 'Soaked by flood water and swollen, and it no longer works.';

afterEach(() => { vi.unstubAllEnvs(); vi.resetModules(); });

describe('R37 production URL with ?fake=1', () => {
  it('isFake() is false in a production build even with ?fake=1', async () => {
    const g = globalThis as Record<string, unknown>;
    g.location = new URL('https://highwater.example/?fake=1');
    vi.stubEnv('DEV', false);
    vi.stubEnv('MODE', 'production');
    vi.resetModules();
    const core = await import('../../../src/app/core');
    expect(core.isFake()).toBe(false);
  });

  describe('the production build', () => {
    beforeAll(() => {
      if (existsSync(OUT)) rmSync(OUT, { recursive: true, force: true });
      // A production build stops without its Firebase keys (requireKeys); stand-in values are enough to read its files.
      const keys = ['VITE_FIREBASE_API_KEY', 'VITE_FIREBASE_APP_ID', 'VITE_FIREBASE_AUTH_DOMAIN', 'VITE_FIREBASE_PROJECT_ID', 'VITE_RECAPTCHA_ENTERPRISE_SITE_KEY'];
      // NODE_ENV production: vitest sets it to test, and vite then makes a dev build (DEV true) that keeps the test model.
      const env = { ...process.env, NODE_ENV: 'production', ...Object.fromEntries(keys.map((k) => [k, process.env[k] || 'stand-in'])) };
      execSync('npx vite build --outDir dist-r37 --logLevel error', { cwd: WEB, stdio: 'pipe', env });
    }, 180000);

    it('holds no test model file and none of its answer text', () => {
      const files = readdirSync(join(OUT, 'assets'));
      expect(files.filter((f) => /demo|fake/i.test(f))).toEqual([]);
      const holding = files.filter((f) => f.endsWith('.js') && readFileSync(join(OUT, 'assets', f), 'utf8').includes(MARK));
      expect(holding).toEqual([]);
      rmSync(OUT, { recursive: true, force: true });
    });
  });
});
