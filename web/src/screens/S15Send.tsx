// S15 Send: the ready check (6i) with a link to each fix, then Letter, Export and Offer check.
import { ScreenHead } from '../ui/frame';
import { useEffect, useState } from 'preact/hooks';
import { readyCheck } from '@shared/logic/readyCheck';
import { t, Button, StatusPill } from '../ui/parts';
import { useApp } from '../app/core';
import { go } from '../app/route';
import { pairsOf } from '../app/derive';
import { loadLetter, type LetterRec } from '../app/letterData';

export function Send() {
  const s = useApp();
  const [letter, setLetter] = useState<LetterRec | null>(null);
  useEffect(() => { loadLetter().then((l) => setLetter(l.letter)); }, []);
  const r = readyCheck(s.snap.items, pairsOf(s).length);
  const noState = s.snap.items.filter((i) => i.confirmed && !i.damage_state).length;
  const fixes: Array<[string, () => void]> = [];
  if (r.unchecked_price) fixes.push([t('send.no_price', { n: r.unchecked_price }), () => go('prices')]);
  if (r.no_age) fixes.push([t('send.no_age', { n: r.no_age }), () => { const i = s.snap.items.find((x) => x.confirmed && x.age_years == null); if (i) go(`item/${i.id}`); }]);
  if (r.unconfirmed) fixes.push([t('send.unconfirmed', { n: r.unconfirmed }), () => { const i = s.snap.items.find((x) => !x.confirmed); if (i) go(`room/${i.room_id}`); }]);
  if (r.pairs) fixes.push([t('send.doubles', { n: r.pairs }), () => go('doubles')]);
  if (noState) fixes.push([t('send.no_state', { n: noState }), () => { const i = s.snap.items.find((x) => x.confirmed && !x.damage_state); if (i) go(`item/${i.id}`); }]);
  if (!s.personal?.policy_number && letter) fixes.push([t('send.policy_number'), () => go('page')]);
  // 6i: two more lines are shown but do not block "Ready to send".
  const optional: Array<[string, () => void]> = [];
  const firstOf = (f: (i: (typeof s.snap.items)[number]) => boolean) => () => { const i = s.snap.items.find(f); if (i) go(`item/${i.id}`); };
  const noCondition = (i: (typeof s.snap.items)[number]) => i.confirmed && !i.condition;
  const noPhoto = (i: (typeof s.snap.items)[number]) => i.confirmed && i.photo_ids.length === 0;
  const nc = s.snap.items.filter(noCondition).length;
  const np = s.snap.items.filter(noPhoto).length;
  if (nc) optional.push([t('send.no_condition', { n: nc }), firstOf(noCondition)]);
  if (np) optional.push([t('send.no_photo', { n: np }), firstOf(noPhoto)]);
  return (
    <section data-screen="S15" class="stack">
      <ScreenHead title={t('tab.send')} />
      <div class="card" data-ready={r.ready ? 'yes' : 'no'}>
        {r.empty ? <StatusPill tone="wait">{t('send.add_first')}</StatusPill> : r.ready && fixes.length === 0 ? <StatusPill tone="ok">{t('send.ready')}</StatusPill> : (
          <div class="list">
            {fixes.map(([line, fix]) => <button key={line} class="rowlink" onClick={fix}><span class="grow">{line}</span></button>)}
          </div>
        )}
        {r.empty && <Button kind="main" onClick={() => go('list')}>{t('list.add_items')}</Button>}
      </div>
      {!r.empty && optional.length > 0 && (
        <div class="card" data-optional>
          <span class="small">{t('send.optional')}</span>
          <div class="list">
            {optional.map(([line, fix]) => <button key={line} class="rowlink" onClick={fix}><span class="grow">{line}</span></button>)}
          </div>
        </div>
      )}
      <button class="card rowcard" data-card="letter" onClick={() => go('letter')}><strong>{t('send.letter')}</strong><span class="small">{letter ? (letter.builtin ? t('letter.standard') : t('letter.title')) : t('letter.write')}</span></button>
      <button class="card rowcard" data-card="export" onClick={() => go('export')}><strong>{t('send.export')}</strong><span class="small">{t('send.export_kinds')}</span></button>
      <button class="card rowcard" data-card="offer" onClick={() => go('offer')}><strong>{t('send.offer')}</strong><span class="small">{t('offer.empty')}</span></button>
    </section>
  );
}
