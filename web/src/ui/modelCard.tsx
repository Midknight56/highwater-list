// The "model missing" card (3a) and the waiting card for a used up cloud limit.
import { t, Button } from './parts';
import { useCallback, useEffect, useState } from 'preact/hooks';
import type { GateState } from '@kit';
import { app, useApp, cloudOpen } from '../app/core';
import { time } from '../app/format';
import { useWaitMessage } from './waitMessage';

function gateReason(gate: typeof app.state.gate): string {
  if (gate.kind === 'no_api') return t('gate.no_api');
  if (gate.kind === 'unavailable') return t('gate.unavailable');
  if (gate.kind === 'downloadable') return t('gate.downloadable');
  if (gate.kind === 'downloading') return t('gate.downloading', { pct: Math.round(gate.progress * 100) });
  if (gate.kind === 'error') return t('gate.error');
  return '';
}

export async function getDeviceModel(gate = app.state.gate) {
  if (gate.kind !== 'downloadable' || app.state.gate.kind === 'downloading') return;
  app.telemetry.log('model_get_start', { platform: 'web' });
  const result = await app.hybrid.gate.get();
  app.telemetry.log('model_get_end', { platform: 'web', ok: result.kind === 'available' ? '1' : '0' });
}

/** The browser may have the text model while its image input is unavailable. */
export function useImageModelGate() {
  const { gate } = useApp();
  const [image, setImage] = useState<{ basis: GateState; gate: GateState }>();
  const check = useCallback(async () => {
    const basis = app.state.gate;
    if (basis.kind !== 'available') return basis;
    const result = await app.hybrid.gate.check(['text', 'image']);
    setImage({ basis, gate: result });
    return result;
  }, []);
  useEffect(() => { void check(); }, [gate, check]);
  return {
    gate: image?.basis === gate ? image.gate : gate,
    check,
    update: (result: GateState) => setImage({ basis: app.state.gate, gate: result }),
  };
}

export function ModelMissing({ onType, onCloud, typeLabel, cloudLabel, cloudDisabled, gate }: {
  onType: () => void; onCloud?: () => void; typeLabel?: string; cloudLabel?: string; cloudDisabled?: boolean; gate?: GateState;
}) {
  const s = useApp();
  const model = gate ?? s.gate;
  if (model.kind === 'available') return null;
  const cloud = !!onCloud && s.online && cloudOpen();
  return (
    <div class="card" data-state="model-missing">
      <strong>{t('gate.missing')}</strong>
      <span class="small" role="status">{gateReason(model)}</span>
      <div class="row-btns">
        <Button onClick={onType}>{typeLabel ?? t('gate.type_it')}</Button>
        {cloud && <Button disabled={cloudDisabled} onClick={onCloud}>{cloudLabel ?? t('gate.use_cloud')}</Button>}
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
