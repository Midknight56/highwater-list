/// <reference types="node" />
// Boots the real app (core.start) in fake mode inside Node, with the demo backend. Only the browser objects that
// start() touches are stood in. The ask sheet (S21) is answered by `answerAsks`.
import type { PreviewDecision } from '@kit';

type Core = typeof import('../../../src/app/core');

export async function boot(query = ''): Promise<Core> {
  const g = globalThis as Record<string, unknown>;
  g.location = new URL(`http://127.0.0.1/?fake=1${query}`);
  g.window = globalThis;
  if (typeof g.addEventListener !== 'function') g.addEventListener = () => {};
  g.document = { addEventListener() {}, visibilityState: 'visible' };
  Object.defineProperty(navigator, 'onLine', { value: true, configurable: true });
  Object.defineProperty(navigator, 'language', { value: 'en-CA', configurable: true });
  const core = await import('../../../src/app/core');
  await core.start();
  return core;
}

/** Answers every S21 ask with `decision`, and counts them. Also answers the two questions when asked. */
export function answerAsks(core: Core, decision: PreviewDecision, answers?: { adult: 'yes' | 'no'; country: string }) {
  const seen: string[] = [];
  const done = new Set<unknown>();
  const fn = async () => {
    const a = core.app.state.ask;
    if (!a || done.has(a)) return;
    done.add(a);
    seen.push(a.desc.feature);
    if (a.needAnswers && answers) await core.saveConsent({ adult: answers.adult, current_country: answers.country });
    a.resolve(decision);
  };
  core.app.subs.add(fn as never);
  return { seen, stop: () => core.app.subs.delete(fn as never) };
}

export async function stop(core: Core) {
  core.app.hybrid?.queue.stop();
  core.app.subs.clear();
}

/** Waits until `fn` is true (the fake fetch and the queue run on timers). */
export async function until(fn: () => boolean, ms = 3000) {
  const end = Date.now() + ms;
  while (!fn()) {
    if (Date.now() > end) throw new Error('until: timed out');
    await new Promise((r) => setTimeout(r, 10));
  }
}

/** Consent with the cloud gate open for Canada, no feature yes yet. */
export async function openGate(core: Core) {
  await until(() => core.app.state.freshFetch);
  await core.saveConsent({ cloud_help_on: true, adult: 'yes', current_country: 'CA', text_features: [] });
}
