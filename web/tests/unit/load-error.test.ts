// A saved list that cannot be read (spec: the shared load error, lead 18 Nov): the read fails with a LoadError, writes
// nothing, and start up shows err.load in place of the app, not a blank page and not a new empty list.
import { describe, it, expect } from 'vitest';
import strings from '@shared/tables/strings.en.json';
import { createRepo, LoadError } from '../../src/data/repo';
import { startMessage } from '../../src/app/startMessage';

describe('load error', () => {
  it('a read that throws becomes a LoadError and writes nothing', async () => {
    const writes: string[] = [];
    const store = {
      all: async () => { throw new Error('IndexedDB read failed'); },
      put: async (_s: string, k: string) => { writes.push(k); },
      get: async () => undefined,
      del: async (_s: string, k: string) => { writes.push(k); },
    } as never;
    const repo = createRepo({ store });
    await expect(repo.load()).rejects.toBeInstanceOf(LoadError);
    expect(writes).toEqual([]);
    expect(repo.snap().claim).toBeNull();
  });

  it('start up shows err.load for a failed read, and its own line for anything else', () => {
    expect(startMessage(new LoadError(new Error('x')))).toBe((strings as Record<string, string>)['err.load']);
    expect(startMessage(new Error('no IndexedDB'))).toBeNull();
  });
});
