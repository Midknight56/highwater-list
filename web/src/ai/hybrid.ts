// Wires the kit for this app: config with in app defaults, schema guard, router, gate, preview, ledger, queue.
import {
  createKitConfig, createSchemaGuard, createRouter, createWebGate, createPreview, createLedger, createKvLedgerStore,
  createCloudQueue, exponentialBackoff, nextHourTop, type AiBackend, type FeatureSpec, type KeyValueStore, type JsonSchema,
  type PayloadDescription, type PreviewDecision, type RemoteSource, type SignalWatcher, type Job, type JobStore, type JobHandler,
  type QueuePolicy, type Router, type ModelGate, type Preview, type Ledger, type LedgerRow, type CloudQueue, type KitConfig,
} from '@kit';
import { canRemember } from './consent';
import allow from '@shared/tables/model-allowlist.json';
import template from '../../../firebase/remoteconfig.template.json';

const schemaFiles = import.meta.glob('../../../shared/schemas/**/*.json', { eager: true, import: 'default' }) as Record<string, JsonSchema>;

/** Schema files keyed by their path under shared/schemas (for example `ai/f2_line_items.schema.json`). */
export function schemas(): Record<string, JsonSchema> {
  const out: Record<string, JsonSchema> = {};
  for (const [p, s] of Object.entries(schemaFiles)) out[p.split('/shared/schemas/')[1]!] = s;
  return out;
}

/** In app defaults: the template's default values, with cloud_enabled false (16.A2: compiled defaults never open the cloud). */
export function defaults(): Record<string, string | number | boolean> {
  const d: Record<string, string | number | boolean> = {};
  for (const [k, v] of Object.entries((template as { parameters: Record<string, { defaultValue: { value: string } }> }).parameters)) d[k] = v.defaultValue.value;
  d.cloud_enabled = 'false';
  d.cloud_allowed_countries = '[]';
  return d;
}

export const FEATURES: FeatureSpec[] = [
  { id: 'F1_photo', mode: 'ONLY_ON_DEVICE', modelListKey: 'cloud_models_light', output: 'json', schemaId: 'ai/f1_photo_items.schema.json', expectedInputs: ['text', 'image'], payloadKind: 'photo' },
  { id: 'F2_line', mode: 'ONLY_ON_DEVICE', modelListKey: 'cloud_models_light', output: 'json', schemaId: 'ai/f2_line_items.schema.json' },
  { id: 'F3_note', mode: 'ONLY_ON_DEVICE', modelListKey: 'cloud_models_light', output: 'text' },
  { id: 'F4_booklet', mode: 'ONLY_IN_CLOUD', modelListKey: 'cloud_models_heavy', output: 'json', schemaId: 'ai/f4_rule_cards.schema.json', payloadKind: 'pdf', cloudTimeoutMs: 120000 },
  { id: 'F5_page', mode: 'ONLY_ON_DEVICE', deviceOnly: true, modelListKey: 'cloud_models_light', output: 'json', schemaId: 'ai/f5_personal_page.schema.json', expectedInputs: ['text', 'image'] },
  { id: 'F6_letter', mode: 'ONLY_ON_DEVICE', modelListKey: 'cloud_models_light', output: 'text' },
  { id: 'F7_room', mode: 'ONLY_ON_DEVICE', modelListKey: 'cloud_models_light', output: 'json', schemaId: 'ai/f7_room_prompts.schema.json' },
  { id: 'F8_price', mode: 'ONLY_ON_DEVICE', modelListKey: 'cloud_models_light', output: 'json', schemaId: 'ai/f8_prices.schema.json' },
];

/** 5a numbers for the queue. */
export function queuePolicy(minGapMs: number): QueuePolicy {
  return {
    backoffMs: (attempt, failure) => (failure === 'rate_limited' ? Math.min(15000 * 2 ** (attempt - 1), 900000) : exponentialBackoff(2000, 8000)(attempt)),
    jitterMs: 5000,
    stepDownAfter: 2,
    onListSpent: 'wait_quota',
    quotaRetryAt: (now, _w, retryAfterMs) => (retryAfterMs != null ? now + retryAfterMs : nextHourTop(now)),
    maxAttempts: 20,
    minGapMs,
    leaseMs: 180000,
    // R10: a run that lapsed with no saved answer may have reached the cloud; it waits for Try now, never resent by itself.
    onLapse: 'hold',
    busyRetriesMs: [2000, 4000, 8000],
  };
}

/** Kit jobs kept in the owner store (the authoritative local record, 16.A3). */
export function createKvJobStore(kv: KeyValueStore): JobStore {
  const subs = new Set<(j: Job[]) => void>();
  const list = async () => {
    const out: Job[] = [];
    for (const k of await kv.keys()) if (k.startsWith('job:')) { const j = await kv.get<Job>(k); if (j) out.push(j); }
    return out.sort((a, b) => a.createdAt - b.createdAt);
  };
  const emit = async () => { const l = await list(); subs.forEach((cb) => cb(l)); };
  return {
    async add(job) { await kv.set(`job:${job.id}`, job); await emit(); },
    async get(id) { return kv.get<Job>(`job:${id}`); },
    list,
    async claim(id, deviceId, t, leaseMs) {
      const j = await kv.get<Job>(`job:${id}`);
      if (!j) return null;
      const free = ((j.status === 'waiting' || j.status === 'waiting_quota') && (j.nextTryAt === null || j.nextTryAt <= t)) || (j.status === 'running' && (j.claimUntil ?? 0) < t);
      if (!free) return null;
      const next = { ...j, status: 'running' as const, claimedBy: deviceId, claimUntil: t + leaseMs, updatedAt: t };
      await kv.set(`job:${id}`, next);
      await emit();
      return next;
    },
    async update(id, patch) { const j = await kv.get<Job>(`job:${id}`); if (j) { await kv.set(`job:${id}`, { ...j, ...patch }); await emit(); } },
    subscribe(cb) { subs.add(cb); list().then(cb); return () => subs.delete(cb); },
    // "Delete my data": the jobs this device holds (they carry the exact text that would go up).
    async clearLocal() { for (const k of await kv.keys()) if (k.startsWith('job:')) await kv.delete(k); await emit(); },
  };
}

export interface Hybrid {
  config: KitConfig;
  router: Router;
  gate: ModelGate;
  preview: Preview;
  ledger: Ledger;
  queue: CloudQueue;
  jobs: JobStore;
  guard: ReturnType<typeof createSchemaGuard>;
  log: string[];
}

export function createHybrid(o: {
  backend: AiBackend;
  source?: RemoteSource;
  kv: KeyValueStore;
  signal: SignalWatcher;
  deviceId: string;
  ask: (d: PayloadDescription) => Promise<PreviewDecision>;
  isCloudOn: () => boolean;
  /** A yes saved for this feature that lets a queued job send with no Send of its own (spec 16.A2). */
  hasStandingYes: (feature: string) => boolean;
  handlers: Record<string, JobHandler>;
  onFinished?: (job: Job) => void | Promise<void>;
  /** Each ledger row the router writes (check_reject). */
  onRecord?: (row: LedgerRow) => void;
  refreshAuth?: () => Promise<void>;
  languageModel?: unknown;
  now?: () => number;
  /** Dev and test builds: keep the last raw answers and router calls for the device proof receipt (trace.ts). */
  trace?: { backend: (b: AiBackend) => AiBackend; router: (r: Router) => Router };
}): Hybrid {
  const log: string[] = [];
  const config = createKitConfig({ defaults: defaults(), allowList: allow as string[], modelListKeys: ['cloud_models_light', 'cloud_models_heavy'], source: o.source, log: (l) => log.push(l) });
  const guard = createSchemaGuard(schemas());
  const preview = createPreview({ store: o.kv, ask: o.ask, canRemember });
  const kitLedger = createLedger({ store: createKvLedgerStore(o.kv), now: o.now });
  const ledger: Ledger = { ...kitLedger, record: async (row) => { const e = await kitLedger.record(row); o.onRecord?.(row); return e; } };
  let router: Router;
  const gate = createWebGate({
    expectedInputs: ['text'],
    init: (cb) => router.initializeDeviceModel(cb),
    ...('languageModel' in o ? { languageModel: o.languageModel as never } : {}),
  });
  const backend = o.trace ? o.trace.backend(o.backend) : o.backend;
  const base = createRouter({ backend, config, gate, features: FEATURES, guard, preview, ledger, signal: o.signal, now: o.now });
  router = o.trace ? o.trace.router(base) : base;
  const jobs = createKvJobStore(o.kv);
  const queue = createCloudQueue({
    store: jobs, payloads: o.kv, deviceId: o.deviceId, policy: queuePolicy(Number(config.number('queue_min_gap_ms')) || 4000),
    handlers: o.handlers, signal: o.signal, isCloudOn: o.isCloudOn, hasStandingYes: o.hasStandingYes,
    modelCount: (feature) => config.modelList(FEATURES.find((f) => f.id === feature)?.modelListKey ?? 'cloud_models_light').length,
    refreshAuth: o.refreshAuth, onFinished: o.onFinished, now: o.now,
  });
  return { config, router, gate, preview, ledger, queue, jobs, guard, log };
}
