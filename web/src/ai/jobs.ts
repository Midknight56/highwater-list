// Cloud jobs: the booklet (F4) and prices made with no signal (F8). Payloads stay on the device (G4). A finished
// job's result is checked by plain code, then applied once with stable ids (16.A3).
import type { Job, JobHandler, Json } from '@kit';
import f4 from '@shared/prompts/f4_booklet.txt?raw';
import { findQuote, amountInQuote, norm, timingDays } from '@shared/logic/quoteCheck';
import { parseMoney } from '@shared/logic/money';
import { checkF8, type PriceEntry } from '@shared/logic/aiChecks';
import { app, refreshWaiting, toast } from '../app/core';
import { sha256Hex } from '../data/journal';
import { blankCard, type Card, type JobDoc } from '../data/repo';
import { pricePrompt } from './features';
import { t } from '../ui/parts';

export interface BookletPart { base64: string; bytes: number; map: number[] }
export interface BookletPayload { work_id: string; source_id: string; source_sha256: string; pages: Array<{ page: number; text: string }>; parts: BookletPart[] }
export interface PricesPayload { work_id: string; rows: Array<{ id: string; name: string; category: string; hash: string }>; country: string | null; currency: string }

interface RawCard { kind: Card['kind']; title: string; quote: string; page: number; amount_text: string | null; timing_text: string | null }

export function jobHandlers(): Record<string, JobHandler> {
  return {
    async booklet(job, ctx) {
      const p = ctx.payload as unknown as BookletPayload;
      const progressKey = `booklet-progress:${job.id}`;
      const done = ((await app.store.get<Array<{ i: number; cards: RawCard[]; model: string | null } | { i: number; failed: true }>>('work', progressKey)) ?? []);
      for (let i = 0; i < p.parts.length; i++) {
        if (done.some((d) => d.i === i)) continue;
        const part = p.parts[i]!;
        const pageMap = part.map.map((orig, n) => ({ file_page: n + 1, original_page: orig }));
        const prompt = f4.replace('{page_map_json}', JSON.stringify(pageMap)).trimEnd();
        try {
          const r = await app.hybrid.router.run<{ cards: RawCard[]; more_possible: boolean }>('F4_booklet', { prompt, attachments: [{ mimeType: 'application/pdf', base64: part.base64, bytes: part.bytes, label: t('up.part', { n: i + 1 }) }] },
            { mode: 'ONLY_IN_CLOUD', modelIndex: ctx.modelIndex, consentGiven: true, stepDown: false });
          const cards = (r.value?.cards ?? []).map((c) => ({ ...c, page: part.map[c.page - 1] ?? c.page }));
          done.push({ i, cards, model: r.modelName });
        } catch (e) {
          const kind = (e as { kind?: string }).kind;
          if (kind === 'bad_output') done.push({ i, failed: true });
          else { await app.store.put('work', progressKey, done); throw e; }
        }
        await app.store.put('work', progressKey, done);
      }
      return { parts: done } as unknown as Json;
    },
    async prices(_job, ctx) {
      const p = ctx.payload as unknown as PricesPayload;
      const r = await app.hybrid.router.run<{ estimates: PriceEntry[] }>('F8_price', { prompt: pricePrompt(p.rows, p.country, p.currency) }, { mode: 'PREFER_IN_CLOUD', modelIndex: ctx.modelIndex, consentGiven: true, stepDown: false });
      return { estimates: r.value?.estimates ?? [], side: r.source } as unknown as Json;
    },
  };
}

export interface LeftCard { kind: string; title: string; quote: string; why: 'quote' | 'amount' | 'timing' }

/** The quote check (6g) on F4 cards, merge across parts, and the result line. */
export async function checkCards(p: BookletPayload, result: { parts: Array<{ i: number; cards?: RawCard[]; model?: string | null; failed?: true }> }, places: number, now: string) {
  const kept: Card[] = [];
  // Every rule left out is kept with its reason so S11 can show it (a valid rule is never dropped unseen).
  const left: LeftCard[] = [];
  const failedParts = result.parts.filter((x) => x.failed).length;
  const seen = new Set<string>();
  for (const part of result.parts) {
    for (const c of part.cards ?? []) {
      const q = findQuote(p.pages, c.quote);
      const amountOk = !c.amount_text || amountInQuote(c.amount_text, c.quote);
      const timingOk = !c.timing_text || norm(c.quote).includes(norm(c.timing_text));
      if (!q.found || !amountOk || !timingOk) { left.push({ kind: c.kind, title: c.title.slice(0, 80), quote: c.quote, why: !q.found ? 'quote' : !amountOk ? 'amount' : 'timing' }); continue; }
      const key = `${c.kind}|${q.page}|${norm(c.quote)}`;
      if (seen.has(key)) continue;
      seen.add(key);
      const card = blankCard(now, crypto.randomUUID(), c.kind);
      card.title = c.title.slice(0, 80);
      card.quote = c.quote;
      card.page = q.page ?? null;
      card.end_page = q.endPage && q.endPage !== q.page ? q.endPage : null;
      card.origin = 'cloud';
      card.source_id = p.source_id;
      card.source_sha256 = p.source_sha256;
      card.quote_sha256 = await sha256Hex(c.quote);
      card.amount_text = c.amount_text;
      card.timing_text = c.timing_text;
      card.model = part.model ?? null;
      if (c.amount_text) { const m = parseMoney(c.amount_text, places, 199_799_998_002_000); card.amount_minor = m.ok ? m.minor : null; }
      if (c.kind === 'deadline' && c.timing_text) {
        const td = timingDays(c.timing_text);
        card.date_mode = td.date_mode;
        card.days = td.days;
        card.counts_from = 'loss_date';
        card.deadline_task = /proof of loss/i.test(c.quote) ? 'proof_of_loss' : /inventory|list/i.test(c.title) ? 'inventory' : 'other';
      }
      kept.push(card);
    }
  }
  return { kept, dropped: left.length, left, failedParts };
}

export async function onJobFinished(job: Job) {
  const workId = await app.store.get<string>('work', `workid:${job.id}`);
  const payload = workId ? await app.store.get<Json>('work', `work/${workId}/payload.json`) : null;
  if (!payload) return;
  if (job.status === 'done' && job.kind === 'booklet') {
    const p = payload as unknown as BookletPayload;
    const places = app.state.snap.claim?.currency_places ?? 2;
    const { kept, dropped, left, failedParts } = await checkCards(p, job.result as never, places, new Date().toISOString());
    // A newer booklet's cards are never replaced by an older job's result (R25).
    const latest = await app.store.get<{ source_id: string }>('private', 'policy_source');
    if (latest && latest.source_id !== p.source_id) return;
    for (const c of kept) await app.repo.putCard(c);
    await app.store.put('private', 'booklet_result', { source_id: p.source_id, found: kept.length, dropped, left, failedParts, pages_sent: p.pages.length, at: new Date().toISOString(), ...(kept.length ? {} : { failed: true }) });
    toast(t('policy.rules_found', { n: kept.length, d: dropped }));
  }
  if (job.status === 'done' && job.kind === 'prices') {
    const p = payload as unknown as PricesPayload;
    const res = job.result as unknown as { estimates: PriceEntry[]; side: string };
    const places = app.state.snap.claim?.currency_places ?? 2;
    const c = checkF8(p.rows.map((_, n) => n + 1), res.estimates, places);
    if (c.ok) {
      let skipped = 0;
      for (const [n, row] of p.rows.entries()) {
        const item = app.state.snap.items.find((i) => i.id === row.id);
        const range = c.ranges[n + 1];
        if (!item || !range) { skipped += item ? 0 : 1; continue; }
        if (item.price_state !== 'none' || (await rowHash(item)) !== row.hash) { skipped++; continue; }
        await app.repo.updateItem(item.id, { price_state: 'estimate', est_low_minor: range.low, est_high_minor: range.high, unit_price_minor: null, price_origin: res.side === 'device' ? 'device_estimate' : 'cloud_estimate', price_checked: false });
      }
      if (skipped) toast(t('prices.changed'));
    }
  }
  if (workId) await mirror(job, workId);
  await refreshWaiting();
}

export async function rowHash(i: { name: string; category: string; price_state: string }) {
  return sha256Hex(`${i.name}|${i.category}|${i.price_state}`);
}

const STATE: Record<Job['status'], JobDoc['state']> = { waiting: 'queued', running: 'running', waiting_quota: 'waiting_quota', done: 'done', failed: 'failed', removed: 'cancelled' };
const ERR: Record<string, JobDoc['last_error']> = { offline: 'offline', rate_limited: 'http_429', server_busy: 'http_503', app_check: 'http_401', unauthenticated: 'http_401', forbidden: 'http_403', too_big: 'http_413', bad_output: 'check_failed' };

/** The small status mirror in Firestore (16.A3); the authoritative record stays local. */
export async function mirror(job: Job, workId: string) {
  const prev = app.state.snap.jobs.find((j) => j.id === workId);
  const doc: JobDoc = {
    id: workId, schema_version: 1, kind: job.kind as JobDoc['kind'], state: STATE[job.status], device_id: app.state.prefs.device_id,
    payload_ref: `work/${workId}`, payload_bytes: Math.min(job.bytes, 20_000_000), attempts: Math.min(job.attempts, 20), model_index: Math.min(job.modelIndex, 5),
    next_try_at: job.nextTryAt ? new Date(job.nextTryAt).toISOString() : null, last_error: job.lastError ? ERR[job.lastError] ?? 'unknown' : null,
    created_at: prev?.created_at ?? new Date(job.createdAt).toISOString(), updated_at: new Date().toISOString(),
  };
  if (prev && prev.state === doc.state && prev.attempts === doc.attempts && prev.next_try_at === doc.next_try_at) return;
  await app.repo.putJob(doc);
}

/** Makes a consented job. Its payload never leaves the device. */
export async function enqueue(kind: 'booklet' | 'prices', feature: 'F4_booklet' | 'F8_price', payload: BookletPayload | PricesPayload, bytes: number) {
  await app.store.put('work', `work/${payload.work_id}/payload.json`, payload);
  const job = await app.hybrid.queue.enqueue(kind, feature, payload as unknown as Json, { private: true, bytes });
  await app.store.put('work', `workid:${job.id}`, payload.work_id);
  await app.store.put('work', `work/${payload.work_id}/payload.json`, payload);
  await mirror(job, payload.work_id);
  app.hybrid.queue.tick();
  await refreshWaiting();
  return job;
}
