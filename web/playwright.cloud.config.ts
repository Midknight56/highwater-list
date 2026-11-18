// Delete my data on the local emulators (npm run e2e:cloud): the real Firebase code against Auth (9101) and Firestore
// (8081) with firebase/firestore.rules, demo project only, so nothing here reaches the live project. Headless, muted.
import { defineConfig, devices } from '@playwright/test';
import { delimiter, join } from 'node:path';

const java = process.env.JAVA21_HOME ?? 'C:/Users/adria/Tools/jdk21/jdk-21.0.13.0.2+1';
const PORT = 4193;

export default defineConfig({
  testDir: 'tests/e2e-cloud',
  globalSetup: '../tools/gates/playwright_guard.mjs',
  timeout: 90_000,
  workers: 1,
  reporter: [['list']],
  use: { baseURL: `http://127.0.0.1:${PORT}`, headless: true, launchOptions: { args: ['--mute-audio'] }, trace: 'retain-on-failure' },
  projects: [
    { name: 'phone', use: { ...devices['Pixel 5'], viewport: { width: 393, height: 851 } } },
    { name: 'desktop', use: { viewport: { width: 1280, height: 800 } } },
  ],
  webServer: [
    {
      command: 'npx --no-install firebase --config ../firebase.json emulators:start --only auth,firestore --project demo-highwater-list',
      url: 'http://127.0.0.1:8081',
      reuseExistingServer: true,
      timeout: 120_000,
      env: { JAVA_HOME: java, PATH: join(java, 'bin') + delimiter + (process.env.PATH ?? process.env.Path ?? '') },
    },
    {
      command: `npx --no-install vite --port ${PORT} --strictPort --host 127.0.0.1`,
      url: `http://127.0.0.1:${PORT}`,
      reuseExistingServer: false,
      timeout: 60_000,
      env: {
        VITE_FIREBASE_API_KEY: 'demo-key', VITE_FIREBASE_PROJECT_ID: 'demo-highwater-list', VITE_FIREBASE_APP_ID: '1:1:web:1',
        VITE_FIREBASE_AUTH_DOMAIN: 'demo-highwater-list.firebaseapp.com', VITE_APPCHECK_DEBUG_TOKEN: '', VITE_USE_EMULATORS: '1',
      },
    },
  ],
});
