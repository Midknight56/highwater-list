/// <reference types="node" />
// The public privacy page (/privacy): built from PRIVACY.md at build time, served with no cache, linked from More.
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import events from '../../../shared/tables/events.json';
import strings from '../../../shared/tables/strings.en.json';
// @ts-expect-error plain JS module shared with vite.config.ts
import { privacyPage } from '../../privacy-page.mjs';

const here = (p: string) => fileURLToPath(new URL(p, import.meta.url));
const md = readFileSync(here('../../../PRIVACY.md'), 'utf8');
const hosting = JSON.parse(readFileSync(here('../../../firebase.json'), 'utf8')).hosting as {
  rewrites: Array<{ source: string; destination: string }>; headers: Array<{ source: string; headers: Array<{ key: string; value: string }> }>;
};

describe('the privacy page', () => {
  it('is built from PRIVACY.md and lists every event name and every heading', () => {
    const html = privacyPage(md, 'Highwater List') as string;
    const missing = Object.keys(events).filter((n) => !html.includes(`<code>${n}</code>`));
    expect(missing).toEqual([]);
    for (const h of md.match(/^## .*$/gm) ?? []) expect(html).toContain(`<h2>${h.slice(3).replace(/&/g, '&amp;')}</h2>`);
    expect(html).toContain('<title>Highwater List privacy</title>');
  });

  it('the build writes it: vite.config.ts uses the privacy plugin on PRIVACY.md', () => {
    const cfg = readFileSync(here('../../vite.config.ts'), 'utf8');
    expect(cfg).toMatch(/privacyPlugin\(\{[^}]*PRIVACY\.md/);
  });

  it('hosting serves /privacy before the app catch all, with no cache like "/"', () => {
    const at = hosting.rewrites.findIndex((r) => r.source === '/privacy' && r.destination === '/privacy.html');
    const all = hosting.rewrites.findIndex((r) => r.source === '**');
    expect(at).toBeGreaterThanOrEqual(0);
    expect(at).toBeLessThan(all);
    for (const src of ['/privacy', '/privacy.html']) {
      expect(hosting.headers.find((h) => h.source === src)?.headers).toContainEqual({ key: 'Cache-Control', value: 'no-cache' });
    }
  });

  it('has the one new shared key for the row', () => {
    expect((strings as Record<string, string>)['more.privacy']).toBe('Privacy');
  });
});
