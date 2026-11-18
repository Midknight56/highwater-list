import { defineConfig } from 'vitest/config';
// One firebase copy for the test and the app code it imports (root and web/ each install firebase 13.4.0). Two copies
// make Firestore refuse the app's references: "Did you pass a reference from a different Firestore SDK?".
export default defineConfig({
  resolve: { dedupe: ['firebase', '@firebase/app', '@firebase/firestore', '@firebase/auth', '@firebase/component', '@firebase/util'] },
  test: { include: ['tools/rules-test/**/*.test.ts'], testTimeout: 20000, hookTimeout: 30000, fileParallelism: false },
});
