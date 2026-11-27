// S20 On device model: the state in plain words and one action. "Try it" runs on the device only; "Try cloud" goes
// through S21 first.
import { ScreenHead } from '../ui/frame';
import { Fragment } from 'preact';
import { plainAnswer } from '@kit';
import { useEffect, useState } from 'preact/hooks';
import { t, Button, Sheet, SourceChip, Reading } from '../ui/parts';
import { gateCheckFailed } from '../ui/modelCard';
import { app, useApp, askUp, cloudOpen, refreshModelGate, type AppGateState } from '../app/core';
import { go } from '../app/route';
import { tryDevice } from '../ai/features';

const WORDS: Record<AppGateState['kind'], string> = { checking: 'gate.checking', no_api: 'gate.no_api', unavailable: 'gate.unavailable', downloadable: 'gate.downloadable', downloading: 'gate.downloading', available: 'gate.available', error: 'gate.error' };

export function ModelScreen() {
  const s = useApp();
  const g = s.gate;
  const [help, setHelp] = useState(false);
  const [out, setOut] = useState<{ text: string; side: 'device' | 'cloud' | 'unknown'; ms: number } | { error: string } | null>(null);
  const [busy, setBusy] = useState(false);
  // After a press of Check again that still finds no model, say so by the button (and to screen readers).
  const [stillNone, setStillNone] = useState(false);
  const checkAgain = async () => {
    setStillNone(false);
    const st = await refreshModelGate();
    setStillNone(st.kind === 'no_api' || st.kind === 'unavailable');
  };
  const statusWord = gateCheckFailed(g) ? 'gate.check_failed' : WORDS[g.kind];
  const stillMissing = stillNone && (g.kind === 'no_api' || g.kind === 'unavailable');
  useEffect(() => {
    if (g.kind !== 'checking') app.telemetry.log('model_state', { platform: 'web', state: g.kind });
  }, [g.kind]);
  const pct = g.kind === 'downloading' ? Math.round(g.progress * 100) : 0;
  const get = async () => {
    app.telemetry.log('model_get_start', { platform: 'web' });
    const r = await app.hybrid.gate.get();
    app.telemetry.log('model_get_end', { platform: 'web', ok: r.kind === 'available' ? '1' : '0' });
  };
  const tryIt = async () => {
    setBusy(true);
    const r = await tryDevice(t('gate.test_prompt'));
    setOut('error' in r ? { error: 'no_answer' } : r);
    setBusy(false);
  };
  const tryCloud = async () => {
    const prompt = t('gate.test_prompt');
    const d = await askUp(app.hybrid.router.describe('F3_note', { prompt }));
    if (d !== 'send' || !cloudOpen()) return;
    setBusy(true);
    try {
      const r = await app.hybrid.router.run<string>('F3_note', { prompt }, { mode: 'ONLY_IN_CLOUD', consentGiven: true });
      setOut({ text: r.text, side: r.source === 'cloud' ? 'cloud' : 'unknown', ms: r.ms });
    } catch (e) { setOut({ error: (e as { kind?: string }).kind ?? 'error' }); }
    setBusy(false);
  };
  return (
    <section data-screen="S20" class="stack">
      <ScreenHead title={t('more.model')} back={() => go('more')} />
      <div class="card" data-gate={g.kind}>
        <strong id="gate-words" role="status">{t(statusWord, { pct })}</strong>
        {g.kind === 'downloading' && <div class="bar" role="progressbar" aria-labelledby="gate-words" aria-valuenow={pct} aria-valuemin={0} aria-valuemax={100}><span style={{ '--fill': `${pct}%` }} /></div>}
        {g.kind === 'no_api' && <Button onClick={() => setHelp(true)}>{t('gate.how')}</Button>}
        {g.kind === 'unavailable' && <span class="small">{t('gate.help').split('Needs:')[1] ? `Needs:${t('gate.help').split('Needs:')[1]}` : ''}</span>}
        {g.kind === 'downloadable' && <Button kind="main" onClick={get}>{t('gate.get')}</Button>}
        {(g.kind === 'no_api' || g.kind === 'unavailable' || g.kind === 'error') && <Button onClick={checkAgain}>{t('gate.check')}</Button>}
        {/* Read out by screen readers: the region is always there, so a new line in it is announced. */}
        <p class="sr-only" role="status" data-live="gate-check">{stillMissing ? t('gate.still_none') : ''}</p>
        {stillMissing && <p class="small flush" aria-hidden="true" data-line="still-none">{t('gate.still_none')}</p>}
        {g.kind === 'available' && <Button kind="main" disabled={busy} onClick={tryIt}>{t('gate.try')}</Button>}
        {s.online && cloudOpen() && <Button disabled={busy} onClick={tryCloud}>{t('gate.try_cloud')}</Button>}
      </div>
      {busy && <Reading />}
      {out && ('error' in out ? <p class="err" role="alert">{t(out.error === 'no_answer' ? 'gate.no_answer' : 'err.cloud_refused')}</p> : (
        <div class="card" data-try>
          <p class="pre-line">{plainAnswer(out.text)}</p>
          {/* The time line never breaks inside: it stays on one line and moves under the chip when both do not fit. */}
          <div class="row-line wrap"><SourceChip source={out.side} /><span class="small nowrap">{t('gate.took', { ms: `${(out.ms / 1000).toFixed(1)} s` }).replace(/ /g, '\u00a0')}</span></div>
        </div>
      ))}
      {help && (
        <Sheet title={t('gate.how')} onClose={() => setHelp(false)}>
          <ol class="steps">{t('gate.help').split(/\s(?=\d\.\s)/).map((line) => <li key={line}>{line.replace(/^\d\.\s/, '').split(/(?<=\/)/).map((part, i) => <Fragment key={i}>{i > 0 && <wbr />}{part}</Fragment>)}</li>)}</ol>
        </Sheet>
      )}
    </section>
  );
}
