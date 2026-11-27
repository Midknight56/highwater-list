import { expect, it } from 'vitest';
import { checkF3, checkF5, type PageAnswer } from './aiChecks';

const emptyPage: PageAnswer = {
  insured_name: null, address: null, policy_number: null, contents_limit_text: null,
  deductible_text: null, period_start: null, period_end: null,
};

it('reads grouped amounts and marks from a French Canadian policy', () => {
  const result = checkF5({
    ...emptyPage, insured_name: 'Marc Roy',
    contents_limit_text: 'Contenu: 40 000 $', deductible_text: 'Franchise: 1 000 $',
  }, 2, true);
  expect(result.form.contents_limit_minor).toBe(4_000_000);
  expect(result.form.deductible_minor).toBe(100_000);
  expect(result.marks).toEqual(['insured_name', 'contents_limit_minor', 'deductible_minor']);
});

it.each([
  ['Contents: $20,000', 2_000_000],
  ['Contents: 40 000', 4_000_000],
  ['Contents: 40\u202f000 €', 4_000_000],
  ['Contents: 40 000 £', 4_000_000],
  ['Contents: 40 00 $', null],
  ['Contents: 40 0000 $', null],
  ['40 000', null],
  ['Unit 4 22 King St', null],
])('checks the policy amount in %s', (contents_limit_text, minor) => {
  expect(checkF5({ ...emptyPage, contents_limit_text }, 2).form.contents_limit_minor).toBe(minor);
});

it.each([
  ['damaged $400 to fix', 'The fridge is damaged.', 'Fridge'],
  ['3 of 4 legs broken', 'Three legs of the table are broken.', 'Table'],
  ['42cm crack', 'The cabinet has a crack.', 'Cabinet'],
])('refuses a rewrite that drops a number from %s', (notes, answer, item) => {
  expect(checkF3(answer, notes, item)).toEqual({ ok: false, reason: 'digits' });
});

it.each([
  ['damaged $400 to fix', 'The fridge is damaged and costs $400 to fix.', 'Fridge'],
  ['3 of 4 legs broken', 'Three of the four legs of the table are broken.', 'Table'],
  ['bottom 2 inches soaked', 'The bottom two inches of the sofa were soaked.', 'Sofa'],
])('accepts a rewrite that keeps the numbers from %s', (notes, answer, item) => {
  expect(checkF3(answer, notes, item)).toEqual({ ok: true, text: answer });
});

it('refuses currency added to a number that was not a price', () => {
  expect(checkF3('The fridge is damaged and costs $400 to fix.', 'model 400 damaged', 'Fridge'))
    .toEqual({ ok: false, reason: 'currency' });
});
