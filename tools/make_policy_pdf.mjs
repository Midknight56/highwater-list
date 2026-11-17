// Builds shared/fixtures/walkthrough/policy-wording.pdf from policy-wording.txt: one page per "Page N" block,
// with a real text layer and fixed dates, so the file is the same on every run.
import { readFileSync, writeFileSync } from 'node:fs';
import { PDFDocument, StandardFonts, rgb } from 'pdf-lib';

const src = new URL('../shared/fixtures/walkthrough/policy-wording.txt', import.meta.url);
const out = new URL('../shared/fixtures/walkthrough/policy-wording.pdf', import.meta.url);
const blocks = readFileSync(src, 'utf8').trim().split(/\n\s*\n/);

const doc = await PDFDocument.create();
const fixed = new Date('2026-11-17T12:00:00Z');
doc.setTitle('Test wording');
doc.setCreator('');
doc.setProducer('');
doc.setCreationDate(fixed);
doc.setModificationDate(fixed);
const font = await doc.embedFont(StandardFonts.Helvetica);
const bold = await doc.embedFont(StandardFonts.HelveticaBold);

for (const block of blocks) {
  const [head, ...lines] = block.split('\n');
  const page = doc.addPage([612, 792]);
  page.drawText(head, { x: 72, y: 720, size: 14, font: bold, color: rgb(0, 0, 0) });
  let y = 690;
  for (const line of lines) {
    page.drawText(line, { x: 72, y, size: 11, font, color: rgb(0, 0, 0) });
    y -= 18;
  }
}
writeFileSync(out, await doc.save({ useObjectStreams: false }));
console.log(`${blocks.length} pages`);
