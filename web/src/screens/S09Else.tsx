// S9 What else was here? Up to 8 pills; a tap adds an unconfirmed row, a second tap takes it away.
import { useEffect, useRef, useState } from 'preact/hooks';
import { t, Button, Field, Sheet, Reading, SourceChip, type ChipSource } from '../ui/parts';
import { app, useApp, savePrefs, guarded } from '../app/core';
import { whatElse } from '../ai/features';
import type { Pill } from '@shared/logic/aiChecks';
import { logWhy } from '../app/events';
import { ModelMissing } from '../ui/modelCard';

type Shown = Pill & { side?: ChipSource; itemId?: string };

export function ElseSheet({ roomId, onClose }: { roomId: string; onClose: () => void }) {
  const s = useApp();
  const room = s.snap.rooms.find((r) => r.id === roomId)!;
  const [pills, setPills] = useState<Shown[]>([]);
  const [busy, setBusy] = useState(false);
  const [timedOut, setTimedOut] = useState(false);
  const [customName, setCustomName] = useState('');
  const stop = useRef<AbortController | null>(null);
  const customField = useRef<HTMLInputElement>(null);
  const missing = s.gate.kind !== 'available';

  const ask = async (localOnly = app.state.gate.kind !== 'available') => {
    setBusy(true);
    stop.current = new AbortController();
    const onList = app.state.snap.items.filter((i) => i.room_id === roomId).map((i) => i.name);
    const shown = app.state.prefs.shown_prompts[roomId] ?? [];
    app.telemetry.log('room_prompt_start');
    const out = await whatElse(room, onList, shown, stop.current.signal, localOnly);
    setBusy(false);
    setTimedOut(out.why === 'device_timeout');
    const fresh = out.pills as Shown[];
    setPills(fresh);
    await savePrefs({ shown_prompts: { ...app.state.prefs.shown_prompts, [roomId]: [...shown, ...fresh.map((p) => p.name)].slice(-200) } });
    const src = fresh[0]?.source === 'model' ? (fresh[0].side === 'cloud' ? 'cloud' : fresh[0].side === 'device' ? 'device' : 'unknown') : 'builtin';
    logWhy('f7', (out as { why?: string }).why);
    app.telemetry.log('room_prompt_end', { source: src, shown: fresh.length, added: 0 });
  };
  useEffect(() => { ask(); }, []);

  const toggle = async (p: Shown, i: number) => {
    if (p.itemId) {
      await guarded(() => app.repo.deleteItem(p.itemId!));
      setPills((ps) => ps.map((x, j) => (j === i ? { ...x, itemId: undefined } : x)));
      return;
    }
    const item = await guarded(() => app.repo.addItem({
      room_id: roomId, name: p.name, qty: 1, category: p.category, confirmed: false, made_by: 'prompt',
      source: p.source === 'model' ? (p.side === 'cloud' ? 'cloud' : 'device') : 'builtin',
    }));
    if (item) setPills((ps) => ps.map((x, j) => (j === i ? { ...x, itemId: item.id } : x)));
  };

  const addCustom = async () => {
    const name = customName.trim();
    if (!name) return;
    const item = await guarded(() => app.repo.addItem({ room_id: roomId, name, confirmed: false }));
    if (item) setCustomName('');
  };

  return (
    <Sheet title={t('else.title')} onClose={onClose} screen="S9">
      <ModelMissing onType={() => customField.current?.focus()} onCloud={() => ask(false)} cloudDisabled={busy} />
      {busy ? <Reading onStop={() => stop.current?.abort()} /> : (
        <div class="pills" role="group" aria-label={t('else.title')}>
          {pills.map((p, i) => (
            <button key={p.name} class="pill" aria-pressed={p.itemId ? 'true' : 'false'} data-pill={p.name} onClick={() => toggle(p, i)}>
              {p.name} {p.source === 'model' && <SourceChip source={p.side ?? 'unknown'} />}
            </button>
          ))}
        </div>
      )}
      {(missing || customName.length > 0 || (!busy && timedOut)) && (
        <>
          {timedOut && <p class="err" role="alert">{t('err.device_timeout')}</p>}
          <form class="row-line" onSubmit={(e) => { e.preventDefault(); void addCustom(); }}>
            <Field id="else-custom" label={t('item.name')}>
              <input ref={customField} id="else-custom" class="input" maxLength={80} value={customName} onInput={(e) => setCustomName(e.currentTarget.value)} />
            </Field>
            <Button type="submit" disabled={!customName.trim()}>{t('else.add_item')}</Button>
          </form>
        </>
      )}
      <div class="row-btns">
        <Button disabled={busy} onClick={() => ask()}>{t('else.more')}</Button>
        <Button kind="main" onClick={onClose}>{t('common.done')}</Button>
      </div>
    </Sheet>
  );
}
