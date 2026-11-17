import { describe, it, expect } from 'vitest';
import strings from '../../../shared/tables/strings.en.json';
import { fill, bareCounts } from '../../../shared/logic/fill';

describe('count forms', () => {
  it('takes the middle word only at exactly 1', () => {
    const s = '{n} {n|item|items}';
    expect(fill(s, { n: 0 })).toBe('0 items');
    expect(fill(s, { n: 1 })).toBe('1 item');
    expect(fill(s, { n: 2 })).toBe('2 items');
  });
  it('leaves a form alone when its value is missing', () => {
    expect(fill('{n} {n|item|items}', {})).toBe('{n} {n|item|items}');
  });
  it('fills the real strings at 0, 1 and 2', () => {
    const S = strings as Record<string, string>;
    expect(fill(S['send.no_price']!, { n: 1 })).toBe('1 item has no checked price');
    expect(fill(S['send.no_price']!, { n: 2 })).toBe('2 items have no checked price');
    expect(fill(S['policy.rules_found']!, { n: 1, d: 0 })).toBe('1 rule found, 0 dropped.');
    expect(fill(S['policy.rules_found']!, { n: 0, d: 1 })).toBe('0 rules found, 1 dropped.');
    expect(fill(S['more.sign_out_warn']!, { n: 1 })).toMatch(/^1 change is not sent yet/);
  });
  it('no string puts a bare count before a plural noun', () => {
    expect(bareCounts(strings as Record<string, string>)).toEqual([]);
  });
});
