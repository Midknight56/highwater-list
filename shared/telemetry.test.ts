// T32: the kit telemetry wrapper with this app's events table refuses text values and unknown events.
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { createTelemetry } from '@kit';

const events = JSON.parse(readFileSync(new URL('./tables/events.json', import.meta.url), 'utf8'));

describe('T32 analytics wrapper', () => {
  const sent: string[] = [];
  const t = createTelemetry({ events, sink: (n) => sent.push(n), strict: true });
  it('a text value is refused', () => expect(() => t.log('photo_read_end', { name: 'sofa' })).toThrow());
  it('an unknown event is refused', () => expect(() => t.log('made_up_event', {})).toThrow());
  it('a listed event with listed values goes through', () => {
    expect(t.log('photo_read_end', { source: 'device', rows: 3, ms: '1to5s', ok: 1 })).toBe(true);
    expect(sent).toEqual(['photo_read_end']);
  });
});
