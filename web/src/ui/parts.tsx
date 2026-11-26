// Shared UI parts: words, buttons, chips, sheets, fields, the accent line.
import type { ComponentChildren, JSX, ButtonHTMLAttributes, SelectHTMLAttributes } from 'preact';
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import { createPortal } from 'preact/compat';
import { t } from '../app/strings';
import { BackButton, Icon, StatusChips } from './frame';
import { useBarHeight, useFitWord } from './fit';
export { t };

// A long name made of parts (a model name) may break after a hyphen that touches a letter; a date stays whole.
const nameBreak = /(?<=\p{L}-)(?=[^-])|(?<=[^-]-)(?=\p{L})/u;

export function WholeWords({ text }: { text: string }) {
  return <>{text.split(/(\s+)/u).map((word) => /\S/u.test(word)
    ? word.split(nameBreak).map((part, i) => <>{i > 0 && <wbr />}<span class="whole-word">{part}</span></>)
    : word)}</>;
}

type BtnProps = Omit<ButtonHTMLAttributes<HTMLButtonElement>, 'type'> & { kind?: 'main' | 'second' | 'danger'; wide?: boolean; small?: boolean; disabled?: boolean; type?: 'button' | 'submit' };
export function Button({ kind = 'second', wide, small, class: cls, children, type = 'button', ...rest }: BtnProps) {
  const c = ['btn', kind === 'main' ? 'main' : kind === 'danger' ? 'danger' : '', wide ? 'wide' : '', small ? 'small-btn' : '', cls ?? ''].filter(Boolean).join(' ');
  return <button type={type} class={c} {...rest}>{children}</button>;
}

/** Status pill: a coloured dot and its words, before a title. Never colour alone: the words say the state. */
export function StatusPill({ tone, children }: { tone: 'ok' | 'wait' | 'error' | 'plain'; children: ComponentChildren }) {
  // The state shows as an icon and its words (the dot was almost invisible): check, hourglass or error.
  const icon = tone === 'ok' ? 'check_circle' : tone === 'wait' ? 'hourglass_empty' : tone === 'error' ? 'error' : null;
  return <span class={`status-pill ${tone}`} data-status={tone}>{icon ? <Icon name={icon} /> : <span class="dot" aria-hidden="true" />}{children}</span>;
}

/**
 * The next step of a task screen (form, review, sign), pinned in a bar at the bottom; the tab bar hides while it shows.
 * Its measured height (--act-h) is kept free under the page, so it covers nothing.
 */
export function BottomAction({ children }: { children: ComponentChildren }) {
  const bar = useBarHeight<HTMLDivElement>('--act-h');
  return <div class="bottom-action" data-bottom-action ref={bar}>{children}</div>;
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
export function Sheet({ title, onClose, children, footer, label, screen }: { title: string; onClose?: () => void; children: ComponentChildren; footer?: ComponentChildren; label?: string; screen?: string }) {
  const ref = useRef<HTMLDivElement>(null);
  const fitTitle = useFitWord<HTMLHeadingElement>();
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
        {/* Two rows, as a screen's header: Close with the status chips, then the title. */}
        <div class="sheet-head">
          <div class="sheet-row">
            {onClose ? <BackButton word="close" onClick={onClose} /> : <span />}
            <StatusChips />
          </div>
          <h2 class="title head-title" ref={fitTitle}>{title}</h2>
        </div>
        {/* Only the body scrolls, so the sheet's own padding stays clear at the bottom edge. */}
        <div class="sheet-body">{children}</div>
        {footer && <div class="sheet-footer">{footer}</div>}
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
        <Button key={v} aria-pressed={value === v ? 'true' : 'false'} onClick={() => onChange(v)}>{value === v && <Icon name="check" />}{l}</Button>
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
  // A message belongs to the screen it speaks on: another screen takes it away, so it never sits over that screen's
  // controls. A message made on the way to a screen is first drawn there, so it stays.
  useEffect(() => {
    const screen = () => location.hash.split('?')[0];
    const shownOn = screen();
    const check = () => { if (screen() !== shownOn) onDone(); };
    window.addEventListener('hashchange', check);
    return () => window.removeEventListener('hashchange', check);
  }, [text]);
  // On a phone it sits above whatever is pinned at the bottom (the tabs, the add bar, a pinned step), never on it.
  const box = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const place = () => {
      const el = box.current;
      if (!el) return;
      el.style.removeProperty('--toast-bottom');
      const tops = [...document.querySelectorAll('.tabbar, .addbar, .bottom-action')]
        .map((bar) => bar.getBoundingClientRect())
        .filter((r) => r.height > 0 && r.top < window.innerHeight && r.bottom >= window.innerHeight - 2)
        .map((r) => r.top);
      // A variable, not the bottom itself: with a sheet open, or on a wide screen, the style sheet puts it at the top.
      if (tops.length) el.style.setProperty('--toast-bottom', `${Math.ceil(window.innerHeight - Math.min(...tops)) + 8}px`);
    };
    place();
    const next = requestAnimationFrame(place);
    window.addEventListener('resize', place);
    window.addEventListener('scroll', place, { passive: true });
    return () => { cancelAnimationFrame(next); window.removeEventListener('resize', place); window.removeEventListener('scroll', place); };
  });
  // Outside the shell, so its button still works while a sheet makes the shell inert; above an open sheet it moves to the top.
  return createPortal(
    <div class="toast" role="status" ref={box}>
      <span class="grow">{text}</span>
      {action && <Button small onClick={() => { onAction?.(); onDone(); }}>{action}</Button>}
    </div>,
    document.body,
  );
}

/** The chosen words of the drop down beside it, shown in full when its box is too narrow for them (a native list never
 *  wraps). Hidden while they fit. */
function WholeChoice() {
  const own = useRef<HTMLSpanElement>(null);
  const [cut, setCut] = useState('');
  const select = () => own.current?.parentElement?.querySelector('select') ?? null;
  const fit = () => {
    const el = select();
    const ctx = el && document.createElement('canvas').getContext('2d');
    if (!el || !ctx) return;
    const cs = getComputedStyle(el);
    const words = el.selectedOptions[0]?.text.trim() ?? '';
    ctx.font = `${cs.fontWeight} ${cs.fontSize} ${cs.fontFamily}`;
    const room = el.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
    setCut(room > 0 && ctx.measureText(words).width > room + 1 ? words : '');
  };
  // After every draw (the choice or its list may have changed), and whenever the box or the text size changes.
  useLayoutEffect(fit);
  useEffect(() => {
    const el = select();
    if (!el) return;
    const ro = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(fit);
    ro?.observe(el);
    el.addEventListener('change', fit);
    window.addEventListener('resize', fit);
    void document.fonts?.ready.then(fit);
    return () => { ro?.disconnect(); el.removeEventListener('change', fit); window.removeEventListener('resize', fit); };
  }, []);
  return <span ref={own} class="select-whole" aria-hidden="true" hidden={!cut} {...(cut ? { 'data-select-whole': true } : {})}>{cut}</span>;
}

/** A select with the kit's down arrow in place of the browser's; it takes every attribute a select takes. A choice too
 *  long for the box shows in full under it, at the person's own text size. */
export function Select({ children, ...props }: SelectHTMLAttributes<HTMLSelectElement>) {
  return <span class="select-wrap"><select {...props} class="input">{children}</select><Icon name="keyboard_arrow_down" /><WholeChoice /></span>;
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
