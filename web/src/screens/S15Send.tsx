// S15 Send: the ready check (6i) with a link to each fix, then Letter, Export and Offer check.
import { useEffect, useState } from 'preact/hooks';
import { readyCheck } from '@shared/logic/readyCheck';
import { t, Button } from '../ui/parts';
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
  if (r.pairs) fixes.push([`${t('list.check_doubles')} (${r.pairs})`, () => go('doubles')]);
  if (noState) fixes.push([t('send.no_state', { n: noState }), () => { const i = s.snap.items.find((x) => x.confirmed && !x.damage_state); if (i) go(`item/${i.id}`); }]);
  if (!s.personal?.policy_number && letter) fixes.push([t('send.policy_number'), () => go('page')]);
  return (
    <section data-screen="S15" class="stack">
      <h1 class="title">{t('tab.send')}</h1>
      <div class="card" data-ready={r.ready ? 'yes' : 'no'}>
        {r.empty ? <strong>{t('send.add_first')}</strong> : r.ready && fixes.length === 0 ? <strong>{t('send.ready')}</strong> : (
          <div class="list">
            {fixes.map(([line, fix]) => <button key={line} class="rowlink" onClick={fix}><span class="grow">{line}</span></button>)}
          </div>
        )}
        {r.empty && <Button kind="main" onClick={() => go('list')}>{t('list.add_items')}</Button>}
      </div>
      <button class="card rowcard" data-card="letter" onClick={() => go('letter')}><strong>{t('send.letter')}</strong><span class="small">{letter ? (letter.builtin ? t('letter.standard') : t('letter.title')) : t('letter.write')}</span></button>
      <button class="card rowcard" data-card="export" onClick={() => go('export')}><strong>{t('send.export')}</strong><span class="small">PDF, CSV</span></button>
      <button class="card rowcard" data-card="offer" onClick={() => go('offer')}><strong>{t('send.offer')}</strong><span class="small">{t('offer.empty')}</span></button>
    </section>
  );
}
