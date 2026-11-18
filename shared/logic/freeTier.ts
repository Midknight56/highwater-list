// How many booklet reads the free cloud allows in a day, worked out from the numbers read for this project.
//
// Free daily requests per model for project highwater-list, read 17 Nov 2026 about 4:39 PM (UTC -05:00) from the
// Service Usage API (`generate_content_free_tier_requests`, each bucket's effectiveLimit). Receipt:
// docs/receipts/free-tier.md. The limits are for the whole project: every judge, the film and our tests share them.
// They reset at midnight Pacific time. Past a limit the answer is HTTP 429 and nothing is billed.
export const FREE_DAILY_REQUESTS = {
  'gemini-3.5-flash-lite': 500,
  'gemini-4-hydrogen': 20,
  'gemini-3.8-flash': 20,
} as const;
export type FreeModel = keyof typeof FREE_DAILY_REQUESTS;

/** Remote Config `cloud_models_heavy`, in order: the booklet (F4) list. */
export const HEAVY_LIST: readonly FreeModel[] = ['gemini-3.5-flash-lite', 'gemini-4-hydrogen', 'gemini-3.8-flash'];
/** Remote Config `cloud_models_light`, in order: F8 prices, F1 crops, the text fallbacks. */
export const LIGHT_LIST: readonly FreeModel[] = ['gemini-3.5-flash-lite', 'gemini-3.8-flash'];

/** F4 sends one request per part of at most 20 selected pages (16.A6, decision 44). */
export const BOOKLET_PART_PAGES = 20;

/** Requests one booklet read takes: one per part of 20 pages. The 3 page walkthrough booklet takes 1; 60 pages take 4
 *  (parts share one page of overlap, so 60 pages are 20 + 20 + 20 + 3, see pdfPages.parts). */
export const requestsPerBooklet = (pages: number) => (pages <= 0 ? 0 : 1 + Math.ceil(Math.max(0, pages - BOOKLET_PART_PAGES) / (BOOKLET_PART_PAGES - 1)));

/** The heavy list's daily requests: 500 + 20 + 20 = 540 for the whole project. */
export const HEAVY_DAILY_REQUESTS = HEAVY_LIST.reduce((n, m) => n + FREE_DAILY_REQUESTS[m], 0);

/** Requests a day only the booklet can use: the heavy names that are not on the light list (gemini-4-hydrogen, 20).
 *  gemini-3.8-flash (20) is on both lists and gemini-3.5-flash-lite (500) too, so prices, crops and text fallbacks
 *  can spend those first. */
export const BOOKLET_ONLY_DAILY_REQUESTS = HEAVY_LIST.filter((m) => !LIGHT_LIST.includes(m)).reduce((n, m) => n + FREE_DAILY_REQUESTS[m], 0);

/** Booklet reads a day for everyone together: at least the booklet only share, at most the whole heavy list.
 *  Walkthrough booklet (3 pages, 1 request): 20 to 540. A 60 page booklet (4 requests): 5 to 135. Retries count. */
export function bookletReadsADay(pages: number): { least: number; most: number } {
  const per = requestsPerBooklet(pages);
  return { least: Math.floor(BOOKLET_ONLY_DAILY_REQUESTS / per), most: Math.floor(HEAVY_DAILY_REQUESTS / per) };
}
