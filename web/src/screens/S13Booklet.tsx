// S13 Booklet: pick the PDF, choose pages (personal pages start left out), build a text only send file, S21, a job.
import { ScreenHead } from '../ui/frame';
import { useRef, useState } from 'preact/hooks';
import { t, Button, Sheet, Reading } from '../ui/parts';
import { bytesText } from '@shared/logic/bytes';
import { app, useApp, askUp, cloudOpen, personalValues, guarded } from '../app/core';
import { go } from '../app/route';
import { readBooklet, buildSendPdf, parts, type PageInfo } from '../logic/pdfPages';
import { sha256Hex } from '../data/journal';
import { blobBase64 } from '../data/photos';
import { enqueue, hasFlaggedPage, type BookletPart } from '../ai/jobs';
import f4 from '@shared/prompts/f4_booklet.txt?raw';
import walkthroughPdf from '@shared/fixtures/walkthrough/policy-wording.pdf?url';
import { BookletState } from './S11Policy';
import { capCount } from '@kit';

type Pick = 'selected' | 'left_out' | 'no_text';

let walkthroughCache: Promise<ArrayBuffer> | null = null;

export function prepareWalkthroughBooklet(): Promise<ArrayBuffer> {
  if (!walkthroughCache) {
    walkthroughCache = fetch(walkthroughPdf).then((response) => {
      if (!response.ok) throw new Error(`walkthrough booklet: HTTP ${response.status}`);
      return response.arrayBuffer();
    });
    walkthroughCache.catch(() => { walkthroughCache = null; });
  }
  return walkthroughCache;
}

export function BookletScreen() {
  const s = useApp();
  const [step, setStep] = useState<'pick' | 'reading' | 'pages' | 'building' | 'sent'>('pick');
  const [err, setErr] = useState<string | null>(null);
  const [pages, setPages] = useState<PageInfo[]>([]);
  const [picks, setPicks] = useState<Record<number, Pick>>({});
  const [review, setReview] = useState<PageInfo | null>(null);
  const [src, setSrc] = useState<{ sha: string } | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  const got = async (load: () => Promise<ArrayBuffer>) => {
    setErr(null); setStep('reading');
    const bytes = new Uint8Array(await load().catch(() => new ArrayBuffer(0)));
    const r = await readBooklet(bytes, personalValues());
    if (!r.ok) { setErr(t(`booklet.${r.reason}`)); setStep('pick'); return; }
    if (r.scan) { setErr(t('booklet.scan')); setStep('pick'); return; }
    setPages(r.pages);
    setPicks(Object.fromEntries(r.pages.map((p) => [p.page, !p.readable ? 'no_text' : p.personal ? 'left_out' : 'selected'])));
    setSrc({ sha: await sha256Hex(bytes) });
    setStep('pages');
  };

  const count = (k: Pick) => Object.values(picks).filter((v) => v === k).length;
  const selected = pages.filter((p) => picks[p.page] === 'selected');

  const build = async () => {
    if (!selected.length || hasFlaggedPage(selected)) return;
    setStep('building');
    const sendPages = selected.map((p) => ({ page: p.page, text: p.text }));
    const whole = await buildSendPdf(sendPages);
    const partList: BookletPart[] = [];
    for (const group of parts(sendPages)) {
      const built = await buildSendPdf(group);
      partList.push({ base64: await blobBase64(new Blob([built.bytes as BlobPart], { type: 'application/pdf' })), bytes: built.bytes.length, map: built.map });
    }
    const prompt = f4.replace('{page_map_json}', JSON.stringify(whole.map.map((o, n) => ({ file_page: n + 1, original_page: o })))).trimEnd();
    const desc = app.hybrid.router.describe('F4_booklet', { prompt, attachments: [{ mimeType: 'application/pdf', base64: '', bytes: whole.bytes.length, label: t('up.pages', { n: sendPages.length }) }] });
    app.telemetry.log('consent_start', { feature: 'f4', kind: 'pdf' });
    const d = await askUp({ ...desc, attachments: [{ mimeType: 'application/pdf', bytes: whole.bytes.length, label: `${t('up.pages', { n: sendPages.length })}: ${sendPages.map((p) => p.page).join(', ')}` }] });
    app.telemetry.log('consent_end', { feature: 'f4', kind: 'pdf', result: d === 'send' ? 'send' : 'not_now' });
    if (d !== 'send' || !cloudOpen()) { setStep('pages'); if (!cloudOpen()) setErr(t('booklet.cloud_off')); return; }
    const source_id = crypto.randomUUID();
    await guarded(() => app.store.put('private', 'policy_source', { source_id, left_out: count('left_out'), unreadable: count('no_text'), pages: pages.length }));
    await enqueue('booklet', 'F4_booklet', { work_id: crypto.randomUUID(), source_id, source_sha256: src!.sha, pages: sendPages, parts: partList }, partList.reduce((n, p) => n + p.bytes, 0));
    app.telemetry.log('booklet_start', { pages: capCount(pages.length), kept: 0, dropped: 0, state: 'waiting_quota' });
    setStep('sent');
  };

  return (
    <section data-screen="S13" class="stack">
      <ScreenHead title={t('booklet.title')} back={() => go('policy')} />
      <input ref={fileRef} type="file" accept="application/pdf" class="sr-only" tabIndex={-1} aria-hidden="true" onChange={(e) => { const f = e.currentTarget.files?.[0]; e.currentTarget.value = ''; if (f) got(() => f.arrayBuffer()); }} />
      {step === 'pick' && <Button kind="main" wide onClick={() => fileRef.current?.click()}>{t('booklet.pick')}</Button>}
      {step === 'pick' && <Button wide data-walkthrough-booklet onClick={() => got(prepareWalkthroughBooklet)}>{t('booklet.use_walkthrough')}</Button>}
      {err && <p class="err" role="alert" data-booklet-error>{err}</p>}
      {(step === 'reading' || step === 'building') && <Reading />}
      {step === 'pages' && (
        <div class="stack" data-step="pages">
          <h2 class="title">{t('booklet.pages')}</h2>
          <div class="row-line wrap small" data-counts>
            <span class="chip device">{t('booklet.selected')} {count('selected')}</span>
            <span class="chip plain">{t('booklet.left_out')} {count('left_out')}</span>
            <span class="chip wait">{t('booklet.no_text')} {count('no_text')}</span>
          </div>
          <div class="pagestrip" role="list">
            {pages.map((p) => {
              const k = picks[p.page]!;
              return (
                <div key={p.page} role="listitem" class={`page-tile ${k}`} data-page={p.page} data-pick={k}>
                  <span class="mono">{p.page}</span>
                  {k === 'no_text' ? <span class="small">{t('booklet.no_text')}</span>
                    : p.personal ? (<><span class="small err">{t('booklet.personal')}</span><Button small onClick={() => setReview(p)}>{t('booklet.review_page')}</Button></>)
                      : <Button small aria-pressed={k === 'selected' ? 'true' : 'false'} disabled={k === 'selected' && count('selected') <= 1}
                        onClick={() => setPicks((x) => ({ ...x, [p.page]: k === 'selected' ? 'left_out' : 'selected' }))}>{k === 'selected' ? t('booklet.selected') : t('booklet.left_out')}</Button>}
                </div>
              );
            })}
          </div>
          {count('selected') === 0 && <p class="err" role="alert">{t('booklet.one_page')}</p>}
          <p class="small">{t('booklet.check_every')}</p>
          <Button kind="main" wide disabled={count('selected') === 0} onClick={build}>{t('booklet.build')}</Button>
          <span class="small">{bytesText(selected.reduce((n, p) => n + p.text.length, 0))}</span>
        </div>
      )}
      {step === 'sent' && (
        <div class="card" data-step="sent">
          {!s.online ? <span>{t('booklet.saved_signal')}</span> : <BookletState />}
          <Button onClick={() => go('policy')}>{t('common.done')}</Button>
        </div>
      )}
      {review && (
        <Sheet title={`${t('booklet.review_page')} ${review.page}`} onClose={() => setReview(null)}>
          <pre class="quote pagetext">{review.text}</pre>
          <Button kind="main" onClick={() => { setPicks((x) => ({ ...x, [review.page]: 'left_out' })); setReview(null); }}>{t('booklet.left_out')}</Button>
        </Sheet>
      )}
    </section>
  );
}
