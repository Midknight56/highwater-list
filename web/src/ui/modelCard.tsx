// The "model missing" card (3a) and the waiting card for a used up cloud limit.
import { t, Button } from './parts';
import { useApp, cloudOpen } from '../app/core';
import { time } from '../app/format';
import { useWaitMessage } from './waitMessage';

export function gateReason(kind: string): string {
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
  return (
    <div class="card" data-state="model-missing">
      <strong>{t('gate.missing')}</strong>
      <span class="small">{gateReason(s.gate.kind)}</span>
      <div class="row-btns">
        <Button onClick={onType}>{t('gate.type_it')}</Button>
        {cloud && <Button onClick={onCloud}>{t('gate.use_cloud')}</Button>}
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
