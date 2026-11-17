// The fake model for dev and end to end runs (`?fake=1`, dev builds only, R37). Scripted steps first (the kit's
// FakeStep shape), else a plain answer worked out from the prompt, so a whole journey runs with no real model.
import type { AiBackend, AiModel, InstanceParams, CallInput } from '@kit';
import type { FakeStep } from '../../kit/fakeModel';

export type DeviceState = 'unavailable' | 'downloadable' | 'downloading' | 'available' | 'no_api';
const FIRST: Record<string, string> = {
  F1_photo: 'You list household items seen in one photo',
  F2_line: 'You turn one typed line into rows',
  F3_note: 'Write one plain sentence for an insurance contents list',
  F4_booklet: 'Read the selected policy wording pages.',
  F5_page: 'Read this photo of the first page',
  F6_letter: 'Write the body of a short, polite cover letter',
  F7_room: 'A person is listing what was in one room',
  F8_price: 'Give a usual price range',
};
// A retry puts the broken rule first and the prompt after a blank line, so both starts count.
export const featureOf = (prompt: string) => Object.keys(FIRST).find((k) => prompt.startsWith(FIRST[k]!) || prompt.includes(`\n\n${FIRST[k]!}`)) ?? 'unknown';

function after(prompt: string, label: string): string {
  const i = prompt.lastIndexOf(`\n${label}`);
  return i < 0 ? '' : prompt.slice(i + label.length + 1).split('\n')[0]!.trim();
}

/** Plain answers that pass the app's checks, so the happy path runs end to end. */
export function plainAnswer(prompt: string): string {
  const f = featureOf(prompt);
  if (f === 'F2_line') {
    const line = after(prompt, 'Line:');
    const items = line.split(/,| and /).map((p) => p.trim()).filter(Boolean).map((p) => {
      const qty = /^(\d+)\s/.exec(p);
      const age = /(\d+)\s+years?/.exec(p);
      let name = p.replace(/^\d+\s+/, '').replace(/,?\s*\d+\s+years?(\s+old)?/, '').trim();
      if (qty && Number(qty[1]) > 1) name = name.replace(/s$/, '');
      return { name, qty: qty ? Number(qty[1]) : 1, cat: 'other', age_years: age ? Number(age[1]) : null, room: null };
    });
    return JSON.stringify({ items });
  }
  if (f === 'F1_photo') return JSON.stringify({ items: [{ name: 'sofa', qty: 1, cat: 'furniture' }, { name: 'floor lamp', qty: 1, cat: 'furniture' }, { name: 'rug', qty: 1, cat: 'furniture' }] });
  if (f === 'F3_note') return 'Soaked by flood water and swollen, and it no longer works.';
  if (f === 'F7_room') return JSON.stringify({ suggestions: ['bath mat', 'shower curtain', 'hair dryer', 'scale'] });
  if (f === 'F8_price') {
    const rows = prompt.split('\n').filter((l) => /^\d+\./.test(l.trim()));
    return JSON.stringify({ estimates: rows.map((l) => ({ n: Number(l.trim().split('.')[0]), low: 100, high: 180 })) });
  }
  if (f === 'F6_letter') return 'I am writing about my claim for the loss on {{LOSS_DATE}}. I have listed {{ITEM_COUNT}} items across {{ROOM_COUNT}} rooms, with {{TOTAL_CONFIRMED}} in checked prices. I can send anything else you need.';
  if (f === 'F5_page') return JSON.stringify({ insured_name: 'Pat Example', address: '1 Harbour Road', policy_number: 'HL 2201 77', contents_limit_text: '$50,000', deductible_text: '$1,000', period_start: '2026-01-01', period_end: '2027-01-01' });
  return 'ready';
}

export interface DemoBackend extends AiBackend {
  state: DeviceState;
  scripts: Array<{ match: string; steps: FakeStep[] }>;
  calls: Array<{ feature: string; mode: string; cloudModel: string | null; source: string | null }>;
  instances: number;
  online: () => boolean;
}

export function createDemoBackend(o: { state?: DeviceState; online?: () => boolean } = {}): DemoBackend {
  const b: DemoBackend = {
    state: o.state ?? 'unavailable',
    scripts: [],
    calls: [],
    instances: 0,
    online: o.online ?? (() => true),
    model(p: InstanceParams): AiModel {
      b.instances++;
      const side = (input: CallInput): 'device' | 'cloud' => {
        const deviceOk = b.state === 'available' && (input.attachments ?? []).every((a) => /image\/(jpeg|png)/.test(a.mimeType));
        if (p.mode === 'ONLY_ON_DEVICE') { if (!deviceOk) throw Object.assign(new Error('device missing'), { name: 'NotSupportedError' }); return 'device'; }
        if (p.mode === 'ONLY_IN_CLOUD') return 'cloud';
        if (p.mode === 'PREFER_ON_DEVICE') return deviceOk ? 'device' : 'cloud';
        return b.online() || !deviceOk ? 'cloud' : 'device';
      };
      const answer = async (input: CallInput) => {
        const feature = featureOf(input.prompt);
        let s = side(input);
        if (s === 'cloud' && !b.online()) throw Object.assign(new Error('Failed to fetch'), { name: 'TypeError' });
        const script = b.scripts.find((x) => feature === x.match || input.prompt.includes(x.match));
        const step = script?.steps.shift();
        b.calls.push({ feature, mode: p.mode, cloudModel: s === 'cloud' ? p.cloudModel : null, source: s });
        if (step && 'hang' in step) return new Promise<never>(() => {});
        if (step && 'deviceError' in step) throw Object.assign(new Error(`device ${step.deviceError}`), { name: step.deviceError === 'busy' ? 'OperationError' : 'QuotaExceededError' });
        if (step && 'error' in step) {
          const e = Object.assign(new Error(`AI: ${step.error.message ?? 'error'} (AI/fetch-error)`), { name: 'FirebaseError', code: step.error.code ?? 'fetch-error' }) as Error & { customErrorData?: unknown };
          const details: unknown[] = [];
          if (step.error.retryAfterMs !== undefined) details.push({ '@type': 'type.googleapis.com/google.rpc.RetryInfo', retryDelay: `${step.error.retryAfterMs / 1000}s` });
          e.customErrorData = { status: step.error.status, statusText: '', errorDetails: details };
          throw e;
        }
        if (step && 'text' in step && step.source) s = step.source;
        await new Promise((r) => setTimeout(r, 150));
        return { text: step && 'text' in step ? step.text : plainAnswer(input.prompt), source: s };
      };
      return {
        generate: (input) => answer(input),
        async stream(input, onChunk) {
          const r = await answer(input);
          for (const w of r.text.match(/\S+\s*/g) ?? []) onChunk(w);
          return r;
        },
      } as AiModel;
    },
    async initializeDeviceModel(cb) {
      b.state = 'downloading';
      for (const pct of [0.25, 0.5, 0.75, 1]) { await new Promise((r) => setTimeout(r, 200)); cb(pct); }
      b.state = 'available';
    },
  } as DemoBackend;
  return b;
}

/** A `LanguageModel` stand in tied to the demo state. */
export function demoLanguageModel(b: DemoBackend) {
  if (b.state === 'no_api') return undefined;
  return { availability: async () => (b.state === 'no_api' ? 'unavailable' : b.state) };
}
