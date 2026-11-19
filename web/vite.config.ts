import { defineConfig } from 'vite';
import preact from '@preact/preset-vite';
import { fileURLToPath } from 'node:url';
import { readFileSync } from 'node:fs';
import { privacyPlugin } from './privacy-page.mjs';
import { swPlugin } from './kit/swBuild.mjs';
import { requireKeys } from './kit/requireKeys.mjs';

const r = (p: string) => fileURLToPath(new URL(p, import.meta.url));

// A production build (the one deployed for judges) stops when a Firebase key is missing; tools/gates/prod_guard.mjs
// proves it, and that the demo model stays out of it (release_gate runs it).
const REQUIRED_KEYS = ['VITE_FIREBASE_API_KEY', 'VITE_FIREBASE_APP_ID', 'VITE_FIREBASE_AUTH_DOMAIN', 'VITE_FIREBASE_PROJECT_ID', 'VITE_RECAPTCHA_ENTERPRISE_SITE_KEY'];

export default defineConfig({
  plugins: [requireKeys({ keys: REQUIRED_KEYS, envDir: r('..') }), preact(), privacyPlugin({ policyPath: r('../PRIVACY.md'), appName: JSON.parse(readFileSync(r('../shared/tables/app.json'), 'utf8')).app_name }), swPlugin({ name: 'highwater' })],
  envDir: r('..'),
  resolve: { alias: { '@kit': r('./kit/index.ts'), '@shared': r('../shared') } },
  server: { port: 5173, strictPort: true, fs: { allow: [r('..')] } },
  build: { target: 'es2022', sourcemap: false },
  test: { dir: r('..'), include: ['web/tests/unit/**/*.test.ts', 'shared/logic/**/*.test.ts'], environment: 'node',
    // The app tests boot the whole app in Node; 5 s was too short while a game and other lanes loaded the PC.
    testTimeout: 20000 },
});
