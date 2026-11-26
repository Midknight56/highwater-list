// Booklet PDF on the device (S13): read each page's text, mark pages, build the text only send file (16.A2),
// and split it into parts of at most 20 selected pages with one page of overlap (16.A6, decision 44).
import { BOOKLET_PART_PAGES } from '@shared/logic/freeTier';
import { PDFDocument, StandardFonts, rgb } from 'pdf-lib';
import { pageReadable, isScan } from '@shared/logic/quoteCheck';
import { personalHit, type PersonalValues } from '@shared/logic/personalScan';

export const PDF_MAX_BYTES = 14_000_000;
export const PDF_MAX_PAGES = 1000;

export interface PageInfo { page: number; text: string; readable: boolean; personal: boolean }
export type ReadResult = { ok: true; pages: PageInfo[]; scan: boolean } | { ok: false; reason: 'too_big' | 'locked' | 'broken' };

type PdfReader = typeof import('pdfjs-dist');
let readerCache: Promise<PdfReader> | null = null;

async function loadPdfReader(): Promise<PdfReader> {
  const lib = await import('pdfjs-dist');
  lib.GlobalWorkerOptions.workerSrc = await loadWorkerUrl();
  return lib;
}

async function loadWorkerUrl(): Promise<string> {
  if (import.meta.env.SSR) return (await import('pdfjs-dist/build/pdf.worker.min.mjs?url')).default;

  // Keep the worker script in memory so each booklet can open while offline.
  const { default: script } = await import('pdfjs-dist/build/pdf.worker.min.mjs?raw');
  return URL.createObjectURL(new Blob([script], { type: 'text/javascript' }));
}

export function preparePdfReader(): Promise<PdfReader> {
  if (!readerCache) {
    readerCache = loadPdfReader();
    readerCache.catch(() => { readerCache = null; });
  }
  return readerCache;
}

export async function readBooklet(bytes: Uint8Array, values: PersonalValues): Promise<ReadResult> {
  if (bytes.length > PDF_MAX_BYTES) return { ok: false, reason: 'too_big' };
  let task: ReturnType<PdfReader['getDocument']> | undefined;
  try {
    const lib = await preparePdfReader();
    task = lib.getDocument({ data: bytes.slice() });
    const doc = await task.promise;
    if (doc.numPages > PDF_MAX_PAGES) return { ok: false, reason: 'too_big' };
    const pages: PageInfo[] = [];
    for (let n = 1; n <= doc.numPages; n++) {
      const p = await doc.getPage(n);
      const tc = await p.getTextContent();
      let text = '';
      for (const it of tc.items as Array<{ str?: string; hasEOL?: boolean }>) text += (it.str ?? '') + (it.hasEOL ? '\n' : ' ');
      text = text.replace(/[ \t]+/g, ' ').replace(/ *\n */g, '\n').trim();
      pages.push({ page: n, text, readable: pageReadable(text), personal: personalHit(text, values, 'page') });
    }
    return { ok: true, pages, scan: isScan(pages.map((p) => p.text)) };
  } catch (e) {
    return { ok: false, reason: (e as { name?: string }).name === 'PasswordException' ? 'locked' : 'broken' };
  } finally {
    await task?.destroy();
  }
}

/** Characters the standard PDF font can draw; anything else becomes a close plain letter or "?". */
export function winAnsi(s: string): string {
  return s.normalize('NFKD').replace(/[̀-ͯ]/g, '').replace(/[‘’]/g, "'").replace(/[“”]/g, '"')
    .replace(/[–—]/g, '-').replace(/…/g, '...').replace(/[^\x20-\x7e\xa0-\xff\n]/g, '?');
}

function wrap(text: string, max: number, width: (s: string) => number): string[] {
  const out: string[] = [];
  for (const para of text.split('\n')) {
    let line = '';
    for (const w of para.split(/\s+/).filter(Boolean)) {
      const next = line ? `${line} ${w}` : w;
      if (width(next) > max && line) { out.push(line); line = w; } else line = next;
    }
    out.push(line);
  }
  return out;
}

/** A new text only PDF from the reviewed text of the selected pages. Each page is headed with its original number.
 * No metadata, links, pictures or attachments of the original survive: nothing is copied but the text. */
export async function buildSendPdf(pages: Array<{ page: number; text: string }>): Promise<{ bytes: Uint8Array; map: number[] }> {
  const map: number[] = [];
  const doc = await PDFDocument.create();
  const fixed = new Date('2026-01-01T00:00:00Z');
  doc.setTitle(''); doc.setAuthor(''); doc.setCreator(''); doc.setProducer(''); doc.setCreationDate(fixed); doc.setModificationDate(fixed);
  const font = await doc.embedFont(StandardFonts.Helvetica);
  const bold = await doc.embedFont(StandardFonts.HelveticaBold);
  for (const pg of pages) {
    let page = doc.addPage([612, 792]);
    map.push(pg.page);
    page.drawText(`Page ${pg.page}`, { x: 54, y: 740, size: 13, font: bold, color: rgb(0, 0, 0) });
    let y = 716;
    for (const line of wrap(winAnsi(pg.text), 504, (s) => font.widthOfTextAtSize(s, 10.5))) {
      if (y < 54) { page = doc.addPage([612, 792]); map.push(pg.page); page.drawText(`Page ${pg.page} (continued)`, { x: 54, y: 740, size: 13, font: bold }); y = 716; }
      page.drawText(line, { x: 54, y, size: 10.5, font, color: rgb(0, 0, 0) });
      y -= 15;
    }
  }
  return { bytes: await doc.save({ useObjectStreams: false }), map };
}

/** Parts of at most `size` selected pages with one page of overlap. */
export function parts<T>(pages: T[], size = BOOKLET_PART_PAGES): T[][] {
  if (pages.length <= size) return [pages];
  const out: T[][] = [];
  for (let i = 0; i < pages.length; i += size - 1) {
    out.push(pages.slice(i, i + size));
    if (i + size >= pages.length) break;
  }
  return out;
}
