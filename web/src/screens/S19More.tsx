// S19 More: model, cloud help, sync, ledger, claim details, account, save a copy, walkthrough, delete, about.
import { ScreenHead } from '../ui/frame';
import { Fragment } from 'preact';
import { useEffect, useRef, useState } from 'preact/hooks';
import labels from '@shared/tables/labels.json';
import { t, Button, Sheet, Field, WholeWords } from '../ui/parts';
import { app, useApp, saveConsent, closedReason, kickSync, guarded, toast } from '../app/core';
import { act } from '../app/act';
import { go } from '../app/route';
import { dateText, savedText, todayIso } from '../app/format';
import { proofDue } from '../app/derive';
import { linkGoogle, useAccountList, signOut, pendingCount, deleteData, archiveCount, resumeDeletion, loadWalkthrough, linkLineKey, type LinkResult } from '../app/account';
import { exportCopy } from '../app/copy';
import { offlineWords, applyUpdate } from '../app/offline';
import { restoreFromFile, olderLists, openOlderList, type OlderList } from '../app/lists';
import type { Cause, HomeKind } from '../data/repo';

const REASON: Record<string, string> = {
  country: 'more.cloud_reason_country', country_missing: 'more.cloud_reason_none', age: 'more.cloud_reason_age', fetch: 'more.cloud_reason_fetch',
  release_off: 'more.cloud_reason_off', allowed_list: 'more.cloud_reason_country', off: '', owner: '',
};

function ClaimSheet({ onClose }: { onClose: () => void }) {
  const s = useApp();
  const c = s.snap.claim!;
  const [date, setDate] = useState(c.loss_date);
  const [cause, setCause] = useState<Cause>(c.cause);
  const [home, setHome] = useState<HomeKind>(c.home_kind);
  const [confirm, setConfirm] = useState(false);
  const before = proofDue(s);
  const after = date !== c.loss_date ? proofDue({ ...s, snap: { ...s.snap, claim: { ...c, loss_date: date } } }) : null;
  const err = !date || date > todayIso() ? t('setup.date_error') : null;
  const save = async () => { await act('claim_edit', {}, () => app.repo.updateClaim({ loss_date: date, cause, home_kind: home })); onClose(); };
  return (
    <Sheet title={t('more.claim')} onClose={onClose}>
      <Field id="m-loss" label={t('setup.date')} error={err}><input id="m-loss" class="input" type="date" max={todayIso()} value={date} onInput={(e) => { setDate(e.currentTarget.value); setConfirm(false); }} /></Field>
      <Field id="m-cause" label={t('setup.cause')}><select id="m-cause" class="input" value={cause} onChange={(e) => setCause(e.currentTarget.value as Cause)}>{Object.entries(labels.cause).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></Field>
      <Field id="m-home" label={t('setup.home')}><select id="m-home" class="input" value={home} onChange={(e) => setHome(e.currentTarget.value as HomeKind)}>{Object.entries(labels.home_kind).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></Field>
      {before && after && before.due !== after.due && !confirm ? (
        <div class="card"><span>{t('more.loss_change', { a: dateText(before.due), b: dateText(after.due) })}</span><Button kind="main" onClick={() => setConfirm(true)}>{t('more.confirm')}</Button></div>
      ) : <Button kind="main" wide disabled={!!err} onClick={save}>{t('common.save')}</Button>}
    </Sheet>
  );
}

/** One side of the choice: its item count and, when there is one, the day it was last saved. */
function sideText(n: number, saved: string | null): string {
  return saved ? t('more.collision_row', { n, date: savedText(saved) }) : t('more.collision_row_new', { n });
}

function AccountSheet({ onClose }: { onClose: () => void }) {
  const s = useApp();
  const [pending, setPending] = useState(0);
  const [link, setLink] = useState<LinkResult | null>(null);
  const [busy, setBusy] = useState(false);
  const [outAsk, setOutAsk] = useState(false);
  useEffect(() => { pendingCount().then(setPending); }, []);
  const word = s.account === 'google' ? t('more.google') : s.account === 'anonymous' ? t('more.anonymous') : t('more.not_signed');
  return (
    <Sheet title={t('more.account')} onClose={onClose}>
      <p data-account={s.account}>{word}</p>
      <p class="small">{s.consent.sync_on ? (s.waiting ? t('chip.waiting', { n: s.waiting }) : t('chip.synced')) : t('chip.saved_here')}</p>
      {s.account !== 'google' && <Button disabled={busy || !s.online} onClick={async () => { setBusy(true); setLink(await linkGoogle()); setBusy(false); }}>{t('more.link_google')}</Button>}
      {link?.kind === 'collision' && (
        <div class="card" data-collision>
          <span>{t('more.collision')}</span>
          <p data-side="device"><b>{t('more.this_device')}</b><br />{sideText(s.snap.items.length, s.snap.claim?.updated_at ?? null)}</p>
          <p data-side="account"><b>{t('more.your_account')}</b><br />{sideText(link.theirs.items, link.theirs.saved)}</p>
          {/* Each choice says what it does to this device's list (20 Nov: a tap swapped the list without that being clear). */}
          <Button wide onClick={async () => { await useAccountList(link.credential); setLink(null); onClose(); }}>{t('more.use_account')}</Button>
          <p class="small">{t('more.use_account_note')}</p>
          <Button kind="main" wide onClick={() => { setLink(null); app.telemetry.log('link_end', { provider: 'google', ok: '0', choice: 'this' }); }}>{t('more.keep_this')}</Button>
          <p class="small">{t('more.keep_this_note')}</p>
        </div>
      )}
      {linkLineKey(link) && <p class={link?.kind === 'failed' || link?.kind === 'blocked' ? 'err' : 'small'} role="alert" data-link-line={link?.kind}>{t(linkLineKey(link)!)}</p>}
      {s.account !== 'none' && (!outAsk ? <Button kind="danger" onClick={() => setOutAsk(true)}>{t('more.sign_out')}</Button> : (
        <div class="card">
          {pending > 0 && <span>{t('more.sign_out_warn', { n: pending })}</span>}
          <div class="row-btns"><Button kind="danger" onClick={signOut}>{t('more.sign_out')}</Button><Button onClick={() => setOutAsk(false)}>{t('common.cancel')}</Button></div>
        </div>
      ))}
    </Sheet>
  );
}

function DeleteSheet({ onClose }: { onClose: () => void }) {
  const s = useApp();
  const [step, setStep] = useState(1);
  const [typed, setTyped] = useState('');
  const [phase, setPhase] = useState<string | null>(null);
  const [archives, setArchives] = useState(0);
  useEffect(() => { void archiveCount().then(setArchives); }, []);
  const cloud = s.account !== 'none' && s.consent.sync_on;
  // A stop (no signal, or a sign in that is too old) keeps the deletion record; "Try again" resumes from it (16.A4).
  const go2 = async (scope: 'local' | 'local_and_cloud') => {
    setPhase('requested');
    try { await deleteData(scope, setPhase); } catch { setPhase('failed'); }
  };
  const again = async () => {
    setPhase('requested');
    try { if (!(await resumeDeletion())) setPhase('failed'); } catch { setPhase('failed'); }
  };
  return (
    <Sheet title={t('delete.step1')} onClose={phase && phase !== 'failed' ? undefined : onClose}>
      {phase === 'failed' ? (
        <>
          <p class="err" role="alert">{t('delete.failed')}</p>
          <div class="row-btns">
            <Button kind="danger" onClick={again}>{t('common.retry')}</Button>
            <Button onClick={onClose}>{t('common.cancel')}</Button>
          </div>
        </>
      ) : phase ? <p role="status">{t('delete.working')}...</p> : step === 1 ? (
        <>
          <p>{t('delete.scope_local', { items: s.snap.items.length, photos: s.photos.length })}</p>
          {cloud && <p>{t('delete.scope_cloud')}</p>}
          {archives > 0 && <p>{t('delete.scope_archives', { n: archives })}</p>}
          <div class="row-btns">
            <Button onClick={() => go('export')}>{t('delete.export_first')}</Button>
            <Button kind="danger" onClick={() => setStep(2)}>{t('common.next')}</Button>
          </div>
        </>
      ) : (
        <>
          <Field id="del-type" label={t('delete.type')}><input id="del-type" class="input" value={typed} onInput={(e) => setTyped(e.currentTarget.value)} /></Field>
          {cloud && !s.online && <p class="err" role="alert">{t('delete.needs_signal')}</p>}
          <div class="row-btns">
            {(!cloud || s.online) && <Button kind="danger" disabled={typed.trim() !== t('delete.phrase')} onClick={() => go2(cloud ? 'local_and_cloud' : 'local')}>{t('delete.go')}</Button>}
            {cloud && !s.online && <Button kind="danger" disabled={typed.trim() !== t('delete.phrase')} onClick={() => go2('local')}>{t('delete.local_only')}</Button>}
            <Button onClick={onClose}>{t('common.cancel')}</Button>
          </div>
        </>
      )}
    </Sheet>
  );
}

function Switch({ on, label, onChange, disabled, id }: { on: boolean; label: string; onChange: (v: boolean) => void; disabled?: boolean; id: string }) {
  return (
    <label class="switch" for={id}>
      <span class="grow">{label}</span>
      <input id={id} type="checkbox" role="switch" checked={on} disabled={disabled} onChange={(e) => onChange(e.currentTarget.checked)} />
    </label>
  );
}

export function More({ sheet }: { sheet: string | null }) {
  const s = useApp();
  const [syncAsk, setSyncAsk] = useState(false);
  const closed = closedReason();
  const reason = closed && closed !== 'off' ? t(REASON[closed] || 'more.cloud_reason_none') : null;
  const open = (name: string) => go(`more?sheet=${name}`);
  const close = () => go('more');
  return (
    <section data-screen="S19" class="stack">
      <ScreenHead title={t('tab.more')} />
      {/* The offline shell: ready, still saving, or an update waiting for a tap (spec A 3527 to 3530). */}
      {import.meta.env.PROD && <p class="small" data-offline={s.offline.ready ? 'ready' : 'saving'}>{offlineWords(s.offline)}</p>}
      {s.offline.updateReady && <div class="row-line"><span class="grow small">{t('offline.update')}</span><Button small onClick={() => { if (!applyUpdate('more')) toast(t('offline.update_wait')); }}>{t('offline.update_go')}</Button></div>}
      <div class="list">
        <button class="rowlink" onClick={() => go('model')}><span class="grow">{t('more.model')}</span></button>
        <div class="card">
          <Switch id="sw-cloud" on={s.consent.cloud_help_on && !reason} label={t('more.cloud')} disabled={!!reason && !s.consent.cloud_help_on && closed !== 'country_missing' && closed !== 'age'}
            onChange={async (v) => { await saveConsent({ cloud_help_on: v }); app.telemetry.log('cloud_switch', { on: v ? '1' : '0' }); }} />
          {reason && <span class="small" data-cloud-reason={closed}>{reason}</span>}
          {(closed === 'country_missing' || closed === 'age') && <Button small onClick={() => go('up?ask=1')}>{t('up.continue')}</Button>}
          <span class="small">{t('more.cloud_off')}</span>
          {s.consent.text_features.length > 0 && <Button small onClick={() => saveConsent({ text_features: [] })}>{t('more.ask_again')}</Button>}
          <span class="small mono model-names">
            {app.hybrid.config.modelList('cloud_models_light').map((model, index, models) => (
              <Fragment key={model}>
                <span><WholeWords text={model + (index < models.length - 1 ? ',' : '')} /></span>
                {index < models.length - 1 ? ' ' : null}
              </Fragment>
            ))}
          </span>
          <button class="linkline small" onClick={() => go('up?tab=model')}>{t('up.title')}</button>
        </div>
        <div class="card">
          <Switch id="sw-sync" on={s.consent.sync_on} label={t('more.sync')} onChange={(v) => { if (v) setSyncAsk(true); else { void act('sync_change', { on: '0' }, () => saveConsent({ sync_on: false })); app.telemetry.log('sync_switch', { on: '0' }); } }} />
        </div>
        <button class="rowlink" onClick={() => go('ledger')}><span class="grow">{t('more.ledger')}</span></button>
        <button class="rowlink" onClick={() => open('claim')}><span class="grow">{t('more.claim')}</span></button>
        <button class="rowlink" onClick={() => open('account')}><span class="grow">{t('more.account')}</span></button>
        <button class="rowlink" onClick={() => open('copy')}><span class="grow">{t('more.copy')}</span></button>
        <button class="rowlink" onClick={() => open('restore')}><span class="grow">{t('more.restore')}</span></button>
        <button class="rowlink" onClick={() => open('older')}><span class="grow">{t('more.older')}</span></button>
        <button class="rowlink" onClick={() => open('walkthrough')}><span class="grow">{t('more.walkthrough')}</span></button>
        <button class="rowlink" onClick={() => open('delete')}><span class="grow err">{t('more.delete')}</span></button>
        <a class="rowlink" href="/privacy" target="_blank" rel="noopener"><span class="grow">{t('more.privacy')}</span></a>
        <button class="rowlink" onClick={() => go('about')}><span class="grow">{t('more.about')}</span></button>
      </div>
      {syncAsk && (
        <Sheet title={t('more.sync_on_title')} onClose={() => setSyncAsk(false)}>
          <p>{t('more.sync_on_line')}</p>
          <div class="row-btns">
            <Button kind="main" onClick={async () => { setSyncAsk(false); await act('sync_change', { on: '1' }, () => saveConsent({ sync_on: true })); app.telemetry.log('sync_switch', { on: '1' }); kickSync(); }}>{t('more.enable_sync')}</Button>
            <Button onClick={() => setSyncAsk(false)}>{t('more.keep_local')}</Button>
          </div>
        </Sheet>
      )}
      {sheet === 'claim' && s.snap.claim && <ClaimSheet onClose={close} />}
      {sheet === 'account' && <AccountSheet onClose={close} />}
      {sheet === 'delete' && <DeleteSheet onClose={close} />}
      {sheet === 'copy' && (
        <Sheet title={t('more.copy')} onClose={close}>
          <p>{t('more.copy_line')}</p>
          <Button kind="main" onClick={async () => { await exportCopy(); close(); }}>{t('export.make')}</Button>
        </Sheet>
      )}
      {sheet === 'restore' && <RestoreSheet onClose={close} />}
      {sheet === 'older' && <OlderSheet onClose={close} />}
      {sheet === 'walkthrough' && (
        <Sheet title={t('more.walkthrough')} onClose={close}>
          <p>{s.snap.items.length > 0 ? t('more.walkthrough_full') : t('more.walkthrough_line')}</p>
          <Button kind="main" disabled={s.snap.items.length > 0} onClick={async () => { if (await loadWalkthrough()) { toast(t('common.done')); go('list'); } }}>{t('common.start')}</Button>
        </Sheet>
      )}
    </section>
  );
}

/** S19 "Open a saved copy" (16.A8): pick the file; a good copy waits as an older list until the person picks. */
function RestoreSheet({ onClose }: { onClose: () => void }) {
  const [err, setErr] = useState<string | null>(null);
  const [ready, setReady] = useState<{ key: string; date: string; n: number } | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  const pick = async (e: Event) => {
    const f = (e.target as HTMLInputElement).files?.[0];
    if (!f) return;
    setErr(null);
    const r = await restoreFromFile(f);
    if (!r.ok) { setErr(t(r.why === 'too_big' ? 'restore.too_big' : 'restore.bad')); return; }
    setReady({ key: r.key, date: dateText(r.copy.made_on), n: r.copy.items.length });
  };
  return (
    <Sheet title={t('more.restore')} onClose={onClose}>
      {ready ? (
        <>
          <p data-restore="ready">{t('restore.ready', { date: ready.date, n: ready.n })}</p>
          <p class="small">{t('restore.kept')}</p>
          <div class="row-btns">
            <Button kind="main" onClick={async () => { if (await guarded(() => openOlderList(ready.key))) { toast(t('common.done')); go('list'); } }}>{t('restore.open')}</Button>
            <Button onClick={onClose}>{t('restore.keep')}</Button>
          </div>
        </>
      ) : (
        <>
          {err && <p class="err" role="alert" data-restore="error">{err}</p>}
          <Button kind="main" onClick={() => fileRef.current?.click()}>{t('more.restore')}</Button>
          <input ref={fileRef} type="file" accept="application/json,.json" class="sr-only" tabIndex={-1} aria-hidden="true" data-restore="file" onChange={pick} />
        </>
      )}
    </Sheet>
  );
}

/** S19 "Older lists": the lists kept on this device. Opening one keeps the list in use as an older list. */
function OlderSheet({ onClose }: { onClose: () => void }) {
  const [rows, setRows] = useState<OlderList[] | null>(null);
  const [picked, setPicked] = useState<OlderList | null>(null);
  useEffect(() => { void olderLists().then(setRows); }, []);
  return (
    <Sheet title={t('more.older')} onClose={onClose}>
      {picked ? (
        <>
          <p>{t('more.older_row', { date: dateText(picked.date), n: picked.items })}</p>
          <p class="small">{t('restore.kept')}</p>
          <div class="row-btns">
            <Button kind="main" onClick={async () => { if (await guarded(() => openOlderList(picked.key))) { toast(t('common.done')); go('list'); } }}>{t('restore.open')}</Button>
            <Button onClick={() => setPicked(null)}>{t('common.cancel')}</Button>
          </div>
        </>
      ) : (
        <div class="list">
          {(rows ?? []).length === 0 && rows !== null && <p class="small">{t('more.copy_none')}</p>}
          {(rows ?? []).map((r) => (
            <button key={r.key} class="rowlink" data-older={r.key} onClick={() => setPicked(r)}>
              <span class="grow">{t('more.older_row', { date: dateText(r.date), n: r.items })}</span>
            </button>
          ))}
        </div>
      )}
    </Sheet>
  );
}
