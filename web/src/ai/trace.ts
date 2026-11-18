// Device proof receipt, dev and test builds only (core.ts turns it on when the build mode is not "production").
// Keeps the last 20 raw model answers and the last 20 router calls in memory on globalThis.__modelTrace, so a failed
// proof run shows whether the model hung, answered empty, or a check refused the answer. Never sent, never stored.
import type { AiBackend, Router } from '@kit';

export interface TracedAnswer { source: string | null; state: 'running' | 'done' | 'error'; text: string | null; error: string | null; ms: number | null }
export interface TracedCall { feature: string; ok: boolean; side: string | null; model: string | null; reason: string | null; failure: string | null; tries: number | null; ms: number }

const MAX = 20;
export const modelTrace = { answers: [] as TracedAnswer[], calls: [] as TracedCall[] };
const keep = <T>(list: T[], v: T) => { list.push(v); if (list.length > MAX) list.splice(0, list.length - MAX); return v; };

/** Wraps each model call: an entry is made "running" at the start and filled in with the raw text or the error. */
export function traceBackend(b: AiBackend): AiBackend {
  Object.assign(globalThis, { __modelTrace: modelTrace });
  const watch = async (call: () => Promise<{ text: string; source: string }>) => {
    const t0 = performance.now();
    const e = keep(modelTrace.answers, { source: null, state: 'running', text: null, error: null, ms: null } as TracedAnswer);
    try {
      const r = await call();
      Object.assign(e, { source: r.source, state: 'done', text: String(r.text ?? '').slice(0, 20000), ms: Math.round(performance.now() - t0) });
      return r;
    } catch (err) {
      Object.assign(e, { state: 'error', error: String(err).slice(0, 500), ms: Math.round(performance.now() - t0) });
      throw err;
    }
  };
  return {
    model(params) {
      const m = b.model(params);
      return {
        generate: (input, signal) => watch(() => m.generate(input, signal)) as ReturnType<typeof m.generate>,
        stream: (input, onChunk, signal) => watch(() => m.stream(input, onChunk, signal)) as ReturnType<typeof m.stream>,
      };
    },
    initializeDeviceModel: (cb) => b.initializeDeviceModel(cb),
  };
}

/** Wraps the router: each call's feature, the side that answered, and why a check refused it. */
export function traceRouter(r: Router): Router {
  Object.assign(globalThis, { __modelTrace: modelTrace });
  const note = (feature: string, t0: number, res: Record<string, unknown>) => {
    keep(modelTrace.calls, {
      feature, ok: res.ok !== false, side: (res.source as string) ?? null, model: (res.modelName as string) ?? null,
      reason: (res.reason as string) ?? null, failure: (res.failure as string) ?? null, tries: (res.tries as number) ?? null,
      ms: Math.round(performance.now() - t0),
    });
  };
  return {
    run<T>(f: string, i: Parameters<Router['run']>[1], o?: Parameters<Router['run']>[2]) { const t0 = performance.now(); return r.run<T>(f, i, o).then((res) => { note(f, t0, res as never); return res; }); },
    runChecked(f, i, o) { const t0 = performance.now(); return r.runChecked(f, i, o as never).then((res) => { note(f, t0, res as never); return res; }) as never; },
    willUseCloud: (f, i, o) => r.willUseCloud(f, i, o),
    describe: (f, i, o) => r.describe(f, i, o),
    initializeDeviceModel: (cb) => r.initializeDeviceModel(cb),
    feature: (id) => r.feature(id),
  };
}
