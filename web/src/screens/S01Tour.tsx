// S1 Tour: three cards, first run only.
import { useEffect, useState } from 'preact/hooks';
import { t, Button } from '../ui/parts';
import { WetRoom, PhotoRows, TwoBoxes } from '../ui/art';
import { app, useApp, savePrefs } from '../app/core';
import { go } from '../app/route';

export function Tour() {
  const s = useApp();
  const [n, setN] = useState(0);
  useEffect(() => { app.telemetry.log('tour_start', { skipped: '0' }); }, []);
  const hasModel = s.gate.kind === 'available' || s.gate.kind === 'downloadable' || s.gate.kind === 'downloading';
  const cards = [
    { art: <WetRoom />, title: t('tour.1.title'), line: t('tour.1.line') },
    { art: <PhotoRows device={hasModel} />, title: t('tour.2.title'), line: hasModel ? t('tour.2.line_model') : t('tour.2.line_none') },
    { art: <TwoBoxes />, title: t('tour.3.title'), line: t('tour.3.line') },
  ];
  const finish = async () => { await savePrefs({ tour_done: true }); app.telemetry.log('tour_end', { skipped: n < 2 ? '1' : '0' }); go('setup'); };
  const c = cards[n]!;
  let x0 = 0;
  return (
    <section class="tour" data-screen="S1" onTouchStart={(e) => { x0 = e.touches[0]!.clientX; }}
      onTouchEnd={(e) => { const dx = e.changedTouches[0]!.clientX - x0; if (dx < -50 && n < 2) setN(n + 1); if (dx > 50 && n > 0) setN(n - 1); }}>
      <div class="row-btns" style={{ justifyContent: 'flex-end' }}><Button small onClick={finish} style={{ flex: '0 0 auto' }}>{t('common.skip')}</Button></div>
      <div class="card" style={{ alignItems: 'center', textAlign: 'center' }}>
        {c.art}
        <h1 class="title" style={{ margin: 0 }}>{c.title}</h1>
        <p style={{ margin: 0 }}>{c.line}</p>
      </div>
      <div class="dots" aria-label={`${n + 1} / 3`}>{cards.map((_, i) => <span key={i} class={i === n ? 'dot on' : 'dot'} />)}</div>
      {n < 2 ? <Button kind="main" wide onClick={() => setN(n + 1)}>{t('common.next')}</Button> : <Button kind="main" wide onClick={finish}>{t('common.start')}</Button>}
    </section>
  );
}
