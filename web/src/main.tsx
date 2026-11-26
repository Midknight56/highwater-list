// Start up: fonts, the theme, the app core, then the shell and the screen for the current route.
import { render } from 'preact';
import '@fontsource/atkinson-hyperlegible-next/400.css';
import '@fontsource/atkinson-hyperlegible-next/600.css';
import '@fontsource/atkinson-hyperlegible-next/700.css';
import '@fontsource/atkinson-hyperlegible-next/800.css';
import '@fontsource/atkinson-hyperlegible-mono/400.css';
import '@fontsource/atkinson-hyperlegible-mono/500.css';
import '@fontsource/atkinson-hyperlegible-mono/700.css';
import './ui/tokens.css';
import './app/legacy.css';
import './app/screens.css';
import './ui/tapGuard';
import { start } from './app/core';
import { App } from './app/App';
import { startMessage } from './app/startMessage';
import { startOffline } from './app/offline';
import { preparePdfExport } from './logic/exportPdf';
import { preparePdfReader } from './logic/pdfPages';
import { prepareWalkthroughBooklet } from './screens/S13Booklet';

const palette = new URLSearchParams(location.search).get('palette');
if (palette && /^[abc]$/.test(palette)) document.documentElement.dataset.palette = palette;

start().then(() => {
  render(<App />, document.getElementById('app')!);
  void startOffline();
  requestAnimationFrame(() => requestAnimationFrame(() => {
    void preparePdfExport().catch(() => {});
    void preparePdfReader().catch(() => {});
    void prepareWalkthroughBooklet().catch(() => {});
  }));
}).catch((e) => {
  document.getElementById('app')!.textContent = startMessage(e) ?? 'Highwater List could not start on this browser.';
  console.error(e);
});
