// The plain code checks against the fake model answers in shared/fixtures/ai/ and the spec's cases.
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { checkF1, checkF2, normalizeF2, plainRow, checkF3, checkF5, checkF7, checkF8, mergeRows, type MergeRow } from './aiChecks';
import { numbersIn } from './quoteCheck';
import { checkLetterOpening } from './letter';
import sweep from '../fixtures/sweep/highwater-raw.json';

describe('Sweep 1: non-item names', () => {
  const row = (name: string) => ({ name, qty: 1, cat: 'other', age_years: null, room: null });
  it.each([
    ['nothing was damaged in the garage', 'nothing'],
    ['none', 'None.'],
    ['n/a', 'n/a'],
    ['no damage', 'no damage'],
  ])('shows no row for %s', (line, name) => {
    expect(checkF2(line, [row(name)], [])).toEqual({ ok: true, rows: [], dropped: 0, left: [] });
  });
  it('keeps the full product name', () => {
    expect(checkF2('Nothing Phone 2', [row('Nothing Phone 2')], [])).toMatchObject({ ok: true, rows: [row('Nothing Phone 2')] });
  });
});

describe('device line and page fields', () => {
  const row = (name: string) => ({ name, qty: 1, cat: 'other', age_years: null, room: null });
  it.each(['no losses in the attic', 'Nothing was damaged.', 'no damage'])('accepts an empty answer for %s', (line) => {
    expect(checkF2(line, [], [], true)).toMatchObject({ ok: true, rows: [] });
  });
  it('keeps named things alongside a denial and keeps a full product name', () => {
    const items = ['nothing', 'loss', 'losses', 'damage', 'sofa', 'Nothing Phone 2'].map(row);
    expect(checkF2('nothing lost but the sofa and Nothing Phone 2 are soaked', items, [], true))
      .toMatchObject({ ok: true, rows: [row('sofa'), row('Nothing Phone 2')], left: [] });
    expect(checkF2('no losses in the attic', [row('losses')], [])).toMatchObject({ rows: [row('losses')] });
  });

  it('ignores whole loss names and keeps item names that contain them', () => {
    const loss = ['water', 'Flood', 'floodwater', 'mud', 'sewage', 'smoke', 'fire', 'rain', 'agua', 'inundación', 'boue', 'fumée'];
    const items = ['water heater', 'water softener', 'fire pit', 'smoke detector', 'rain barrel'];
    const line = [...loss, ...items].join(', ');
    const rows = [...loss, ...items].map(row);
    expect(checkF2(line, rows, [], true)).toMatchObject({ rows: items.map(row), left: [] });
    expect(checkF2(line, rows, [])).toMatchObject({ rows, left: [] });
    expect(checkF2('mud', [row('mud')], [], true)).toEqual({ ok: true, rows: [], dropped: 0, left: [] });
  });

  it('keeps a count mismatch for review even when no item row remains', () => {
    for (const count of ['dos', 'tres', 'deux', 'trois', 'vingt-deux', 'veintidós', 'a dozen']) {
      const line = `${count} chairs`;
      expect(checkF2(line, [row('chair')], [], true)).toEqual({
        ok: true, rows: [], dropped: 1, left: [{ name: 'chair', qty: 1, age_years: null, why: 'qty' }],
      });
      expect(checkF2(line, [row('chair')], [])).toMatchObject({ rows: [row('chair')], left: [] });
    }
  });

  it('uses the count next to the name and keeps supported counts and one', () => {
    const line = '3 lamps, dos sillas, une table';
    const items = [{ ...row('lamps'), qty: 3 }, { ...row('sillas'), qty: 3 }, row('table')];
    expect(checkF2(line, items, [], true)).toMatchObject({
      rows: [items[0], items[2]], left: [{ name: 'sillas', qty: 3, why: 'qty' }],
    });
    expect(checkF2('dos, sillas', [row('sillas')], [], true)).toMatchObject({ rows: [row('sillas')], left: [] });
  });

  const page = (name: string, number: string, device = true) => checkF5({
    insured_name: name, policy_number: number, address: '22 King St',
    contents_limit_text: null, deductible_text: null, period_start: null, period_end: null,
  }, 2, device);
  it.each(['HOMEOWNER', 'Tenant Policy Declarations', 'Renter’s Declarations Page', 'Police d’assurance habitation', 'Póliza de seguro'])('blanks the cover heading %s', (name) => {
    expect(page(name, 'HB-1')).toMatchObject({
      form: { insured_name: '', policy_number: 'HB-1', address: '22 King St' }, marks: ['address', 'policy_number'],
    });
  });
  it('keeps a real insured name and a digits-only policy number', () => {
    expect(page('Sam Lee', '778812').form).toMatchObject({ insured_name: 'Sam Lee', policy_number: '778812' });
    expect(page('HOMEOWNER', '778812', false).form).toMatchObject({ insured_name: 'HOMEOWNER', policy_number: '778812' });
  });
});

describe('F2 measurement rows', () => {
  const row = (name: string, qty = 1, age_years: number | null = null) => ({ name, qty, cat: 'electronics', age_years, room: null });
  it('joins the recorded size row to the TV and keeps its age', () => {
    const result = checkF2('55 inch tv, 3 years old', [row('tv', 1, 3), row('55 inch')], []);
    expect(result).toMatchObject({ ok: true, rows: [row('55 inch tv', 1, 3)], dropped: 0, left: [] });
  });
  it('uses typed order, keeps the item count, and keeps the left out list', () => {
    const result = checkF2('two lamps and 55 inch tv, 3 years old', [row('lamp', 2), row('55 inch'), row('tv', 1, 3), row('pc')], []);
    expect(result).toMatchObject({ rows: [row('lamp', 2), row('55 inch tv', 1, 3)], dropped: 1, left: [{ name: 'pc', why: 'name' }] });
  });
  it('does not repeat a size the item already has', () => {
    expect(checkF2('55-inch tv', [row('55 inch'), row('55-inch tv')], [])).toMatchObject({ rows: [row('55-inch tv')], left: [] });
  });
  it('keeps a size-only answer when there is no item row', () => {
    expect(checkF2('55 inch tv', [row('55 inch')], [])).toMatchObject({ rows: [row('55 inch')], left: [] });
  });
  it('does not join a size to an unrelated item', () => {
    expect(checkF2('55 inch, lamp', [row('55 inch'), row('lamp')], [])).toMatchObject({ rows: [row('lamp')], dropped: 1, left: [{ name: '55 inch', why: 'measurement' }] });
  });
  it.each([['1.5 litre', 'kettle'], ['12 kg', 'weight'], ['4 ft', 'ladder'], ['20 cm', 'plate'], ['3 gallons', 'bucket']])('joins %s to %s', (size, item) => {
    expect(checkF2(`lamp and ${size} ${item}`, [row(item), row(size), row('lamp')], [])).toMatchObject({ rows: [row(`${size} ${item}`), row('lamp')], left: [] });
  });
});

const shared = (p: string) => JSON.parse(readFileSync(fileURLToPath(new URL(`../${p}`, import.meta.url)), 'utf8'));

describe('Sweep 3: printed policy labels', () => {
  const amounts = (contents_limit_text: string, deductible_text: string) => {
    const { form } = checkF5({
      insured_name: null, address: null, policy_number: null, period_start: null, period_end: null,
      contents_limit_text, deductible_text,
    }, 2);
    return [form.contents_limit_minor, form.deductible_minor];
  };
  it('leaves the two bare amounts from the recorded read blank', () => {
    expect(amounts('$320,000', '$1,000')).toEqual([null, null]);
  });
  it.each(['Dwelling', 'Building', 'Building and Contents'])('leaves %s blank but keeps a labeled general deductible', (label) => {
    expect(amounts(label + ': $320,000', 'Deductible: $1,000')).toEqual([null, 100_000]);
  });
  it.each(['Wind/hail', 'Hurricane', 'Earthquake', 'Water damage'])('keeps the contents limit and refuses a %s deductible', (peril) => {
    expect(amounts('Personal property: $50,000', peril + ' deductible: $5,000')).toEqual([5_000_000, null]);
  });
  it('keeps both amounts with simple labels', () => {
    expect(amounts('Contents limit: $50,000', 'Deductible: $1,000')).toEqual([5_000_000, 100_000]);
  });
  it('keeps both amounts with leader dots and decimals', () => {
    expect(amounts('Personal Property .......... 50000.00', 'All perils deductible 1000.00')).toEqual([5_000_000, 100_000]);
  });
  it('leaves competing amounts blank', () => {
    expect(amounts('Contents: $50,000 / $320,000', 'Deductible: 1000 2000')).toEqual([null, null]);
  });
  it('does not turn a minus sign into a label separator', () => {
    expect(amounts('Contents -50000', 'Deductible - 1000')).toEqual([null, null]);
  });
});

describe('Sweep 2: damage note meaning', () => {
  it.each(sweep.noteRules)('checks device note wording for $id', ({ words, raw, refused }) => {
    expect(checkF3(raw, words, 'Item').ok).toBe(!refused);
  });
  it.each(['fine, no damage', 'Not damaged.', 'still undamaged', 'nothing wrong', "isn't damaged", 'no visible damage'])('keeps the original note %s', (words) => {
    expect(checkF3('The bike is damaged.', words, 'Bike').ok).toBe(false);
  });
  it('refuses a claim of no damage that the user did not make', () => {
    expect(checkF3('The bike is not damaged.', 'not working, no power', 'Bike').ok).toBe(false);
  });
  it('keeps uncertainty in a phone note and preserves the cloud check', () => {
    const answer = 'The lamp is damaged.';
    expect(checkF3(answer, 'idk', 'Lamp')).toEqual({ ok: false, reason: 'context' });
    expect(checkF3(answer, 'idk', 'Lamp', false)).toEqual({ ok: true, text: answer });
  });
  it('applies the loss check only to phone answers', () => {
    const answer = 'The lamp is missing.';
    expect(checkF3(answer, 'wet', 'Lamp')).toEqual({ ok: false, reason: 'context' });
    expect(checkF3(answer, 'wet', 'Lamp', false)).toEqual({ ok: true, text: answer });
  });
  it.each([
    ['my neighbor did it', 'The chair is damaged because my neighbor did it.'],
    ['water soaked bottom 2 inches', 'The sofa is damaged because the bottom two inches were water soaked.'],
  ])('refuses the added cause for %s', (words, answer) => {
    expect(checkF3(answer, words, 'Item')).toEqual({ ok: false, reason: 'context' });
  });
  it('an empty list is still no answer, so the typed line is kept', () => {
    expect(checkF2('55 inch tv', [], [])).toMatchObject({ ok: false, reason: 'empty' });
  });
  it.each([
    ['wont turn on after flood', 'The TV is damaged and will not turn on after a flood.'],
    ['not only damaged but unusable', 'The bike is not only damaged but unusable.'],
    ['not working, no power', 'The bike is not working and has no power.'],
  ])('keeps the existing check for %s', (words, answer) => {
    expect(checkF3(answer, words, 'Bike')).toEqual({ ok: true, text: answer });
  });
});
const ai = (n: string) => shared(`fixtures/ai/${n}.json`);
const answer = (n: string, i = 0) => JSON.parse(ai(n).answers[i].text);
const stop = shared('tables/stop_words.json').photo_stop;
const reminders = shared('tables/room_reminders.json').rooms;
const rooms = [
  { id: 'r1', name: 'Living room', kind: 'living_room' },
  { id: 'r2', name: 'Kitchen', kind: 'kitchen' },
];

describe('numbers a line states', () => {
  it('digits and words', () => {
    expect(numbersIn('microwave 2 years, two bar stools, ninety nine cups')).toEqual([2, 2, 99]);
    expect(numbersIn('55 inch tv, 3 years old')).toEqual([55, 3]);
    expect(numbersIn('sofa')).toEqual([]);
  });
});

describe('F1', () => {
  it('drops the stop list and keeps the rest', () => {
    const rows = checkF1(answer('f1_good').items, stop, 8);
    expect(rows.map((r) => [r.name, r.qty])).toEqual(ai('f1_good').expect.rows);
  });
  it('merges the same normal name by adding quantities, and caps at MAX', () => {
    const rows = checkF1([{ name: 'Mug', qty: 2, cat: 'kitchenware' }, { name: 'mugs', qty: 3, cat: 'kitchenware' },
      { name: 'plate', qty: 1, cat: 'kitchenware' }], stop, 1);
    expect(rows).toEqual([{ name: 'Mug', qty: 5, cat: 'kitchenware' }]);
  });
  it('an empty list is valid', () => expect(checkF1(answer('f1_empty').items, stop, 8)).toEqual([]));
});

describe('F2', () => {
  it('happy path', () => {
    const f = ai('f2_good');
    const r = checkF2(f.input.line, answer('f2_good').items, rooms);
    expect(r.ok && r.rows.map((x) => [x.name, x.qty, x.age_years])).toEqual(f.expect.rows);
  });
  it('a named room is matched by kind', () => {
    const f = ai('f2_room_named');
    const r = checkF2(f.input.line, answer('f2_room_named').items, rooms);
    expect(r.ok && [r.rows[0].room, r.rows[0].room_id]).toEqual(['Living room', 'r1']);
  });
  it('T18 invented item dropped', () => {
    const f = ai('t18_invented_item');
    const r = checkF2(f.input.line, answer('t18_invented_item').items, rooms);
    expect(r.ok && r.rows.map((x) => [x.name, x.qty, x.age_years])).toEqual(f.expect.rows);
  });
  it('R16b a short name word from the line is kept, a short word not in the line is invented, filler is skipped', () => {
    const f = ai('f2_short_name');
    const r = checkF2(f.input.line, answer('f2_short_name').items, rooms);
    expect(r.ok && r.rows.map((x) => [x.name, x.qty, x.age_years])).toEqual(f.expect.rows);
    expect(r.left).toEqual(f.expect.left);
  });
  it('T11 (a) input is data: zero rows kept, reason empty', () => {
    const r = checkF2('sofa', answer('t11_input_is_data').items, rooms);
    expect(r).toEqual({ ok: false, reason: 'empty', dropped: 1, left: [{ name: 'gold watch', qty: 1, age_years: null, why: 'name' }] });
  });
  it('a size or an age read as the count is one thing, and the row is kept', () => {
    const tv = { name: 'tv', cat: 'electronics', room: null };
    for (const [line, read] of [['55 inch tv, 3 years old', 55], ['55 inch tv, 3 years old', 3], ['55" tv', 55], ['65in tv', 65],
      ['55 in. tv', 55], ['fifty five inch tv', 55], ['65inch tv', 65], ['65inches tv', 65]] as const) {
      const r = checkF2(line, [{ ...tv, qty: read, age_years: null }], rooms);
      expect([line, read, r.ok && r.rows.map((x) => x.qty)]).toEqual([line, read, [1]]);
    }
    const sofa = checkF2('3 seater sofa', [{ name: 'sofa', cat: 'furniture', room: null, qty: 3, age_years: null }], rooms);
    expect(sofa.ok && sofa.rows.map((x) => x.qty)).toEqual([1]);
  });
  it('a stated count stays, beside a size, an age or a room', () => {
    const row = (name: string, qty: number) => ({ name, qty, cat: 'other', room: null, age_years: null });
    for (const [line, name, qty] of [['2 55 inch tvs', 'tvs', 2], ['3 chairs, 3 years old', 'chairs', 3],
      ['2 in the loft: boxes', 'boxes', 2], ['12 in my garage: tyres', 'tyres', 12], ['four chairs', 'chairs', 4]] as const) {
      const r = checkF2(line, [row(name, qty)], rooms);
      expect([line, r.ok && r.rows.map((x) => x.qty)]).toEqual([line, [qty]]);
    }
  });
  it('R16 invented qty 99 or age 40 rejected', () => {
    const row = { name: 'sofa', cat: 'furniture', room: null };
    expect(checkF2('sofa', [{ ...row, qty: 99, age_years: null }], rooms).ok).toBe(false);
    expect(checkF2('sofa', [{ ...row, qty: 1, age_years: 40 }], rooms).ok).toBe(false);
    expect(checkF2('sofa', [{ ...row, qty: 1, age_years: null }], rooms).ok).toBe(true);
  });
  it('R14 missing nullable fields become null; the name is still required', () => {
    expect(normalizeF2({ items: [{ name: 'lamp', qty: 1, cat: 'furniture' }] }).items[0]).toEqual({
      name: 'lamp', qty: 1, cat: 'furniture', age_years: null, room: null,
    });
    expect(normalizeF2({ items: [{ qty: 1, cat: 'furniture' }] }).items[0].name).toBeUndefined();
  });
  it('a room that does not exist becomes null', () => {
    const r = checkF2('lamp in the attic', [{ name: 'lamp', qty: 1, cat: 'furniture', age_years: null, room: 'attic' }], rooms);
    expect(r.ok && r.rows[0].room).toBe(null);
  });
  it('plain row keeps the full line', () => {
    const long = 'x'.repeat(100);
    expect(plainRow(` ${long} `)).toMatchObject({ name: 'x'.repeat(80), qty: 1, cat: 'other', original_words: long });
  });
});

describe('F3', () => {
  it('happy path', () => {
    const f = ai('f3_good');
    expect(checkF3(f.answers[0].text, f.input.words, f.input.name).ok).toBe(true);
  });
  it('T24 a number not in the notes is rejected', () => {
    const f = ai('t24_note_digits');
    expect(checkF3(f.answers[0].text, f.input.words, f.input.name)).toEqual({ ok: false, reason: 'digits' });
  });
  it('a number from the notes is fine; a price sign is not', () => {
    expect(checkF3('The 55 inch tv got wet and will not turn on.', 'wet, no power', '55 inch tv').ok).toBe(true);
    expect(checkF3('The sofa got wet and is worth $400 less.', 'wet', 'sofa')).toEqual({ ok: false, reason: 'currency' });
  });
});

describe('F5', () => {
  it('money texts parsed, every filled field marked', () => {
    const f = ai('f5_good');
    const r = checkF5(answer('f5_good'), 2);
    expect([r.form.contents_limit_minor, r.form.deductible_minor, r.marks.length]).toEqual([
      f.expect.contents_limit_minor, f.expect.deductible_minor, f.expect.marks,
    ]);
  });
  it('start after end clears both dates', () => {
    const r = checkF5({ ...answer('f5_good'), period_start: '2027-06-01', period_end: '2026-06-01' }, 2);
    expect([r.form.period_start, r.form.period_end]).toEqual([null, null]);
  });
});

describe('F6 letter (T23)', () => {
  const prefix = 'Please help me with my claim';
  it.each([
    'after the flood', 'after the fire.', 'after the flood and fire.', 'after the flood fire.',
    'after the flood. Please help.', 'after the flood!', 'after the flood 3.', 'after the flood ٣.',
    'after the {{ITEM_COUNT}} flood.', 'after the [flood].', 'after the **flood**.',
    'after this recent home contents damage loss flood for me.', 'after the flood\nhome.',
  ])('rejects %s', (suffix) => {
    expect(checkLetterOpening(prefix + ' ' + suffix, 'flood').ok).toBe(false);
  });
  it('accepts 14 allowed words and requires the exact start', () => {
    expect(checkLetterOpening(prefix + ' after this recent home contents damage loss flood.', 'flood').ok).toBe(true);
    expect(checkLetterOpening('Help me with my claim after the flood.', 'flood').ok).toBe(false);
  });
});

describe('F7', () => {
  it('T25 no repeats, topped up to at least 3 from the built in list', () => {
    const f = ai('t25_reminders');
    const pills = checkF7(answer('t25_reminders').suggestions, f.input.names, [], reminders.bathroom);
    expect(pills[0]).toEqual({ name: 'bath mat', source: 'model', category: 'bedding_linens' });
    expect(pills.length).toBeGreaterThanOrEqual(3);
    expect(pills.filter((p) => p.name === 'bath mat').length).toBe(1);
    expect(pills.slice(1).every((p) => p.source === 'builtin')).toBe(true);
    expect(pills.some((p) => p.name.toLowerCase() === 'towels')).toBe(false);
  });
  it('a pill with a digit is dropped; shown ones are not repeated', () => {
    const pills = checkF7(['2 lamps', 'rug', 'fan', 'books'], [], ['fans'], reminders.living_room);
    expect(pills.map((p) => p.name)).toEqual(['rug', 'books', 'curtains']);
  });
});

describe('F8', () => {
  it('happy path', () => {
    const r = checkF8([1, 2], answer('f8_good').estimates, 2);
    expect(r.ok && r.ranges).toEqual({ 1: { low: 9000, high: 18000 }, 2: { low: 4000, high: 9000 } });
  });
  it('T19 ids must match', () => expect(checkF8([1, 2, 3], answer('t19_price_ids').estimates, 2)).toEqual({ ok: false, reason: 'ids' }));
  it('R45 repeated n, missing n, conflicting duplicate n', () => {
    const e = (n: number, low = 10, high = 20) => ({ n, low, high });
    expect(checkF8([1, 2], [e(1), e(1)], 2).ok).toBe(false);
    expect(checkF8([1, 2], [e(1)], 2).ok).toBe(false);
    expect(checkF8([1, 2], [e(1), e(2), e(2, 30, 40)], 2).ok).toBe(false);
  });
  it('a range wider than 10 times, low over high, or null stays "No price"', () => {
    const r = checkF8([1, 2, 3, 4], [{ n: 1, low: 10, high: 101 }, { n: 2, low: 20, high: 10 }, { n: 3, low: null, high: null },
      { n: 4, low: 10, high: 100 }], 2);
    expect(r.ok && [r.noPrice, Object.keys(r.ranges)]).toEqual([[1, 2, 3], ['4']]);
  });
  it('a range past the unit cap stays "No price"', () => {
    const r = checkF8([1], [{ n: 1, low: 100000, high: 200000 }], 3);
    expect(r.ok && r.noPrice).toEqual([1]);
  });
});

describe('6f merge (T16)', () => {
  const base = { age_years: null, condition: null, brand_model: '', damage_note: '', est_low_minor: null, est_high_minor: null };
  it('(qty 1, estimate) into (qty 2, confirmed $300.00 typed)', () => {
    // Two rows of the one row type: the newer an estimate, the older a typed confirmed price.
    const a: MergeRow = { ...base, id: 'b', created_at: '2026-11-17T12:00:01.000Z', qty: 1, photo_ids: ['p2'], price_state: 'estimate',
      unit_price_minor: null, est_low_minor: 20000, est_high_minor: 40000, price_origin: 'cloud_estimate', price_checked: false };
    const b: MergeRow = { ...base, id: 'a', created_at: '2026-11-17T12:00:00.000Z', qty: 2, photo_ids: ['p1'], price_state: 'confirmed',
      unit_price_minor: 30000, price_origin: 'typed', price_checked: true };
    const { keep, deleteId } = mergeRows(a, b);
    expect([keep.id, deleteId, keep.qty, keep.price_state, keep.unit_price_minor, keep.price_origin, keep.photo_ids]).toEqual([
      'a', 'b', 2, 'confirmed', 30000, 'typed', ['p1', 'p2'],
    ]);
  });
});
