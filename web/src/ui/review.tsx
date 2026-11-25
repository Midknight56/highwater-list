// The review form for proposed rows (S5 step 3, S6): name in place, a quantity stepper, category, Keep and Drop.
import labels from '@shared/tables/labels.json';
import { t, Select, Button, Sheet, SourceChip, type ChipSource } from './parts';

export interface Proposal { key: string; name: string; qty: number; cat: string; age_years?: number | null; room_id?: string | null; original_words?: string; side: ChipSource; state: 'open' | 'kept' | 'dropped' }

export function ReviewRows({ rows, onChange, onKeep, onDrop, withAge }: {
  rows: Proposal[]; withAge?: boolean;
  onChange: (key: string, patch: Partial<Proposal>) => void; onKeep: (key: string) => void; onDrop: (key: string) => void;
}) {
  return (
    <div class="list" role="list">
      {rows.filter((r) => r.state === 'open').map((r) => (
        <div key={r.key} role="listitem" class="card proposal" data-proposal={r.name}>
          <div class="row-line wrap">
            <input class="input grow name-cell" aria-label={t('item.name')} maxLength={80} value={r.name} onInput={(e) => onChange(r.key, { name: e.currentTarget.value })} />
            <SourceChip source={r.side} />
          </div>
          <div class="row-line wrap">
            <div class="stepper" role="group" aria-label={t('item.qty')}>
              <Button small aria-label="-1" disabled={r.qty <= 1} onClick={() => onChange(r.key, { qty: Math.max(1, r.qty - 1) })}>-</Button>
              <span class="mono" aria-live="polite">{r.qty}</span>
              <Button small aria-label="+1" disabled={r.qty >= 999} onClick={() => onChange(r.key, { qty: Math.min(999, r.qty + 1) })}>+</Button>
            </div>
            <div class="grow list-cell"><Select aria-label={t('item.category')} value={r.cat} onChange={(e) => onChange(r.key, { cat: e.currentTarget.value })}>
              {Object.entries(labels.category).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </Select></div>
            {withAge && (
              <input class="input age" type="number" inputMode="numeric" min={0} max={99} aria-label={t('line.age')} placeholder={t('line.age')} value={r.age_years ?? ''}
                onInput={(e) => { const v = e.currentTarget.value; onChange(r.key, { age_years: v === '' ? null : Math.max(0, Math.min(99, Math.floor(Number(v)))) }); }} />
            )}
          </div>
          {r.original_words && <span class="small">{t('line.original')}: {r.original_words}</span>}
          <div class="row-btns">
            <Button kind="main" disabled={!r.name.trim()} onClick={() => onKeep(r.key)}>{t('common.keep')}</Button>
            <Button onClick={() => onDrop(r.key)}>{t('common.drop')}</Button>
          </div>
        </div>
      ))}
    </div>
  );
}

/** "What happened to these items?" A confirmed row always has a damage state (the rules refuse one without). */
export function DamageSheet({ onPick, onClose }: { onPick: (d: 'damaged' | 'destroyed' | 'missing') => void; onClose: () => void }) {
  return (
    <Sheet title={t('photo.what_happened')} onClose={onClose}>
      <div class="seg col" data-damage-sheet>
        {(['damaged', 'destroyed', 'missing'] as const).map((d) => <Button key={d} onClick={() => onPick(d)}>{labels.damage_state[d]}</Button>)}
      </div>
    </Sheet>
  );
}
