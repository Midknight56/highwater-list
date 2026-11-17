import { defineConfig } from 'vitest/config';
import { kitEntry } from './kit-path.mjs';
export default defineConfig({
  resolve: { alias: { '@kit': kitEntry } },
  test: { include: ['shared/**/*.test.ts', 'tools/**/*.test.ts'], environment: 'node' },
});
