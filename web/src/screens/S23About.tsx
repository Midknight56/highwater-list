// S23 About: what the app does not do, where data lives, App Check, the licence, the offer check sources, the version.
import { ScreenHead } from '../ui/frame';
import appInfo from '@shared/tables/app.json';
import offerRules from '@shared/rules/offer-sources.json';
import { t, Button } from '../ui/parts';
import { go } from '../app/route';
import { useApp } from '../app/core';

export function About() {
  const s = useApp();
  const sources = (offerRules as { sources: Array<{ title: string; url: string }> }).sources ?? [];
  return (
    <section data-screen="S23" class="stack">
      <ScreenHead title={t('about.title')} back={() => go(s.snap.claim ? 'more' : 'tour')} />
      <h2 class="title">{t('about.not_title')}</h2>
      <p>{t('about.not')}</p>
      <h2 class="title">{t('about.data_title')}</h2>
      <p>{t('about.data')}</p>
      <h2 class="title">{t('about.appcheck_title')}</h2>
      <p>{t('about.appcheck')}</p>
      <p>{t('about.licence')} {appInfo.maker}</p>
      <h2 class="title">{t('about.sources')}</h2>
      <ul class="links">{sources.map((x) => <li key={x.url}><a href={x.url} target="_blank" rel="noopener noreferrer">{x.title}</a></li>)}</ul>
      <p class="small mono">{t('about.version', { v: appInfo.version })} ({import.meta.env.MODE})</p>
    </section>
  );
}
