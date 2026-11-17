// Reads breakpoints from tokens.css, so screens hold no sizes of their own.
import { useEffect, useState } from 'preact/hooks';

export function themeValue(name: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

/** "wide" is the desktop layout (two panes, the left rail). "narrow" is the smallest phones. */
export function mediaQuery(kind: 'wide' | 'narrow'): string {
  return kind === 'wide' ? `(width >= ${themeValue('--bp-wide')})` : `(width < ${themeValue('--bp-narrow')})`;
}

export function matches(kind: 'wide' | 'narrow'): boolean {
  return window.matchMedia(mediaQuery(kind)).matches;
}

export function useMedia(kind: 'wide' | 'narrow'): boolean {
  const [on, setOn] = useState(() => matches(kind));
  useEffect(() => {
    const m = window.matchMedia(mediaQuery(kind));
    const ch = () => setOn(m.matches);
    m.addEventListener('change', ch);
    return () => m.removeEventListener('change', ch);
  }, [kind]);
  return on;
}
