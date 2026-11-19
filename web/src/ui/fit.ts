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

/** The room kept under the page for a fixed bottom bar (`--tab-h`) is its measured height; none for the left rail. */
export function useBarHeight<T extends HTMLElement>(name: string) {
  const stop = useRef<(() => void) | null>(null);
  return useCallback((el: T | null) => {
    stop.current?.();
    stop.current = null;
    const root = document.documentElement;
    if (!el) { root.style.removeProperty(name); return; }
    const off = watch(el, () => {
      const cs = getComputedStyle(el);
      if (cs.position !== 'fixed') root.style.removeProperty(name);
      else if (cs.display === 'none') root.style.setProperty(name, '0rem');
      else root.style.setProperty(name, `${Math.ceil(el.getBoundingClientRect().height)}px`);
    });
    stop.current = () => { off(); root.style.removeProperty(name); };
  }, [name]);
}
