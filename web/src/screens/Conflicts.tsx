// "This item changed on another device." Both versions are kept until the person picks one (16.A4).
import { t, Button, Sheet } from '../ui/parts';
import { app, useApp, refreshWaiting, kickSync } from '../app/core';
import { keepLocal, takeCloud } from '../data/journal';

export function Conflicts() {
  const s = useApp();
  const first = s.conflicts.find((c) => c.change.state === 'conflict');
  if (!first) return null;
  const after = first.change.after as Record<string, unknown> | null;
  const name = (after?.name as string) ?? (after?.title as string) ?? '';
  const done = async () => { await app.repo.load(); await refreshWaiting(); kickSync(); };
  return (
    <Sheet title={t('conflict.line')} onClose={() => {}} label={t('conflict.line')}>
      <p data-conflict={first.change.path}><strong>{name}</strong></p>
      <div class="row-btns">
        <Button kind="main" onClick={async () => {
          await keepLocal(app.store, first.key, app.remote, (r, cloud) => ({ ...r, revision: Number((cloud?.revision as number) ?? 0) + 1, updated_at: new Date().toISOString() }));
          await done();
        }}>{t('conflict.mine')}</Button>
        <Button onClick={async () => { await takeCloud(app.store, first.key, app.remote); await done(); }}>{t('conflict.theirs')}</Button>
      </div>
    </Sheet>
  );
}
