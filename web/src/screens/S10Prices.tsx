// S10 Prices: every row without a checked price, a price box each, and "Suggest prices" (F8).
import { useEffect, useRef, useState } from 'preact/hooks';
import { msBucket, capCount } from '@kit';
import { t, Button, Empty, Reading, SourceChip } from '../ui/parts';
import { TwoBoxes } from '../ui/art';
import { WaitCard } from '../ui/modelCard';
import { app, useApp, guarded, savePrefs, askUp, saveConsent, cloudOpen } from '../app/core';
import { go } from '../app/route';
import { money, parseAmount } from '../app/format';
import { suggestPrices, pricePrompt } from '../ai/features';
import { enqueue, rowHash } from '../ai/jobs';
import type { Item } from '../data/repo';
import { logWhy } from '../app/events';

function PriceRow({ item }: { item: Item }) {
  const [text, setText] = useState('');
  const [err, setErr] = useState<string | null>(null);
  const save = async () => {
    if (!text.trim()) return;
    const p = parseAmount(text);
    if (!p.ok) { setErr(p.reason === 'cap' ? t('item.price_cap') : t('item.price_error')); return; }
    setErr(null);
    await guarded(() => app.repo.updateItem(item.id, { price_state: 'confirmed', unit_price_minor: p.minor, price_origin: 'typed', price_checked: true, est_low_minor: null, est_high_minor: null }));
  };
  return (
    <div role="listitem" class="card" data-price-row={item.name}>
      <div class="row-line">
        <button class="plainbtn grow" onClick={() => go(`item/${item.id}`)}><strong>{item.name}</strong>{item.qty > 1 && <span class="mono"> x{item.qty}</span>}</button>
        {item.price_state === 'estimate' && <SourceChip source={item.price_origin === 'cloud_estimate' ? 'cloud' : 'device'} />}
      </div>
      {item.price_state === 'estimate' && <span class="small">{money(item.est_low_minor)} to {money(item.est_high_minor)}. {t('prices.estimate')}</span>}
      {item.price_state === 'confirmed' && !item.price_checked && <span class="small">{t('item.accepted')}: {money(item.unit_price_minor)}</span>}
      <div class="row-line">
        <input class="input mono grow" inputMode="decimal" aria-label={`${t('item.price')}: ${item.name}`} value={text} aria-invalid={err ? 'true' : 'false'}
          onInput={(e) => setText(e.currentTarget.value)} onBlur={save} onKeyDown={(e) => { if (e.key === 'Enter') save(); }} />
        <Button disabled={!text.trim()} onClick={save}>{t('common.save')}</Button>
      </div>
      {err && <span class="err" role="alert">{err}</span>}
    </div>
  );
}

export function Prices({ roomId }: { roomId: string | null }) {
  const s = useApp();
  const rows = s.snap.items.filter((i) => i.confirmed && (roomId ? i.room_id === roomId : true) && (i.price_state !== 'confirmed' || !i.price_checked));
  const open = rows.filter((i) => i.price_state === 'none');
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<'error' | 'wait' | 'queued' | null>(null);
  const [next, setNext] = useState<number | undefined>();
  const stop = useRef<AbortController | null>(null);
  const helpShown = (s.prefs.shown_prompts['help:prices'] ?? []).length > 0;
  useEffect(() => { if (!helpShown) savePrefs({ shown_prompts: { ...s.prefs.shown_prompts, 'help:prices': ['1'] } }); }, []);
  const claim = s.snap.claim!;
  const noDevice = s.gate.kind !== 'available';
  const later = !s.online && noDevice;

  const suggest = async () => {
    setBusy(true); setMsg(null);
    stop.current = new AbortController();
    app.telemetry.log('price_start');
    const t0 = Date.now();
    const out = await suggestPrices(open.slice(0, 100), claim.country, claim.currency, claim.currency_places, stop.current.signal);
    for (const [id, r] of out.ranges) {
      const item = app.state.snap.items.find((i) => i.id === id);
      if (!item || item.price_state !== 'none') continue;
      await guarded(() => app.repo.updateItem(id, { price_state: 'estimate', est_low_minor: r.low, est_high_minor: r.high, unit_price_minor: null, price_origin: r.side === 'cloud' ? 'cloud_estimate' : 'device_estimate', price_checked: false }));
    }
    setBusy(false);
    logWhy('f8', (out as { why?: string }).why);
    app.telemetry.log('price_end', { source: out.ranges.size ? ([...out.ranges.values()][0]!.side === 'cloud' ? 'cloud' : 'device') : 'none', rows: capCount(open.length), kept: capCount(out.ranges.size), ms: msBucket(Date.now() - t0) });
    if (out.why === 'quota') { setMsg('wait'); setNext(out.nextTry); }
    else if (out.ranges.size === 0) setMsg('error');
  };

  const sendLater = async () => {
    const batch = open.slice(0, 20);
    const payloadRows = await Promise.all(batch.map(async (i) => ({ id: i.id, name: i.name, category: i.category, hash: await rowHash(i) })));
    const prompt = pricePrompt(payloadRows, claim.country, claim.currency);
    const d = await askUp(app.hybrid.router.describe('F8_price', { prompt }));
    if (d !== 'send') return;
    await saveConsent({ text_features: [...new Set([...app.state.consent.text_features, 'F8_price' as const])] });
    if (!cloudOpen()) return;
    await enqueue('prices', 'F8_price', { work_id: crypto.randomUUID(), rows: payloadRows, country: claim.country, currency: claim.currency }, new TextEncoder().encode(prompt).length);
    setMsg('queued');
  };

  return (
    <section data-screen="S10" class="stack">
      <Button small class="backbtn" onClick={() => go(roomId ? `room/${roomId}` : 'list')}>{t('common.back')}</Button>
      <h1 class="title">{t('prices.title')}</h1>
      {!helpShown && <p class="small">{t('prices.help')}</p>}
      {rows.length === 0 ? <Empty art={<TwoBoxes />} line={t('prices.empty')} /> : (
        <>
          {open.length > 0 && (busy ? <Reading onStop={() => stop.current?.abort()} /> : later
            ? <Button kind="main" wide onClick={sendLater}>{t('prices.when_connected')}</Button>
            : <Button kind="main" wide onClick={suggest}>{t('prices.suggest')}</Button>)}
          {msg === 'wait' && <WaitCard next={next} />}
          {msg === 'queued' && <WaitCard />}
          {msg === 'error' && <p class="err" role="alert">{t('prices.error')}</p>}
          <div class="list" role="list">{rows.map((i) => <PriceRow key={i.id} item={i} />)}</div>
        </>
      )}
    </section>
  );
}
