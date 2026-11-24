// Spec A 4173-style reach at 320 px with the largest text and the keyboard open (web/tests/e2e/reach-320.mjs).
// Two callback refs (Preact calls them with the element when it shows and with null when it goes).
import { useCallback, useRef } from 'preact/hooks';

function watch(el: HTMLElement, fit: () => void) {
  const ro = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(fit);
  ro?.observe(el);
  window.addEventListener('resize', fit);
  window.visualViewport?.addEventListener('resize', fit);
  fit();
  return () => { ro?.disconnect(); window.removeEventListener('resize', fit); window.visualViewport?.removeEventListener('resize', fit); };
}

/**
 * A sticky bar higher than `share` of the screen gets the class "loose" and scrolls with the page, so it covers nothing.
 * `less` names a CSS length the bar keeps inside itself for another bar (the add bar keeps --tab-h): it is not counted.
 */
export function useLoose<T extends HTMLElement>(share: number, less?: string) {
  const stop = useRef<(() => void) | null>(null);
  return useCallback((el: T | null) => {
    stop.current?.();
    stop.current = null;
    if (!el) return;
    stop.current = watch(el, () => {
      const screenH = window.visualViewport?.height ?? window.innerHeight;
      const kept = less ? parseFloat(getComputedStyle(document.documentElement).getPropertyValue(less)) || 0 : 0;
      el.classList.toggle('loose', el.getBoundingClientRect().height - kept > screenH * share);
    });
  }, [share, less]);
}

/**
 * The space kept under the page for a fixed bottom bar (`--tab-h`) is its measured height; none for the left rail.
 * `<name>-space` keeps the last height the bar had on screen, also while a field in use hides it: the tap on the page's
 * last button takes the focus off the field and the bar comes back at once, so the button must already sit above it.
 */
export function useBarHeight<T extends HTMLElement>(name: string) {
  const stop = useRef<(() => void) | null>(null);
  return useCallback((el: T | null) => {
    stop.current?.();
    stop.current = null;
    const root = document.documentElement;
    const space = `${name}-space`;
    const clear = () => { root.style.removeProperty(name); root.style.removeProperty(space); };
    if (!el) { clear(); return; }
    const off = watch(el, () => {
      const cs = getComputedStyle(el);
      if (cs.position !== 'fixed') clear();
      else if (cs.display === 'none') root.style.setProperty(name, '0rem');
      else {
        const h = `${Math.ceil(el.getBoundingClientRect().height)}px`;
        root.style.setProperty(name, h);
        root.style.setProperty(space, h);
      }
    });
    stop.current = () => { off(); clear(); };
  }, [name]);
}

/**
 * A title never breaks inside a word: when its longest word is wider than its box (a long word at 320 px with the
 * largest text), its text size goes down until that word fits. Two words may still wrap between them.
 */
export function useFitWord<T extends HTMLElement>() {
  const stop = useRef<(() => void) | null>(null);
  return useCallback((el: T | null) => {
    stop.current?.();
    stop.current = null;
    if (!el) return;
    const ctx = document.createElement('canvas').getContext('2d');
    stop.current = watch(el, () => {
      if (!ctx) return;
      const cs = getComputedStyle(el);
      const size = parseFloat(cs.fontSize);
      ctx.font = `${cs.fontWeight} ${size}px ${cs.fontFamily}`;
      // Measure the letters as drawn: capitals (text-transform) are wider than the text, and letter spacing adds to each.
      const raw = el.textContent ?? '';
      const shown = cs.textTransform === 'uppercase' ? raw.toUpperCase() : cs.textTransform === 'lowercase' ? raw.toLowerCase() : raw;
      const spacing = parseFloat(cs.letterSpacing) || 0;
      const longest = Math.max(0, ...shown.split(/\s+/).map((w) => ctx.measureText(w).width + spacing * w.length));
      const room = el.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
      if (longest > room && room > 0) el.style.setProperty('font-size', `${Math.floor(size * room / longest * 0.98)}px`, 'important');
    });
  }, []);
}
