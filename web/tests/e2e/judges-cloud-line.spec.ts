import { test, expect } from '@playwright/test';

test('the judges can read a typed line in the cloud without a browser model', async ({ page }) => {
  const line = '55 inch tv, 3 years old';
  await page.goto('/?fake=1&device=unavailable');
  await page.getByRole('button', { name: 'Next', exact: true }).click();
  await page.getByRole('button', { name: 'Next', exact: true }).click();
  await page.getByRole('button', { name: 'Start', exact: true }).click();
  await page.getByRole('button', { name: 'Start my list', exact: true }).click();

  const tab = (name: string) => page.locator('nav').getByRole('button', { name, exact: true });
  await tab('More').click();
  const more = page.locator('[data-screen="S19"]');
  const cloudHelp = more.getByRole('switch', { name: 'Cloud help' });
  // The switch turns on after the questions are answered, so it is pressed, not checked.
  await cloudHelp.click();
  await more.getByRole('button', { name: 'Continue', exact: true }).click();
  const questions = page.locator('[data-questions]');
  await questions.getByRole('button', { name: 'Yes', exact: true }).click();
  await questions.locator('#up-country').selectOption('CA');
  await questions.getByRole('button', { name: 'Continue', exact: true }).click();
  await expect(cloudHelp).toBeChecked();

  await page.evaluate(() => {
    const app = (window as any).__hl;
    app.demo.scripts.unshift({
      match: 'F2_line',
      steps: [{
        source: 'cloud',
        text: '{"items":[{"name":"tv","qty":1,"cat":"electronics","age_years":3,"room":null}]}',
      }],
    });
  });

  await tab('List').click();
  await page.getByRole('button', { name: 'Add items', exact: true }).click();
  await page.locator('[data-screen="S4"]').getByRole('button', { name: 'Type', exact: true }).click();
  const read = page.locator('[data-screen="S6"]');
  await read.getByPlaceholder(line).fill(line);
  await read.getByRole('button', { name: 'Add', exact: true }).click();
  await expect(read.locator('[data-state="model-missing"]')).toHaveCount(0);

  const up = page.getByRole('dialog', { name: 'What goes up', exact: true });
  await expect(up.locator('[data-payload]')).toContainText(line);
  await expect(read.locator('[data-proposal]')).toHaveCount(0);
  await up.getByRole('button', { name: 'Send', exact: true }).click();
  await expect(read.locator('[data-proposal="tv"] [data-chip="cloud"]')).toHaveText('In the cloud');
});
