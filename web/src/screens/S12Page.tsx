// S12 Your page: personal facts on the device only. "Read from a photo" runs F5 device only; every filled value is
// marked "check me" until edited or "Looks right" is tapped. Save needs every mark cleared.
import { ScreenHead } from '../ui/frame';
import { useRef, useState } from 'preact/hooks';
import { msBucket } from '@kit';
import { t, Button, Field, Reading, Sheet } from '../ui/parts';
import { app, useApp, savePersonal, type PersonalPage } from '../app/core';
import { go } from '../app/route';
import { parseAmount, plain } from '../app/format';
import { jpegCopy, blobBase64 } from '../data/photos';
import { readPage } from '../ai/features';
import { CLAIM_MAX } from '@shared/logic/money';
import { ModelMissing, useImageModelGate } from '../ui/modelCard';

type Key = 'insured_name' | 'address' | 'policy_number' | 'claim_number' | 'contents_limit' | 'deductible' | 'period_start' | 'period_end';
const LABEL: Record<Key, string> = { insured_name: 'page.name', address: 'page.address', policy_number: 'page.policy_number', claim_number: 'page.claim_number', contents_limit: 'page.contents_limit', deductible: 'page.deductible', period_start: 'page.start', period_end: 'page.end' };

export function PageScreen() {
  const s = useApp();
  const model = useImageModelGate();
  const p = s.personal;
  const init = (): Record<Key, string> => ({
    insured_name: p?.insured_name ?? '', address: p?.address ?? '', policy_number: p?.policy_number ?? '', claim_number: p?.claim_number ?? '',
    contents_limit: plain(p?.contents_limit_minor ?? null), deductible: plain(p?.deductible_minor ?? null), period_start: p?.period_start ?? '', period_end: p?.period_end ?? '',
  });
  const [f, setF] = useState(init);
  const [marks, setMarks] = useState<Set<Key>>(new Set());
  const [form, setForm] = useState(!!p);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);
  const nameRef = useRef<HTMLInputElement>(null);
  const device = model.gate.kind === 'available';

  const edit = (k: Key, v: string) => { setF((x) => ({ ...x, [k]: v })); setMarks((m) => { const n = new Set(m); n.delete(k); return n; }); setDirty(true); };
  const money = (k: 'contents_limit' | 'deductible') => (f[k].trim() ? parseAmount(f[k], CLAIM_MAX) : null);
  const moneyErr = (k: 'contents_limit' | 'deductible') => { const r = money(k); return r && !r.ok ? t('item.price_error') : null; };
  const dateErr = f.period_start && f.period_end && f.period_start >= f.period_end ? t('setup.date_error') : null;
  const blocked = marks.size > 0 ? t('page.marks_left') : moneyErr('contents_limit') ?? moneyErr('deductible') ?? dateErr;

  const read = async (file: File) => {
    if (busy) return;
    setBusy(true); setErr(null);
    if ((await model.check()).kind !== 'available') { setBusy(false); setForm(true); return; }
    app.telemetry.log('page_read_start');
    const t0 = Date.now();
    const copy = await jpegCopy(file, 1024, 0.8);
    let unavailable = false;
    const out = await readPage(await blobBase64(copy.blob), copy.blob.size, s.snap.claim?.currency_places ?? 2, (gate) => {
      unavailable = true;
      model.update(gate);
    });
    setBusy(false);
    app.telemetry.log('page_read_end', { ms: msBucket(Date.now() - t0), ok: out ? '1' : '0' });
    setForm(true);
    if (!out) { if (!unavailable && app.state.gate.kind === 'available') setErr(t('page.error')); return; }
    const filled: Record<string, string> = {
      insured_name: out.form.insured_name, address: out.form.address, policy_number: out.form.policy_number,
      contents_limit: plain(out.form.contents_limit_minor), deductible: plain(out.form.deductible_minor), period_start: out.form.period_start ?? '', period_end: out.form.period_end ?? '',
    };
    const m = new Set<Key>();
    for (const k of out.marks) m.add((k === 'contents_limit_minor' ? 'contents_limit' : k === 'deductible_minor' ? 'deductible' : k) as Key);
    setF((x) => ({ ...x, ...Object.fromEntries([...m].map((k) => [k, filled[k]])) }));
    setMarks(m);
    setDirty(true);
  };

  const save = async () => {
    if (blocked) return false;
    const cl = money('contents_limit');
    const dd = money('deductible');
    const page: PersonalPage = {
      schema_version: 1, insured_name: f.insured_name.trim(), address: f.address.trim(), policy_number: f.policy_number.trim(), claim_number: f.claim_number.trim(),
      contents_limit_minor: cl?.ok ? cl.minor : null, deductible_minor: dd?.ok ? dd.minor : null, period_start: f.period_start || null, period_end: f.period_end || null, updated_at: new Date().toISOString(),
    };
    await savePersonal(page);
    setDirty(false);
    return true;
  };

  return (
    <section data-screen="S12" class="stack">
      <ScreenHead title={t('page.title')} back={() => (dirty ? setLeaving(true) : go('policy'))} />
      <p class="card raised small" data-never>&#128274; {t('page.never')}</p>
      <input ref={fileRef} type="file" accept="image/jpeg,image/png" capture="environment" class="sr-only" tabIndex={-1} aria-hidden="true" onChange={(e) => { const x = e.currentTarget.files?.[0]; if (x) read(x); }} />
      <div class="row-btns">
        {device && <Button disabled={busy} kind={form ? 'second' : 'main'} onClick={() => fileRef.current?.click()}>{t('page.read_photo')}</Button>}
        {device && !form && <Button onClick={() => setForm(true)}>{t('page.type_it')}</Button>}
      </div>
      <ModelMissing gate={model.gate} onType={() => { if (form) nameRef.current?.focus(); else setForm(true); }} />
      {busy && <Reading />}
      {err && device && <p class="err" role="alert">{err}</p>}
      {form && !busy && (
        <div class="stack">
          {(Object.keys(LABEL) as Key[]).map((k) => (
            <Field key={k} id={`p-${k}`} label={t(LABEL[k])} error={k === 'contents_limit' || k === 'deductible' ? moneyErr(k) : k === 'period_end' ? dateErr : null}>
              <div class="row-line">
                {k === 'address' ? <textarea id={`p-${k}`} class="input grow" maxLength={200} value={f[k]} onInput={(e) => edit(k, e.currentTarget.value)} />
                  : <input ref={k === 'insured_name' ? nameRef : undefined} id={`p-${k}`} class={`input grow ${k.includes('limit') || k === 'deductible' ? 'mono' : ''}`} type={(k.startsWith('period') ? 'date' : 'text') as 'text'} inputMode={k === 'contents_limit' || k === 'deductible' ? 'decimal' : undefined} maxLength={120} value={f[k]} onInput={(e) => edit(k, e.currentTarget.value)} />}
                {marks.has(k) && <span class="chip wait" data-mark={k}>{t('page.check_me')}</span>}
              </div>
            </Field>
          ))}
          {marks.size > 0 && <Button onClick={() => setMarks(new Set())}>{t('page.looks_right')}</Button>}
          {blocked && dirty && <p class="err" role="alert">{blocked}</p>}
          <Button kind="main" wide disabled={!!blocked} onClick={async () => { if (await save()) go('policy'); }}>{t('common.save')}</Button>
        </div>
      )}
      {leaving && (
        <Sheet title={t('item.unsaved')} onClose={() => setLeaving(false)}>
          <div class="row-btns">
            <Button kind="main" disabled={!!blocked} onClick={async () => { if (await save()) go('policy'); }}>{t('common.save')}</Button>
            <Button onClick={() => go('policy')}>{t('common.discard')}</Button>
            <Button onClick={() => setLeaving(false)}>{t('common.keep_editing')}</Button>
          </div>
        </Sheet>
      )}
    </section>
  );
}
