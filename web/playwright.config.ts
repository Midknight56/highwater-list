import { defineConfig, devices } from '@playwright/test';

// Headless only, sound muted, one worker. The test build (`--mode e2e`) keeps the fake model and fake cloud (?fake=1).
export default defineConfig({
  testDir: 'tests/e2e',
  timeout: 60_000,
  workers: 1,
  reporter: [['list']],
  use: {
    baseURL: 'http://127.0.0.1:4191',
    headless: true,
    launchOptions: { args: ['--mute-audio'] },
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'phone', use: { ...devices['Pixel 5'], viewport: { width: 393, height: 851 } } },
    { name: 'desktop', use: { viewport: { width: 1280, height: 800 } } },
  ],
  webServer: {
    command: 'npm run preview:e2e',
    url: 'http://127.0.0.1:4191',
    reuseExistingServer: false,
    timeout: 120_000,
  },
});
