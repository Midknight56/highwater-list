// Runs the rules tests on the Firestore emulator. firebase-tools 15.36.0 needs Java 21 or newer:
// "firebase-tools no longer supports Java version before 21". Uses JAVA_HOME when it is new enough,
// else the Java that Android Studio ships.
import { spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { join } from 'node:path';

const major = (home) => {
  const exe = join(home, 'bin', process.platform === 'win32' ? 'java.exe' : 'java');
  if (!existsSync(exe)) return 0;
  const r = spawnSync(exe, ['-version'], { encoding: 'utf8' });
  const m = /version "(\d+)/.exec(r.stderr ?? '');
  return m ? Number(m[1]) : 0;
};
const candidates = [process.env.JAVA_HOME, 'C:/Users/adria/Tools/jdk21/jdk-21.0.13.0.2+1', 'C:/Program Files/Android/Android Studio/jbr', '/Applications/Android Studio.app/Contents/jbr/Contents/Home'].filter(Boolean);
const home = candidates.find((h) => major(h) >= 21);
if (!home) { console.error('rules tests: no Java 21 or newer found (set JAVA_HOME)'); process.exit(1); }
const env = { ...process.env, JAVA_HOME: home, PATH: `${join(home, 'bin')}${process.platform === 'win32' ? ';' : ':'}${process.env.PATH}` };
const cmd = 'npx firebase emulators:exec --only firestore --project demo-highwater-list "npx vitest run --config tools/rules-test/vitest.config.ts"';
const r = spawnSync(cmd, { stdio: 'inherit', env, shell: true });
process.exit(r.status ?? 1);
