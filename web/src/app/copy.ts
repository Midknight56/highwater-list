// "Save a copy" (16.A8): a local archive file with the validated records and private fields. Photos stay here.
import appInfo from '@shared/tables/app.json';
import { app } from './core';
import { act } from './act';
import { todayIso } from './format';

export async function exportCopy(): Promise<void> {
  await act('archive', { action: 'save' }, exportCopy0);
}

async function exportCopy0(): Promise<void> {
  app.telemetry.log('save_copy_start');
  const s = app.state;
  const archive = {
    format: 'highwater-list-copy', version: 1, app_version: appInfo.version, made_on: todayIso(),
    claim: s.snap.claim, rooms: s.snap.rooms, items: s.snap.items, cards: s.snap.cards,
    personal: s.personal, consent: { adult: s.consent.adult, current_country: s.consent.current_country },
  };
  const blob = new Blob([JSON.stringify(archive, null, 2)], { type: 'application/json' });
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = `highwater-list-copy-${todayIso()}.json`;
  document.body.appendChild(a); a.click(); a.remove();
  app.telemetry.log('save_copy_end', { ok: '1' });
}
