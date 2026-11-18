// The app's side of analytics (spec 7d, 16.A9). The kit wrapper allows only listed events and values; this adds the
// count rule (a whole number 0 to 999) and the local event log, the only place events go until Analytics is on.
import type { Telemetry } from '@kit';
import { capCount } from '@kit';

/** A count outside 0 to 999, or a fraction, could carry a time, an amount or an id: refused in debug builds and
 *  tests, capped to 0..999 in a release. */
export function guardCounts(t: Telemetry, strict: boolean): Telemetry {
  return {
    log(name, params = {}) {
      const out: Record<string, string | number> = {};
      for (const [k, v] of Object.entries(params)) {
        if (typeof v === 'number' && (!Number.isInteger(v) || v < 0 || v > 999)) {
          if (strict) throw new Error(`telemetry: "${name}.${k}" must be a count 0 to 999`);
          out[k] = capCount(v);
        } else out[k] = v;
      }
      return t.log(name, out as never);
    },
    refused: () => t.refused(),
  };
}

export interface LoggedEvent { name: string; params: Record<string, string | number> }

/** The last 500 events, in memory only: a name and its values, never a time. Nothing sends or saves it. */
export function eventLog(max = 500) {
  const list: LoggedEvent[] = [];
  const sink = (name: string, params: Record<string, string | number>) => {
    list.push({ name, params: { ...params } });
    if (list.length > max) list.splice(0, list.length - max);
  };
  return { list, sink };
}
