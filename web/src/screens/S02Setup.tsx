// S2 Claim setup: date of loss, cause, money, home. Makes the claim and six rooms, then signs in quietly.
import { useState } from 'preact/hooks';
import { t, Button, Field, Seg } from '../ui/parts';
import labels from '@shared/tables/labels.json';
import currencies from '@shared/tables/currencies.json';
import { app, useApp, kickSync, guarded } from '../app/core';
import { act } from '../app/act';
import { go } from '../app/route';
import { todayIso } from '../app/format';
import { formatMoney } from '@shared/logic/money';
import { ClaimExistsError, type Cause, type HomeKind } from '../data/repo';

const REGION_CURRENCY: Record<string, string> = { CA: 'CAD', US: 'USD', JM: 'JMD', GB: 'GBP', AU: 'AUD', BB: 'BBD', BS: 'BSD', TT: 'TTD', MX: 'MXN', IE: 'EUR', FR: 'EUR', DE: 'EUR', ES: 'EUR', IT: 'EUR', NL: 'EUR', AG: 'XCD', DM: 'XCD', GD: 'XCD', KN: 'XCD', LC: 'XCD', VC: 'XCD' };
export function localeCurrency(lang = navigator.language): string {
  const region = (lang.split('-')[1] ?? '').toUpperCase();
  return REGION_CURRENCY[region] ?? 'USD';
}

export function Setup() {
  const s = useApp();
  const [date, setDate] = useState(todayIso());
  const [cause, setCause] = useState<Cause>('hurricane');
  const [cur, setCur] = useState(localeCurrency());
  const [other, setOther] = useState('');
  const [places, setPlaces] = useState(2);
  const [home, setHome] = useState<HomeKind>('house');
  const [busy, setBusy] = useState(false);
  const dateErr = !date || date > todayIso() ? t('setup.date_error') : null;
  const code = cur === 'other' ? other.trim().toUpperCase() : cur;
  const codeErr = cur === 'other' && !/^[A-Z]{3}$/.test(code) ? t('setup.other_code_error') : null;
  const plc = cur === 'other' ? places : (currencies.places as Record<string, number>)[cur] ?? 2;
  let example = '';
  try { example = /^[A-Z]{3}$/.test(code) ? formatMoney(1234 * 10 ** plc + (plc ? 5 * 10 ** (plc - 1) : 0), code, plc) : ''; } catch { example = ''; }

  const start = async () => {
    if (dateErr || codeErr || busy) return;
    setBusy(true);
    const made = await act('claim_create', {}, async () => {
      try {
        return await app.repo.createClaim({ loss_date: date, cause, currency: code, currency_places: plc, home_kind: home });
      } catch (e) {
        if (e instanceof ClaimExistsError) return 'exists' as const;
        throw e;
      }
    }, (r) => (r === 'exists' ? 'blocked' : 'success'));
    setBusy(false);
    // A claim is already saved: show it, never a second one (the shell then keeps Setup closed).
    if (made === 'exists') { await app.repo.load(); go('list', true); return; }
    if (!made) return;
    app.telemetry.log('claim_create', { cause, home_kind: home });
    go('list', true);
    kickSync();
  };

  return (
    <section data-screen="S2" class="stack">
      <h1 class="title">{t('setup.title')}</h1>
      <Field id="loss" label={t('setup.date')} error={dateErr}>
        <input id="loss" class="input" type="date" max={todayIso()} value={date} aria-invalid={dateErr ? 'true' : 'false'} onInput={(e) => setDate(e.currentTarget.value)} />
      </Field>
      <Field id="cause" label={t('setup.cause')}>
        <select id="cause" class="input" value={cause} onChange={(e) => setCause(e.currentTarget.value as Cause)}>
          {Object.entries(labels.cause).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
      </Field>
      <Field id="cur" label={t('setup.money')} hint={example ? t('setup.example', { amount: example }) : undefined}>
        <select id="cur" class="input" value={cur} onChange={(e) => setCur(e.currentTarget.value)}>
          {currencies.listed.map((c) => <option key={c} value={c}>{c}</option>)}
          <option value="other">{labels.cause.other}</option>
        </select>
      </Field>
      {cur === 'other' && (
        <div class="two">
          <Field id="code" label={t('setup.other_code')} error={codeErr}>
            <input id="code" class="input" maxLength={3} autoCapitalize="characters" value={other} aria-invalid={codeErr ? 'true' : 'false'} onInput={(e) => setOther(e.currentTarget.value)} />
          </Field>
          <Field id="places" label={t('setup.places')}>
            <select id="places" class="input" value={places} onChange={(e) => setPlaces(Number(e.currentTarget.value))}>
              {[0, 1, 2, 3].map((n) => <option key={n} value={n}>{n}</option>)}
            </select>
          </Field>
        </div>
      )}
      <div class="field">
        <span class="label">{t('setup.home')}</span>
        <Seg label={t('setup.home')} options={Object.entries(labels.home_kind) as Array<[HomeKind, string]>} value={home} onChange={setHome} />
      </div>
      {s.consent.sync_on && <p class="small">{t('setup.sync_line')}</p>}
      <Button kind="main" wide onClick={start} disabled={!!dateErr || !!codeErr || busy}>{t('setup.start')}</Button>
    </section>
  );
}
