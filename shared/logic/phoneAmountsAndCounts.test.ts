import { expect, it } from 'vitest';
import { checkF2, checkF5, type PageAnswer } from './aiChecks';

const emptyPage: PageAnswer = {
  insured_name: null, address: null, policy_number: null, contents_limit_text: null,
  deductible_text: null, period_start: null, period_end: null,
};

it.each([
  ['contents are covered up to $25,000', '$750 deductible', 2_500_000, 75_000],
  ['Contenido: $30,000', 'Deducible: $500', 3_000_000, 50_000],
  ['Contents up to $20,000', null, 2_000_000, null],
  ['€20,000', '500 £', 2_000_000, 50_000],
  ['Contenu: 40 000 $', 'Franchise: 1 000', 4_000_000, 100_000],
  ['Contents limit: $40,000\nContents limit: $45,000', '$750 or 500', null, null],
  ['Coverage A Dwelling 400,000 Coverage C Contents 120,000', 'Earthquake deductible 10% Deductible 2,000', null, null],
  ['25,000', '750', null, null],
  ['Contents: 40 00 $', 'All other perils: $1,000', null, null],
  ['Dwelling: $320,000', 'Wind/hail deductible: $1,000', null, null],
])('checks the phone policy fields %s and %s', (contents_limit_text, deductible_text, contents, deductible) => {
  const page = checkF5({
    ...emptyPage, insured_name: 'Jordan', address: 'Unit 4, 22 King St',
    contents_limit_text, deductible_text, period_start: '2026-05-01', period_end: '2027-05-01',
  }, 2, true);
  expect(page.form.contents_limit_minor).toBe(contents);
  expect(page.form.deductible_minor).toBe(deductible);
  expect(page.marks).toEqual([
    'insured_name', 'address',
    ...(contents === null ? [] : ['contents_limit_minor']),
    ...(deductible === null ? [] : ['deductible_minor']),
    'period_start', 'period_end',
  ]);
});

it('only takes amounts from their own phone answer fields', () => {
  const page = checkF5({ ...emptyPage, address: 'Unit 4, $25,000', contents_limit_text: 'Contents' }, 2, true);
  expect(page.form.contents_limit_minor).toBeNull();
  expect(page.form.deductible_minor).toBeNull();
  expect(page.marks).toEqual(['address']);
});

const row = (name: string, qty: number) => ({ name, qty, cat: 'other', age_years: null, room: null });

it.each([
  ['tree boxes of dishs', 'dishs'],
  ['tree lamps', 'lamps'],
  ['one dozen plates', 'plates'],
])('leaves the count for review in %s', (line, name) => {
  expect(checkF2(line, [row(name, 1)], [], true)).toEqual({
    ok: true, rows: [], dropped: 1, left: [{ name, qty: 1, age_years: null, why: 'qty' }],
  });
});

it.each([
  ['two lamps', 'lamps', 2],
  ['five chairs', 'chairs', 5],
  ['3 rugs, actually 4 rugs', 'rugs', 4],
  ['large boxes of dishes', 'dishes', 1],
  ['tree lamp', 'tree lamp', 1],
])('keeps the quantity in %s', (line, name, qty) => {
  expect(checkF2(line, [row(name, qty)], [], true)).toEqual({
    ok: true, rows: [{ ...row(name, qty), room_id: null }], dropped: 0, left: [],
  });
});
