// S20 shows a test answer from a model. Models often answer in Markdown; the screen shows plain words.
import { describe, it, expect } from 'vitest';
import { plainAnswer } from '../../src/logic/plainAnswer';

describe('S20 plain answer', () => {
  it('drops bold, italic, headings and code marks', () => {
    expect(plainAnswer('1. **Refrigerators** (for food)\n2. *Pots* and `pans`\n## Done')).toBe('1. Refrigerators (for food)\n2. Pots and pans\nDone');
  });
  it('turns bullet stars into dots and keeps plain text as it is', () => {
    expect(plainAnswer('* Kettle\n- Plate')).toBe('• Kettle\n• Plate');
    expect(plainAnswer('A kettle, a plate and a pan.')).toBe('A kettle, a plate and a pan.');
  });
});
