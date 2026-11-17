// The bytes line under the S3 card: what stays on the device first, in plain words, then what was sent.
import { describe, it, expect } from 'vitest';
import strings from '../../../shared/tables/strings.en.json';
import { fill } from '../../../shared/logic/fill';
import { bytesLine } from '../../../shared/logic/bytes';

const S = strings as Record<string, string>;
const line = (sent: number, kept: number) => { const l = bytesLine(sent, kept); return fill(S[l.key]!, l.vars); };

describe('S3 bytes line', () => {
  it('says where the photos stay, with their size, then what was sent', () => {
    expect(line(0, 14_200_000)).toBe('Photos stay on this device (14 MB). 0 bytes sent.');
    expect(line(38_000, 212_000_000)).toBe('Photos stay on this device (212 MB). 38 KB sent.');
  });
  it('says nothing about photos when there are none', () => {
    expect(line(0, 0)).toBe('0 bytes sent.');
    expect(line(0, 0)).not.toMatch(/photo/i);
  });
});
