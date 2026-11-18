import { defineConfig } from 'vite';
import preact from '@preact/preset-vite';
import { fileURLToPath } from 'node:url';

const r = (p: string) => fileURLToPath(new URL(p, import.meta.url));

export default defineConfig({
  plugins: [preact()],
  envDir: r('..'),
  resolve: { alias: { '@kit': r('./kit/index.ts'), '@shared': r('../shared') } },
  server: { port: 5173, strictPort: true, fs: { allow: [r('..')] } },
  build: { target: 'es2022', sourcemap: false },
  test: { dir: r('..'), include: ['web/tests/unit/**/*.test.ts', 'shared/logic/**/*.test.ts'], environment: 'node',
    // The app tests boot the whole app in Node; 5 s was too short while a game and other lanes loaded the PC.
    testTimeout: 20000 },
});
