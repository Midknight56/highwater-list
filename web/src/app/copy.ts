// "Save a copy" (16.A8): a local file with the validated records, the personal page and the photos (lists.ts).
import { app } from './core';
import { act } from './act';
import { buildCopy } from './lists';
import { todayIso } from './format';

export async function exportCopy(): Promise<void> {
  await act('archive', { action: 'save' }, exportCopy0);
}

async function exportCopy0(): Promise<void> {
  app.telemetry.log('save_copy_start');
  const archive = await buildCopy();
  const blob = new Blob([JSON.stringify(archive, null, 2)], { type: 'application/json' });
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = `highwater-list-copy-${todayIso()}.json`;
  document.body.appendChild(a); a.click(); a.remove();
  app.telemetry.log('save_copy_end', { ok: '1' });
}
