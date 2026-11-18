// The booklet's daily reads come from the limits read for this project, and the lists match Remote Config.
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { FREE_DAILY_REQUESTS, HEAVY_LIST, LIGHT_LIST, HEAVY_DAILY_REQUESTS, BOOKLET_ONLY_DAILY_REQUESTS, requestsPerBooklet, bookletReadsADay } from './freeTier';

const file = (p: string) => readFileSync(fileURLToPath(new URL(`../../${p}`, import.meta.url)), 'utf8');

describe('free daily limits', () => {
  it('each model\'s number equals the receipt table (docs/receipts/free-tier.md)', () => {
    const rows = [...file('docs/receipts/free-tier.md').matchAll(/^\| `([\w.-]+)` \| ([\d,]+) \|/gm)].map((m) => [m[1], Number(m[2]!.replace(/,/g, ''))]);
    expect(Object.fromEntries(rows)).toEqual(FREE_DAILY_REQUESTS);
  });
  it('the heavy and light lists equal the Remote Config template, in order', () => {
    const p = JSON.parse(file('firebase/remoteconfig.template.json')).parameters;
    expect(p.cloud_models_heavy.defaultValue.value.split(',')).toEqual(HEAVY_LIST);
    expect(p.cloud_models_light.defaultValue.value.split(',')).toEqual(LIGHT_LIST);
  });
  it('heavy list 500 + 20 + 20 = 540 a day; only gemini-4-hydrogen (20) is the booklet\'s alone', () => {
    expect(HEAVY_DAILY_REQUESTS).toBe(540);
    expect(BOOKLET_ONLY_DAILY_REQUESTS).toBe(20);
  });
  it('requests per booklet: 3 pages 1, 20 pages 1, 21 pages 2, 60 pages 4', () => {
    expect([3, 20, 21, 39, 40, 60].map(requestsPerBooklet)).toEqual([1, 1, 2, 2, 3, 4]);
  });
  it('booklet reads a day for everyone: walkthrough 20 to 540, a 60 page booklet 5 to 135', () => {
    expect(bookletReadsADay(3)).toEqual({ least: 20, most: 540 });
    expect(bookletReadsADay(60)).toEqual({ least: 5, most: 135 });
  });
});
