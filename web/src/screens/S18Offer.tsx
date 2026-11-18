// S18 Offer check: what the insurer paid per row, the cut, the flags of 6h with the rows they compared.
import { useEffect, useState } from 'preact/hooks';
import { offerSummary } from '@shared/logic/offerCheck';
import { LINE_MAX } from '@shared/logic/money';
import { t, Button } from '../ui/parts';
import { app, useApp, guarded } from '../app/core';
import { go } from '../app/route';
import { money, parseAmount, plain } from '../app/format';
import type { Item } from '../data/repo';

function PaidRow({ item, cut }: { item: Item; cut?: { pct: string; cut: number } }) {
  const [text, setText] = useState(plain(item.insurer_paid_minor));
  const [err, setErr] = useState(false);
  const save = async () => {
    if (!text.trim()) { if (item.insurer_paid_minor != null) await guarded(() => app.repo.updateItem(item.id, { insurer_paid_minor: null })); return; }
    const p = parseAmount(text, LINE_MAX);
    setErr(!p.ok);
    if (p.ok && p.minor !== item.insurer_paid_minor) await guarded(() => app.repo.updateItem(item.id, { insurer_paid_minor: p.minor }));
  };
  return (
    <div role="listitem" class="card" data-offer-row={item.name}>
      <div class="row-line"><strong class="grow">{item.name}</strong><span class="mono">{money(item.qty * (item.unit_price_minor ?? 0))}</span></div>
      <label class="small" for={`paid-${item.id}`}>{t('offer.paid_row')}</label>
      <input id={`paid-${item.id}`} class="input mono" inputMode="decimal" value={text} aria-invalid={err ? 'true' : 'false'} onInput={(e) => setText(e.currentTarget.value)} onBlur={save} onKeyDown={(e) => { if (e.key === 'Enter') save(); }} />
      {cut && cut.cut > 0 && <span data-cut>{t('offer.less', { pct: cut.pct })}. {t('offer.diff', { amount: money(cut.cut) })}</span>}
    </div>
  );
}

export function Offer() {
  const s = useApp();
  const rows = s.snap.items.filter((i) => i.confirmed && i.price_state === 'confirmed' && i.unit_price_minor != null);
  const sum = offerSummary(s.snap.items);
  const byId = new Map(sum.rows.map((r) => [r.id, r]));
  const name = (id: string) => s.snap.items.find((i) => i.id === id)?.name ?? '';
  useEffect(() => {
    app.telemetry.log('offer_check_start', { rows_with_paid: Math.min(sum.rows.length, 999), flat_flag: sum.flat ? '1' : '0' });
    return () => { app.telemetry.log('offer_check_end', { rows_with_paid: Math.min(sum.rows.length, 999), flat_flag: sum.flat ? '1' : '0' }); };
  }, []);
  return (
    <section data-screen="S18" class="stack">
      <Button small class="backbtn" onClick={() => go('send')}>{t('common.back')}</Button>
      <h1 class="title">{t('offer.title')}</h1>
      {sum.rows.length === 0 && <p>{t('offer.empty')}</p>}
      {sum.rows.length > 0 && (
        <div class="card raised" data-offer-summary>
          <strong class="mono">{t('offer.held_back', { amount: money(sum.heldBack) })}</strong>
          {sum.flat && <div><strong>{t('offer.flat')}</strong><br /><span class="small">{sum.flatRows.map(name).join(', ')}</span></div>}
          {sum.notCut.length > 0 && <div><strong>{t('offer.not_cut', { n: sum.notCut.length })}</strong><br /><span class="small">{sum.notCut.map(name).join(', ')}</span></div>}
          <button class="linkline small" onClick={() => go('about')}>{t('about.sources')}</button>
        </div>
      )}
      <div class="list" role="list">{rows.map((i) => { const r = byId.get(i.id); return <PaidRow key={i.id} item={i} cut={r ? { pct: `${r.cutPctText}%`, cut: r.cut } : undefined} />; })}</div>
      <p class="small" data-foot>{t('offer.foot')}</p>
    </section>
  );
}
