// S14 Rule card: the exact words, the amount or date rule, what it applies to. "Use this rule" only after every check.
// "card/new?kind=sub_limit|deadline" makes a typed card with no quote.
import { useState } from 'preact/hooks';
import labels from '@shared/tables/labels.json';
import { CLAIM_MAX } from '@shared/logic/money';
import { t, Button, Field, Seg, SourceChip } from '../ui/parts';
import { app, useApp, guarded } from '../app/core';
import { act } from '../app/act';
import { go } from '../app/route';
import { parseAmount, plain } from '../app/format';
import { blankCard, type Card } from '../data/repo';
import { useBlock, storedCard } from '../logic/ruleCard';

export function CardScreen({ id, kind }: { id: string; kind: string | null }) {
  const s = useApp();
  const isNew = id === 'new';
  const saved = isNew ? null : s.snap.cards.find((c) => c.id === id) ?? null;
  const [c, setC] = useState<Card>(() => saved ?? { ...blankCard(new Date().toISOString(), crypto.randomUUID(), (kind as Card['kind']) ?? 'sub_limit'), scope: 'whole_claim', origin: 'typed', date_mode: kind === 'deadline' ? 'calendar_days' : null, counts_from: kind === 'deadline' ? 'loss_date' : null, deadline_task: kind === 'deadline' ? 'proof_of_loss' : null });
  const [amountText, setAmountText] = useState(plain(c.amount_minor));
  const [daysText, setDaysText] = useState(c.days == null ? '' : String(c.days));
  const [readQuote, setReadQuote] = useState(!c.quote);
  const [tick, setTick] = useState(false);
  if (!isNew && !saved) { go('policy', true); return null; }
  const set = (p: Partial<Card>) => setC((x) => ({ ...x, ...p, edited: x.origin === 'cloud' ? true : x.edited }));
  const isLimit = c.kind === 'sub_limit';
  const isDate = c.kind === 'deadline';
  const amount = amountText.trim() ? parseAmount(amountText, CLAIM_MAX) : null;
  const amountErr = isLimit && (!amount || !amount.ok) ? t('item.price_error') : null;
  const days = Number(daysText);
  const daysErr = isDate && c.date_mode === 'calendar_days' && (!/^\d+$/.test(daysText) || days < 1 || days > 3650) ? t('item.qty_error') : null;
  const exactErr = isDate && c.date_mode === 'exact_date' && !c.exact_due_date ? t('setup.date_error') : null;
  const scopeErr = isLimit && c.scope === 'selected_items' && c.item_ids.length === 0 ? t('card.select') : null;
  const titleErr = !c.title.trim() ? t('item.name_error') : null;
  const block = useBlock(c, { readQuote, tick });
  const ready = !block && !amountErr && !daysErr && !exactErr && !scopeErr && !titleErr;
  const items = s.snap.items.filter((i) => i.confirmed);

  const store = async (inUse: boolean) => {
    const card = storedCard(c, { inUse, amountMinor: isLimit && amount?.ok ? amount.minor : null, days: isDate && c.date_mode === 'calendar_days' ? days : null });
    if (saved) {
      await act('rule_change', { action: inUse ? 'activate' : 'deactivate', kind: c.kind }, () => app.repo.putCard({ ...card, revision: saved.revision + 1, updated_at: new Date().toISOString() }));
    } else await act('rule_change', { action: inUse ? 'activate' : 'deactivate', kind: c.kind }, () => app.repo.putCard(card));
    app.telemetry.log(inUse ? 'rule_use' : 'rule_not_mine', { kind: c.kind });
    if (isLimit && inUse) app.telemetry.log('limit_scope_start', { scope: c.scope === 'whole_claim' ? 'whole_claim' : 'selected_items' });
    if (isLimit && inUse) app.telemetry.log('limit_scope_end', { scope: c.scope === 'whole_claim' ? 'whole_claim' : 'selected_items', ok: '1' });
    go('policy');
  };

  return (
    <section data-screen="S14" class="stack">
      <Button small class="backbtn" onClick={() => go('policy')}>{t('common.back')}</Button>
      <Field id="ctitle" label={t('card.title_field')} error={titleErr}>
        <input id="ctitle" class="input" maxLength={80} value={c.title} onInput={(e) => set({ title: e.currentTarget.value })} />
      </Field>
      {c.quote && (
        <div class="stack" data-quote>
          <div class="row-line wrap"><span class="small">{c.end_page ? t('card.pages', { a: c.page ?? '', b: c.end_page }) : t('card.page', { n: c.page ?? '' })}</span><SourceChip source="cloud" /></div>
          <blockquote class="quote">{c.quote}</blockquote>
          <span class="small">{t('card.found')}</span>
          <label class="check"><input type="checkbox" checked={readQuote} onChange={(e) => setReadQuote(e.currentTarget.checked)} /> {t('card.read_quote')}</label>
        </div>
      )}
      {c.origin === 'typed' && <span class="small">{t('policy.typed')}</span>}
      {c.edited && <span class="small">{t('card.edited')}</span>}
      {isLimit && (
        <>
          {c.amount_text && <span class="small mono">{c.amount_text}</span>}
          <Field id="camt" label={t('card.amount')} error={amountText ? amountErr : null}>
            <input id="camt" class="input mono" inputMode="decimal" value={amountText} onInput={(e) => { setAmountText(e.currentTarget.value); set({}); }} />
          </Field>
          <div class="field"><span class="label">{t('card.applies')}</span>
            <Seg label={t('card.applies')} options={[['whole_claim', t('card.whole')], ['selected_items', t('card.select')]]} value={c.scope === 'quote_only' ? null : c.scope} onChange={(v) => set({ scope: v as Card['scope'] })} />
          </div>
          {c.scope === 'selected_items' && (
            <div class="stack" data-select-items>
              <div class="pills">{Object.entries(labels.category).filter(([k]) => items.some((i) => i.category === k)).map(([k, v]) => (
                <button key={k} class="pill" onClick={() => set({ item_ids: [...new Set([...c.item_ids, ...items.filter((i) => i.category === k).map((i) => i.id)])].slice(0, 500) })}>{v}</button>
              ))}</div>
              <div class="list">{items.map((i) => (
                <label key={i.id} class="check rowlink"><input type="checkbox" checked={c.item_ids.includes(i.id)} onChange={(e) => set({ item_ids: e.currentTarget.checked ? [...c.item_ids, i.id] : c.item_ids.filter((x) => x !== i.id) })} /> {i.name}</label>
              ))}</div>
            </div>
          )}
        </>
      )}
      {isDate && (
        <>
          {c.timing_text && <span class="small">{c.timing_text}</span>}
          <Field id="ctask" label={t('card.due_what')}>
            <select id="ctask" class="input" value={c.deadline_task ?? 'other'} onChange={(e) => set({ deadline_task: e.currentTarget.value as Card['deadline_task'] })}>
              <option value="proof_of_loss">{t('card.task_proof_of_loss')}</option><option value="inventory">{t('card.task_inventory')}</option><option value="repair">{t('card.task_repair')}</option><option value="other">{t('card.task_other')}</option>
            </select>
          </Field>
          <div class="field"><span class="label">{t('card.how')}</span>
            <Seg label={t('card.how')} options={[['calendar_days', t('card.calendar')], ['exact_date', t('card.exact')], ['quote_only', t('card.words')]]} value={c.date_mode} onChange={(v) => set({ date_mode: v as Card['date_mode'] })} />
          </div>
          {c.date_mode === 'calendar_days' && (
            <div class="two">
              <Field id="cdays" label={t('card.days')} error={daysText ? daysErr : null}>
                <input id="cdays" class="input mono" inputMode="numeric" value={daysText} onInput={(e) => { setDaysText(e.currentTarget.value); set({}); }} />
              </Field>
              <Field id="cfrom" label={t('card.from')}>
                <select id="cfrom" class="input" value={c.counts_from ?? 'loss_date'} onChange={(e) => set({ counts_from: e.currentTarget.value as Card['counts_from'] })}>
                  <option value="loss_date">{t('setup.date')}</option><option value="insurer_request">{t('card.from_insurer_request')}</option><option value="payment">{t('card.from_payment')}</option><option value="other">{t('card.from_other')}</option>
                </select>
              </Field>
              {c.counts_from !== 'loss_date' && <Field id="cstart" label={t('page.start')}><input id="cstart" class="input" type="date" value={c.start_date ?? ''} onInput={(e) => set({ start_date: e.currentTarget.value || null })} /></Field>}
            </div>
          )}
          {c.date_mode === 'exact_date' && <Field id="cexact" label={t('card.exact')} error={exactErr}><input id="cexact" class="input" type="date" value={c.exact_due_date ?? ''} onInput={(e) => set({ exact_due_date: e.currentTarget.value || null })} /></Field>}
        </>
      )}
      <label class="check"><input type="checkbox" checked={tick} onChange={(e) => setTick(e.currentTarget.checked)} data-tick /> {t('card.tick')}</label>
      {isDate && c.date_mode === 'quote_only' && <p class="small" data-why="no_math">{t('card.no_math')}</p>}
      {block === 'limit' && <p class="small" data-why="limit">{t('card.why_limit')}</p>}
      {block === 'date' && c.date_mode !== 'quote_only' && <p class="small" data-why="date">{t('card.why_date')}</p>}
      <div class="row-btns">
        <Button kind="main" disabled={!ready} onClick={() => store(true)}>{t('card.use')}</Button>
        {!isNew && <Button onClick={() => store(false)}>{t('card.not_mine')}</Button>}
      </div>
    </section>
  );
}
