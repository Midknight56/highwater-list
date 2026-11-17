// Golden cases of spec section 6. The same JSON files are run by the Android and iPhone apps.
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { parseMoney } from './money';
import { totals } from './totals';
import { limitStatus, limitListed } from './limits';
import { dueFor, dueTone } from './dueDates';
import { bytesText } from './bytes';
import { normal, isDoublePair } from './names';
import { numberFromWords, timingDays, findQuote } from './quoteCheck';
import { offerRow, flatFlag } from './offerCheck';
import { personalHit } from './personalScan';
import { readyCheck } from './readyCheck';

type Case = { name: string; input: any; expect: any };
const load = (n: string): Case[] =>
  JSON.parse(readFileSync(fileURLToPath(new URL(`../fixtures/logic/${n}.json`, import.meta.url)), 'utf8')).cases;

function golden(file: string, fn: (input: any) => unknown) {
  describe(file, () => {
    for (const c of load(file)) it(c.name, () => expect(fn(c.input)).toEqual(c.expect));
  });
}

golden('money_parse', (i) => {
  const r = parseMoney(i.text, i.places);
  return r.ok ? r.minor : null;
});
golden('totals', (i) => {
  const t = totals(i.rows);
  return { items: t.items, documented: t.documented, estimated: t.estimated, checked: t.checked };
});
golden('limit_status', (i) => limitStatus(i.listed, i.amount, i.covered));
golden('limit_listed', (i) => limitListed(i.card, i.items));
golden('due_dates', (i) => {
  const r = dueFor(i, i.today);
  return { due: r.due, words: r.words };
});
golden('due_tone', (i) => dueTone(i.left));
golden('bytes_text', (i) => bytesText(i));
golden('doubles', (i) => isDoublePair(i.a, i.b, i.same_room));
golden('normal_name', (i) => normal(i));
golden('number_words', (i) => numberFromWords(i));
golden('timing_days', (i) => timingDays(i));
golden('quote_check', (i) => {
  const r = findQuote(i.pages, i.quote, { amountText: i.amount_text, timingText: i.timing_text });
  return r.found ? { found: true, page: r.page, end_page: r.endPage, places: r.places } : { found: false };
});
golden('offer_row', (i) => {
  const r = offerRow(i.line, i.paid);
  return { cut_pct: r.cutPctText, note: r.paidInFull ? 'paid_in_full' : null };
});
golden('offer_flat', (i) => flatFlag(i));
golden('personal_scan', (i) => personalHit(i.text, i.values, i.kind));
golden('ready_check', (i) => readyCheck(i.items, i.pairs));
