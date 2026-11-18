// Spec A T06: model_gate on a copy of the Remote Config template with a billed model in cloud_models_heavy exits 1
// and prints the name. The real template passes (the control). The copy lives in test-results/, which git ignores.
import { describe, it, expect } from 'vitest';
import { spawnSync } from 'node:child_process';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';

const root = resolve(__dirname, '../../..');
const BILLED = 'gemini-4-argon';

function gate(file: string) {
  const r = spawnSync(process.execPath, ['tools/gates/model_gate.mjs', file], { cwd: root, encoding: 'utf8' });
  return { code: r.status, out: `${r.stdout}${r.stderr}` };
}

describe('T06 model_gate', () => {
  it('the real template passes', () => {
    expect(gate('firebase/remoteconfig.template.json').code).toBe(0);
  });

  it('a template copy with a billed model in cloud_models_heavy exits 1 and names it', () => {
    const tpl = JSON.parse(readFileSync(join(root, 'firebase/remoteconfig.template.json'), 'utf8'));
    const v = tpl.parameters.cloud_models_heavy.defaultValue;
    v.value = `${v.value},${BILLED}`;
    mkdirSync(join(root, 'test-results/t06'), { recursive: true });
    writeFileSync(join(root, 'test-results/t06/remoteconfig.template.json'), JSON.stringify(tpl, null, 2));
    const r = gate('test-results/t06/remoteconfig.template.json');
    expect(r.code).toBe(1);
    expect(r.out).toContain(BILLED);
  });
});
