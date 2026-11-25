// The frame shared by every app (redesign of 24 Nov 2026): icons, the status chips, the two-row header (Back or the
// app name with the chips, then the large title), the tab bar with icons, and list rows. Words come from strings;
// nothing here changes what a screen does, only where things sit.
import type { ComponentChildren } from 'preact';
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import { useApp } from '../app/core';
import { go } from '../app/route';
import { t } from '../app/strings';
import { useBarHeight, useLoose, useFitWord, useFitLine } from './fit';
import { Waterline } from './parts';
import { ICONS } from './icons.gen';
import appInfo from '@shared/tables/app.json';

const paths = ICONS as Record<string, string>;

/** A Material Symbols icon from the app's own table (icons.gen.ts, made by tools/icons.mjs). Never alone: a word sits beside it. */
export function Icon({ name, fill = false, class: cls }: { name: string; fill?: boolean; class?: string }) {
  const d = (fill && paths[`${name}-fill`]) || paths[name];
  if (!d) return null;
  return (
    <svg class={cls ? `icon ${cls}` : 'icon'} viewBox="0 -960 960 960" aria-hidden="true" focusable="false" data-icon={name}>
      <path d={d} fill="currentColor" />
    </svg>
  );
}

/** The two status chips (signal and sync), each an icon and a word. Used in the header and in a sheet's head. */
export function StatusChips() {
  const s = useApp();
  const local = !s.consent.sync_on || s.account === 'none';
  const waiting = s.waiting > 0 && (s.consent.sync_on || !local);
  const syncWord = waiting ? t('chip.waiting', { n: s.waiting }) : local ? t('chip.saved_here') : t('chip.synced');
  const syncIcon = waiting ? 'hourglass_empty' : local ? 'check_circle' : 'cloud_done';
  return (
    <div class="strip">
      {/* Highwater List's board draws one chip, the sync one: the signal chip shows only when there is no signal. */}
      {!s.online && <span class="chip-hit">
        <span class="chip wait" data-chip="signal">
          <Icon name="wifi_off" /><span class="chip-label">{t('chip.offline')}</span>
        </span>
      </span>}
      <button class="chip-hit" data-chip="sync" onClick={() => go('ledger')}>
        <span class={`chip ${waiting ? 'wait' : 'plain'}`}><Icon name={syncIcon} /><span class="chip-label">{syncWord}</span></span>
      </button>
    </div>
  );
}

/** What a screen puts in the header: its title, and Back (or Close) when it has one. */
export type Head = { title: string; back?: () => void; backWord?: 'back' | 'close' | 'done'; task?: boolean };
let current: Head | null = null;
const listeners = new Set<() => void>();
function setHead(next: Head | null) { current = next; listeners.forEach((l) => l()); }
function useHeadValue() {
  const [, bump] = useState(0);
  useEffect(() => { const l = () => bump((n) => n + 1); listeners.add(l); return () => { listeners.delete(l); }; }, []);
  return current;
}

/**
 * A screen's head: the large title (header row 2) where it stands, first in the screen, and Back (or Close) in the
 * header's first row, in place of the app name. Render it once per screen.
 */
export function ScreenHead(head: Head) {
  const latest = useRef(head);
  latest.current = head;
  const stable = useRef<Head>({ title: head.title, backWord: head.backWord, back: head.back && (() => latest.current.back?.()) });
  useLayoutEffect(() => {
    stable.current = { title: head.title, backWord: head.backWord, back: head.back && (() => latest.current.back?.()) };
    setHead(stable.current);
  }, [head.title, head.backWord, !!head.back]);
  useLayoutEffect(() => () => { if (current === stable.current) setHead(null); }, []);
  const fit = useFitWord<HTMLHeadingElement>();
  return <h1 class="head-title" data-head-title data-task={head.task ? '' : undefined} ref={fit}>{head.title}</h1>;
}

/** Back or Close: an icon and the word, a 44 high target. */
// Done (a check) is a screen's own word for leaving a task it finished, as the board draws it on Prices.
export function BackButton({ onClick, word = 'back' }: { onClick: () => void; word?: 'back' | 'close' | 'done' }) {
  return (
    <button class="head-back" data-head-back onClick={onClick}>
      <Icon name={word === 'close' ? 'close' : word === 'done' ? 'check' : 'arrow_back'} />
      <span>{t(word === 'close' ? 'common.close' : word === 'done' ? 'common.done' : 'common.back')}</span>
    </button>
  );
}

/** Header row 1: Back (or the app icon and name) at the left, the status chips at the right; they wrap when there is no room. */
export function TopBar() {
  const head = useHeadValue();
  const top = useLoose<HTMLElement>(1 / 5);
  const fitName = useFitLine<HTMLSpanElement>();
  return (
    <header class="topbar" ref={top}>
      {head?.back ? <BackButton onClick={head.back} word={head.backWord} /> : (
        <div class="mark" aria-label={appInfo.app_name}>
          <span class="mark-row"><img class="app-icon" src="/icon.svg" alt="" /><span class="mark-name" ref={fitName}>{appInfo.app_name}</span></span>
          <Waterline />
        </div>
      )}
      <StatusChips />
    </header>
  );
}

export type Tab = { key: string; label: string; icon: string };

/** Icon over label; one row at normal text, two columns at 200%. The active tab has the filled icon and a tint. */
export function TabBar({ tabs, current: active }: { tabs: Tab[]; current: string }) {
  const bar = useBarHeight<HTMLElement>('--tab-h');
  return (
    <nav class="tabbar" ref={bar} aria-label={t('nav.tabs')}>
      {tabs.map(({ key, label, icon }) => (
        <button key={key} class="tab" aria-current={active === key ? 'page' : undefined} onClick={() => go(key)}>
          <Icon name={icon} fill={active === key} /><span class="tab-label">{t(label)}</span>
        </button>
      ))}
    </nav>
  );
}

/** Rows in one card, divided by a hairline. */
export function ListCard({ children, label }: { children: ComponentChildren; label?: string }) {
  return <div class="list-card" role="list" aria-label={label}>{children}</div>;
}

/**
 * One row: an optional lead icon, the name (and a second line), the value and a chevron at the right.
 * The value drops under the name when there is no room.
 */
export function ListRow({ name, sub, value, lead, leadClass, onClick, chevron = !!onClick, data, disabled }: {
  name: ComponentChildren; sub?: ComponentChildren; value?: ComponentChildren; lead?: string; leadClass?: string;
  onClick?: () => void; chevron?: boolean; data?: string; disabled?: boolean;
}) {
  const inner = (
    <>
      {lead && <Icon name={lead} class={leadClass ? `row-lead ${leadClass}` : 'row-lead'} />}
      <span class="row-body">
        <span class="row-text">
          <span class="row-name">{name}</span>
          {sub !== undefined && <span class="row-sub">{sub}</span>}
        </span>
        {value !== undefined && <span class="row-value">{value}</span>}
      </span>
      {chevron && <Icon name="chevron_right" class="row-chevron" />}
    </>
  );
  return (
    <div role="listitem" class="list-item">
      {onClick ? <button class="list-row" onClick={onClick} data-row={data} disabled={disabled}>{inner}</button> : <div class="list-row" data-row={data}>{inner}</div>}
    </div>
  );
}
