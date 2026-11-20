// Hash routes. Each screen and sheet has its own route, so the layout gate and tests can open it directly.
import { useEffect, useState } from 'preact/hooks';

export interface Route { name: string; id?: string; q: URLSearchParams }

export function parse(hash: string): Route {
  const [path, query = ''] = hash.replace(/^#\/?/, '').split('?');
  const [name = '', id] = (path ?? '').split('/');
  return { name: name || 'list', id, q: new URLSearchParams(query) };
}

export function go(path: string, replace = false) {
  const h = `#/${path.replace(/^#?\/?/, '')}`;
  if (replace) history.replaceState(null, '', h);
  else location.hash = h;
  if (replace) window.dispatchEvent(new HashChangeEvent('hashchange'));
}

/** Back returns to a named screen, so it always lands on the tab root it came from (3b). */
export const back = (to: string) => go(to);

export function useRoute(): Route {
  const [r, setR] = useState(parse(location.hash));
  useEffect(() => {
    const on = () => { setR(parse(location.hash)); window.scrollTo(0, 0); };
    window.addEventListener('hashchange', on);
    return () => window.removeEventListener('hashchange', on);
  }, []);
  return r;
}

/** The tab root a route belongs to. */
export function tabOf(name: string): 'list' | 'policy' | 'send' | 'more' {
  if (['policy', 'page', 'booklet', 'card'].includes(name)) return 'policy';
  if (['send', 'letter', 'export', 'offer'].includes(name)) return 'send';
  if (['more', 'model', 'up', 'ledger', 'about'].includes(name)) return 'more';
  return 'list';
}

/**
 * Where the app must go for the saved list, or null to stay. No claim: the tour, then Setup. A saved claim: never the
 * tour or Setup again (Back or an old link could reach them, and Setup would make a second claim).
 */
export function routeFor(o: { hasClaim: boolean; tourDone: boolean; route: string }): string | null {
  if (o.hasClaim) return o.route === 'tour' || o.route === 'setup' ? 'list' : null;
  if (['tour', 'setup', 'about'].includes(o.route)) return null;
  return o.tourDone ? 'setup' : 'tour';
}
