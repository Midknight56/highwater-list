// The web splits a booklet with the shared part size, and the shared request count equals the real split.
import { describe, it, expect } from 'vitest';
import { parts } from '../../src/logic/pdfPages';
import { requestsPerBooklet } from '@shared/logic/freeTier';

describe('booklet parts', () => {
  it('requestsPerBooklet(n) equals the number of parts the web sends, 1 to 300 pages', () => {
    for (let n = 1; n <= 300; n++) expect(requestsPerBooklet(n), `${n} pages`).toBe(parts(Array.from({ length: n }, (_, i) => i)).length);
  });
});
