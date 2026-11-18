import { defineConfig } from 'vitest/config';
export default defineConfig({ test: { include: ['tools/rules-test/**/*.test.ts'], testTimeout: 20000, hookTimeout: 30000, fileParallelism: false } });
