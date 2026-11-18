// Shared UI parts: words, buttons, chips, sheets, fields, the high water line.
import type { ComponentChildren, JSX, ButtonHTMLAttributes } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { createPortal } from 'preact/compat';
import strings from '@shared/tables/strings.en.json';
import { fill } from '@shared/logic/fill';

const S = strings as Record<string, string>;

/** A string by key, with {name} slots filled. A missing key shows the key, so a test can find it. */
export function t(key: string, vars: Record<string, string | number> = {}): string {
  const s = S[key] ?? key;
  return fill(s, vars);
}

type BtnProps = Omit<ButtonHTMLAttributes<HTMLButtonElement>, 'type'> & { kind?: 'main' | 'second' | 'danger'; wide?: boolean; small?: boolean; disabled?: boolean; type?: 'button' | 'submit' };
export function Button({ kind = 'second', wide, small, class: cls, children, type = 'button', ...rest }: BtnProps) {
  const c = ['btn', kind === 'main' ? 'main' : kind === 'danger' ? 'danger' : '', wide ? 'wide' : '', small ? 'small-btn' : '', cls ?? ''].filter(Boolean).join(' ');
  return <button type={type} class={c} {...rest}>{children}</button>;
}

/** Status pill: a coloured dot and its words, before a title. Never colour alone: the words say the state. */
export function StatusPill({ tone, children }: { tone: 'ok' | 'wait' | 'error' | 'plain'; children: ComponentChildren }) {
  return <span class={`status-pill ${tone}`} data-status={tone}><span class="dot" aria-hidden="true" />{children}</span>;
}

/** Money rows: the label left, the amount right in the mono font; a total row after a rule, in bold. */
export function PriceRows({ rows, total }: { rows: Array<[string, string]>; total?: [string, string] }) {
  return (
    <dl class="price-rows">
      {rows.map(([label, amount]) => <div class="pr" key={label}><dt>{label}</dt><dd class="mono">{amount}</dd></div>)}
      {total && <div class="pr total" data-total-row><dt>{total[0]}</dt><dd class="mono">{total[1]}</dd></div>}
    </dl>
  );
}

/** The one next step of a form: full width, last on the screen, clear of the safe area. */
export function BottomAction({ children }: { children: ComponentChildren }) {
  return <div class="bottom-action" data-bottom-action>{children}</div>;
}

export type ChipSource = 'device' | 'cloud' | 'unknown' | null | undefined;
/** The source chip: set from the answer's reported source only (3a). Typed and built in values show none. */
export function SourceChip({ source }: { source: ChipSource }) {
  if (!source) return null;
  if (source === 'device') return <span class="chip device" data-chip="device">{t('chip.device')}</span>;
  if (source === 'cloud') return <span class="chip cloud" data-chip="cloud">{t('chip.cloud')}</span>;
  return <span class="chip plain" data-chip="unknown">{t('chip.unknown')}</span>;
}

/** One wavy line: a sine curve 3 high, 48 long per wave. */
export function Waterline({ moving = false, wide = false, color = 'var(--main)' }: { moving?: boolean; wide?: boolean; color?: string }) {
  let d = 'M0 4';
  for (let i = 0; i < 10; i++) d += ' q12 -3 24 0 t24 0';
  return (
    <svg class={wide ? 'waterline wide' : 'waterline'} viewBox="0 0 480 8" preserveAspectRatio="none" aria-hidden="true">
      <path class={moving ? 'waterline-anim' : ''} d={d} fill="none" stroke={color} stroke-width="2" vector-effect="non-scaling-stroke" />
    </svg>
  );
}

export function Reading({ word = 'common.reading', onStop }: { word?: string; onStop?: () => void }) {
  return (
    <div class="card" role="status" aria-live="polite">
      <strong>{t(word)}</strong>
      <Waterline moving wide />
      {onStop && <Button onClick={onStop}>{t('common.stop')}</Button>}
    </div>
  );
}

let open = 0;
export function Sheet({ title, onClose, children, label, screen }: { title: string; onClose?: () => void; children: ComponentChildren; label?: string; screen?: string }) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    // While a sheet is open the screen behind it is inert: it cannot be clicked, focused or read out.
    open += 1;
    document.querySelector('.shell')?.setAttribute('inert', '');
    const prev = document.activeElement as HTMLElement | null;
    ref.current?.querySelector<HTMLElement>('input, select, textarea, button')?.focus();
    const key = (e: KeyboardEvent) => { if (e.key === 'Escape' && onClose) onClose(); };
    window.addEventListener('keydown', key);
    return () => {
      window.removeEventListener('keydown', key);
      open -= 1;
      if (open === 0) document.querySelector('.shell')?.removeAttribute('inert');
      prev?.focus?.();
    };
  }, []);
  return createPortal(
    <div class="scrim" onClick={(e) => { if (e.target === e.currentTarget && onClose) onClose(); }}>
      <div class="sheet" role="dialog" aria-modal="true" aria-label={label ?? title} data-screen={screen} ref={ref}>
        <div class="sheet-head">
          <h2 class="title">{title}</h2>
          {onClose && <Button small onClick={onClose}>{t('common.close')}</Button>}
        </div>
        {/* Only the body scrolls, so the sheet's own padding stays clear at the bottom edge. */}
        <div class="sheet-body">{children}</div>
      </div>
    </div>
  , document.body);
}

export function Field({ label, error, children, id, hint }: { label: string; error?: string | null; children: ComponentChildren; id: string; hint?: string }) {
  return (
    <div class="field">
      <label for={id}>{label}</label>
      {children}
      {hint && <span class="small">{hint}</span>}
      {error && <span class="err" id={`${id}-err`} role="alert">{error}</span>}
    </div>
  );
}

export function Seg<T extends string>({ options, value, onChange, label }: { options: Array<[T, string]>; value: T | null; onChange: (v: T) => void; label: string }) {
  return (
    <div class="seg" role="group" aria-label={label}>
      {options.map(([v, l]) => (
        <Button key={v} aria-pressed={value === v ? 'true' : 'false'} onClick={() => onChange(v)}>{l}</Button>
      ))}
    </div>
  );
}

export function Empty({ art, line, children }: { art: JSX.Element; line: string; children?: ComponentChildren }) {
  return (
    <div class="card center">
      {art}
      <p class="flush">{line}</p>
      {children}
    </div>
  );
}

export function Toast({ text, action, onAction, onDone, ms = 10000 }: { text: string; action?: string; onAction?: () => void; onDone: () => void; ms?: number }) {
  useEffect(() => { const h = setTimeout(onDone, ms); return () => clearTimeout(h); }, [text]);
  // Outside the shell, so its button still works while a sheet makes the shell inert; above an open sheet it moves to the top.
  return createPortal(
    <div class="toast" role="status">
      <span class="grow">{text}</span>
      {action && <Button small onClick={() => { onAction?.(); onDone(); }}>{action}</Button>}
    </div>,
    document.body,
  );
}
