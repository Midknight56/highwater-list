// S21 What goes up: the two questions on a first cloud send, then the exact payload and its size, "Send" or "Not now".
// Read only mode (route "up"): the last 50 payloads with byte totals, and what list sync sends.
import { ScreenHead } from '../ui/frame';
import { useEffect, useState } from 'preact/hooks';
import type { LedgerEntry } from '@kit';
import { bytesText } from '@shared/logic/bytes';
import { t, Select, Button, Sheet, Seg, WholeWords } from '../ui/parts';
import { app, useApp, saveConsent, closedReason, type AskRequest } from '../app/core';
import { go, parse } from '../app/route';
import { time } from '../app/format';
import { keptPhotoBytes } from '../app/derive';
import { REGION_CODES } from '../ai/consent';

// Country names come from strings.en.json (country.XX). The open list is cloud-regions.json; the rest close the cloud.
const OTHER = ['GB', 'IE', 'FR', 'DE', 'MX', 'BS', 'BB', 'TT', 'ZZ'] as const;
const countryName = (c: string) => t(`country.${c}`);

function Questions({ onDone }: { onDone: () => void }) {
  const s = useApp();
  const [adult, setAdult] = useState<'yes' | 'no' | null>(s.consent.adult === 'unknown' ? null : s.consent.adult);
  const [country, setCountry] = useState(s.consent.current_country ?? '');
  return (
    <div class="stack" data-questions>
      <div class="field"><span class="label">{t('up.adult')}</span>
        <Seg label={t('up.adult')} options={[['yes', t('common.yes')], ['no', t('common.no')]]} value={adult} onChange={setAdult} />
      </div>
      <div class="field"><label for="up-country">{t('up.country')}</label>
        <Select id="up-country" value={country} onChange={(e) => setCountry(e.currentTarget.value)}>
          <option value="">{t('up.pick_country')}</option>
          {REGION_CODES.map((c) => <option key={c} value={c}>{countryName(c)}</option>)}
          {OTHER.map((c) => <option key={c} value={c}>{countryName(c)}</option>)}
        </Select>
      </div>
      <Button kind="main" disabled={!adult || !country} onClick={async () => { await saveConsent({ adult: adult!, current_country: country, cloud_help_on: true }); onDone(); }}>{t('up.continue')}</Button>
    </div>
  );
}

const FEATURE: Record<string, { f: 'f1' | 'f2' | 'f3' | 'f4' | 'f5' | 'f6' | 'f7' | 'f8'; label: string }> = {
  F1_photo: { f: 'f1', label: 'up.feature_F1_photo' }, F2_line: { f: 'f2', label: 'up.feature_F2_line' }, F3_note: { f: 'f3', label: 'up.feature_F3_note' }, F4_booklet: { f: 'f4', label: 'up.feature_F4_booklet' },
  F5_page: { f: 'f5', label: 'up.feature_F5_page' }, F6_letter: { f: 'f6', label: 'up.feature_F6_letter' }, F7_room: { f: 'f7', label: 'up.feature_F7_room' }, F8_price: { f: 'f8', label: 'up.feature_F8_price' },
};

export function WhatGoesUp({ req }: { req: AskRequest }) {
  const s = useApp();
  const d = req.desc;
  const isText = d.kind === 'text';
  const [ticked, setTicked] = useState(false);
  const [dontAsk, setDontAsk] = useState(false);
  const why = closedReason();
  const needQ = why === 'age' && s.consent.adult !== 'no' || why === 'country_missing';
  const blocked = why && !needQ && why !== 'off' ? why : null;
  const feat = FEATURE[d.feature] ?? { f: 'f2' as const, label: d.feature };
  const kind = d.kind === 'photo' ? 'photo' : d.kind === 'pdf' ? 'pdf' : 'text';
  const answer = (r: 'send' | 'not_now') => {
    app.telemetry.log(r === 'send' ? 'preview_send' : 'preview_not_now', { feature: feat.f, kind });
    if (r === 'send' && dontAsk && isText) saveConsent({ text_features: [...new Set([...s.consent.text_features, d.feature as never])] });
    req.resolve(r);
  };
  const isOff = why === 'off';
  const footer = !needQ && !blocked && !isOff && (
    <div class="row-btns">
      <Button kind="main" disabled={kind === 'photo' && !ticked} onClick={() => answer('send')}>{t('up.send')}</Button>
      <Button onClick={() => answer('not_now')}>{t('up.not_now')}</Button>
    </div>
  );
  return (
    <Sheet title={t('up.title')} onClose={() => answer('not_now')} footer={footer}>
      {needQ ? <Questions onDone={() => { /* the sheet re-renders with the gate open or a reason */ }} /> : blocked || isOff ? (
        <div class="stack"><p data-blocked={blocked ?? 'off'}>{t('up.blocked', { why: t(blocked === 'country' || blocked === 'allowed_list' ? 'more.cloud_reason_country' : blocked === 'age' ? 'more.cloud_reason_age' : blocked === 'fetch' ? 'more.cloud_reason_fetch' : blocked === 'release_off' ? 'more.cloud_reason_off' : 'err.cloud_help_off') })}</p>
          {isOff && <Button onClick={() => saveConsent({ cloud_help_on: true })}>{t('more.cloud')}</Button>}
          <Button onClick={() => answer('not_now')}>{t('up.not_now')}</Button></div>
      ) : (
        <div class="stack" data-preview>
          <table class="table"><tbody>
            <tr><th>{t('up.feature')}</th><td>{t(feat.label)}</td></tr>
            <tr><th>{t('up.model')}</th><td class="mono"><WholeWords text={d.modelName ?? ''} /></td></tr>
            <tr><th>{t('up.size')}</th><td class="mono" data-bytes={d.bytes}>{bytesText(d.bytes)}</td></tr>
          </tbody></table>
          {req.image && <img class="crop-preview" src={req.image.url} alt="" width={req.image.width} height={req.image.height} />}
          {req.image && <span class="small mono">{req.image.width} x {req.image.height}</span>}
          {d.attachments.filter((a) => a.mimeType === 'application/pdf').map((a) => <span key={a.label} class="small">{a.label}, {bytesText(a.bytes)}</span>)}
          <pre class="quote payload" data-payload>{d.text}</pre>
          <p class="small">{t('up.free_line')}</p>
          {kind === 'photo' && <label class="check"><input type="checkbox" checked={ticked} onChange={(e) => setTicked(e.currentTarget.checked)} /> {t('up.image_tick')}</label>}
          {kind === 'pdf' && <p class="small">{t('booklet.check_every')}</p>}
          {isText && d.canRemember !== false && <label class="check"><input type="checkbox" checked={dontAsk} onChange={(e) => setDontAsk(e.currentTarget.checked)} /> {t('up.dont_ask')}</label>}
        </div>
      )}
    </Sheet>
  );
}

export function UpLog() {
  const s = useApp();
  const q = parse(location.hash).q;
  const [tab, setTab] = useState<'model' | 'sync'>(q.get('tab') === 'sync' ? 'sync' : 'model');
  const [rows, setRows] = useState<LedgerEntry[]>([]);
  const [sent, setSent] = useState(0);
  useEffect(() => { app.hybrid.ledger.list(50).then((r) => setRows(r.filter((x) => x.source === 'cloud'))); app.hybrid.ledger.bytesUp().then(setSent); }, [s.waiting]);
  const counts = { rooms: s.snap.rooms.length, items: s.snap.items.length, cards: s.snap.cards.length, jobs: s.snap.jobs.length };
  return (
    <section data-screen="S21" class="stack">
      <ScreenHead title={t('up.title')} back={() => go('more')} />
      {q.get('ask') === '1' && <div class="card"><Questions onDone={() => go('more')} /></div>}
      <div class="seg" role="group" aria-label={t('up.title')}>
        <Button aria-pressed={tab === 'model' ? 'true' : 'false'} onClick={() => setTab('model')}>{t('up.tab_model')}</Button>
        <Button aria-pressed={tab === 'sync' ? 'true' : 'false'} onClick={() => setTab('sync')}>{t('up.tab_sync')}</Button>
      </div>
      {tab === 'model' ? (
        <div class="stack">
          <div class="card"><strong class="mono">{t('up.sent_total', { n: bytesText(sent) })}</strong><span class="mono">{t('up.kept_total', { n: bytesText(keptPhotoBytes(s)) })}</span><span class="small">{t('up.content_size')}</span></div>
          <div class="tablewrap">
            <table class="table" data-up-log>
              <thead><tr><th>{t('ledger.title')}</th><th>{t('up.feature')}</th><th>{t('up.model')}</th><th class="num">{t('up.size')}</th></tr></thead>
              <tbody>{rows.map((r) => <tr key={r.id}><td data-label={t('ledger.title')}>{time(r.at)}</td><td data-label={t('up.feature')}>{FEATURE[r.feature] ? t(FEATURE[r.feature]!.label) : r.feature}</td><td data-label={t('up.model')} class="mono model-id"><WholeWords text={r.modelName ?? ''} /></td><td data-label={t('up.size')} class="num mono">{bytesText(r.bytesUp)}</td></tr>)}</tbody>
            </table>
          </div>
        </div>
      ) : (
        <div class="stack">
          <p>{t('up.sync_line')}</p>
          <table class="table" data-sync-kinds><tbody>{Object.entries(counts).map(([k, n]) => <tr key={k}><td>{k}</td><td class="num mono">{n}</td></tr>)}</tbody></table>
        </div>
      )}
    </section>
  );
}
