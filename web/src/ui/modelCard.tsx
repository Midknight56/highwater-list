// The "model missing" card (3a) and the waiting card for a used up cloud limit.
import { t, Button } from './parts';
import { useCallback, useEffect, useState } from 'preact/hooks';
import type { GateState } from '@kit';
import { app, useApp, cloudOpen, type AppGateState } from '../app/core';
import { time } from '../app/format';
import { useWaitMessage } from './waitMessage';

export function gateCheckFailed(gate: AppGateState): boolean {
  return gate.kind === 'error' && gate.reason === 'check_failed';
}

export function gateReason(kind: AppGateState['kind']): string {
  if (kind === 'checking') return t('gate.checking');
  if (kind === 'no_api') return t('gate.no_api');
  if (kind === 'unavailable') return t('gate.unavailable');
  if (kind === 'downloadable' || kind === 'downloading') return t('gate.downloadable');
  if (kind === 'error') return t('gate.error');
  return '';
}

export function ModelMissing({ onType, onCloud }: { onType: () => void; onCloud?: () => void }) {
  const s = useApp();
  // Downloading shows the bar under the top bar instead (3a); capture stays usable by hand.
  if (s.gate.kind === 'available' || s.gate.kind === 'downloading') return null;
  const cloud = !!onCloud && s.online && cloudOpen();
  const checkFailed = gateCheckFailed(s.gate);
  const checking = s.gate.kind === 'checking';
  return (
    <div class="card" data-state="model-missing">
      <strong>{t(checking ? 'gate.checking' : checkFailed ? 'gate.check_failed' : 'gate.missing')}</strong>
      {!checking && !checkFailed && <span class="small">{gateReason(s.gate.kind)}</span>}
      <div class="row-btns">
        <Button onClick={onType}>{t('gate.type_it')}</Button>
        {cloud && <Button onClick={onCloud}>{t('gate.use_cloud')}</Button>}
      </div>
    </div>
  );
}

async function getDeviceModel(gate: GateState) {
  if (gate.kind !== 'downloadable' || app.state.gate.kind === 'downloading' || app.state.gate.kind === 'checking') return;
  app.telemetry.log('model_get_start', { platform: 'web' });
  const result = await app.hybrid.gate.get();
  app.telemetry.log('model_get_end', { platform: 'web', ok: result.kind === 'available' ? '1' : '0' });
}

/** The browser may have the text model while its image input is unavailable. */
export function useImageModelGate() {
  const { gate } = useApp();
  const [image, setImage] = useState<{ basis: AppGateState; gate: GateState }>();
  const check = useCallback(async () => {
    const basis = app.state.gate;
    if (basis.kind === 'checking') return basis;
    const result = await app.hybrid.gate.check(['text', 'image']);
    setImage({ basis, gate: result });
    return result;
  }, []);
  useEffect(() => { if (gate.kind === 'available') void check(); }, [gate, check]);
  return {
    gate: image?.basis === gate ? image.gate : gate,
    check,
    update: (result: GateState) => setImage({ basis: app.state.gate, gate: result }),
  };
}

export function ReadModelCard({ onType, gate, deviceOnly = false }: {
  onType: () => void; gate?: AppGateState; deviceOnly?: boolean;
}) {
  const s = useApp();
  const model = gate ?? s.gate;
  if (model.kind === 'available' || (!deviceOnly && s.online && cloudOpen())) return null;
  const reason = model.kind === 'downloading'
    ? t('gate.downloading', { pct: Math.round(model.progress * 100) })
    : gateCheckFailed(model) ? t('gate.check_failed') : gateReason(model.kind);
  return (
    <div class="card" data-state="model-missing">
      <strong>{reason}</strong>
      <div class="row-btns">
        <Button onClick={onType}>{t('gate.type_it')}</Button>
        {model.kind === 'downloadable' && <Button onClick={() => getDeviceModel(model)}>{t('gate.get')}</Button>}
      </div>
    </div>
  );
}

export function WaitCard({ next, saved }: { next?: number; saved?: boolean }) {
  const s = useApp();
  const wait = useWaitMessage(s);
  if (!s.online) return <div class="card wait" data-state="no-signal">{t(wait)}</div>;
  if (next == null) return <div class="card wait" data-state="wait-cloud">{t(wait)}</div>;
  const at = time(next);
  return <div class="card wait" data-state="wait-cloud">{saved ? t('wait.cloud_saved', { time: at }) : t('wait.cloud', { time: at })}</div>;
}
