/// <reference types="node" />
// Every colour, type size, radius, spacing and icon size lives in src/ui/tokens.css, so a redesign is a theme swap.
// This fails on a raw colour, a px size, an inline style object or a numeric size prop in any screen, shell or UI file.
import { describe, it, expect } from 'vitest';
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const SRC = fileURLToPath(new URL('../../src', import.meta.url));
const DIRS = ['screens', 'app', 'ui'];
const RULES: Array<[string, RegExp]> = [
  ['raw colour', /(?<![&\w])#[0-9a-fA-F]{3,8}\b|\b(?:rgba?|hsla?)\(/],
  ['px size', /\b\d+(?:\.\d+)?px\b/],
  // A style object may only pass data in as custom properties (style={{ '--fill': ... }}).
  ['inline style', /\bstyle=\{\{(?!\s*'--)/],
  ['numeric size', /(?<![.\w])(?:size|width|height|maxWidth|minWidth|gap|margin|padding|fontSize|borderRadius)\s*[=:]\s*\{?\s*(?:[^}]*\?\s*)?\d/],
];

export function themeFaults(): string[] {
  const out: string[] = [];
  for (const d of DIRS) {
    for (const f of readdirSync(join(SRC, d))) {
      if (!/\.(tsx?|jsx?)$/.test(f)) continue;
      readFileSync(join(SRC, d, f), 'utf8').split('\n').forEach((line: string, i: number) => {
        for (const [name, re] of RULES) if (re.test(line)) out.push(`${d}/${f}:${i + 1} ${name}: ${line.trim().slice(0, 90)}`);
      });
    }
  }
  return out;
}

describe('theme lives in one file', () => {
  it('no raw colour, px size, inline style or numeric size outside tokens.css', () => {
    expect(themeFaults()).toEqual([]);
  });
});
