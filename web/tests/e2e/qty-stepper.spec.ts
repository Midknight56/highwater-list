// Quantity has a minus and a plus button around its box (the board draws a stepper). Same value, layout only: the box
// still takes typing, and the number stays between 1 and 999.
import { expect, test } from '@playwright/test';

test('the quantity steps by one and stays between 1 and 999', async ({ page }) => {
  await page.goto('/?fake=1&seed=walkthrough#/item/new?room=00000000-0000-4000-8000-000000000102');
  const box = page.locator('#iqty');
  const less = page.getByRole('button', { name: 'Quantity: -1' });
  const more = page.getByRole('button', { name: 'Quantity: +1' });
  await expect(box).toHaveValue('1');
  await expect(less).toBeDisabled();
  await more.click();
  await expect(box).toHaveValue('2');
  await less.click();
  await expect(box).toHaveValue('1');
  await box.fill('999');
  await expect(more).toBeDisabled();
  await box.fill('7');
  await more.click();
  await expect(box).toHaveValue('8');
});
