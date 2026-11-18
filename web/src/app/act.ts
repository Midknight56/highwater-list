// Spec A 16.A9: an action logs <name>_start, then exactly one <name>_end with its result (success, failed, cancelled,
// blocked). A failed save ends as failed and shows the save error (guarded); the caller gets undefined.
import { app, guarded } from './core';

export type ActResult = 'success' | 'failed' | 'cancelled' | 'blocked';

export async function act<T>(base: string, params: Record<string, string>, fn: () => Promise<T>, result: (r: T) => ActResult = () => 'success'): Promise<T | undefined> {
  app.telemetry.log(`${base}_start`, params);
  const box = await guarded(async () => ({ v: await fn() }));
  app.telemetry.log(`${base}_end`, { ...params, result: box ? result(box.v) : 'failed' });
  return box?.v;
}
