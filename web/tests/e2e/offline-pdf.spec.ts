import { expect, test } from '@playwright/test';
import { fileURLToPath } from 'node:url';

const bookletPath = fileURLToPath(new URL('../../../shared/fixtures/walkthrough/policy-wording.pdf', import.meta.url));

test.use({ serviceWorkers: 'block' });

test('downloads the contents list PDF on the first visit after losing signal', async ({ page, context }) => {
  await page.goto('/?fake=1&seed=walkthrough#/export');
  const screen = page.locator('[data-screen="S17"]');
  await expect(screen.getByLabel('Contents list (PDF)')).toBeChecked();
  await screen.getByLabel('Contents list (CSV)').uncheck();
  await page.waitForLoadState('networkidle');
  await context.setOffline(true);

  const [download] = await Promise.all([
    page.waitForEvent('download'),
    screen.getByRole('button', { name: 'Make files' }).click(),
    expect(screen.getByText('File ready', { exact: true })).toBeVisible(),
  ]);
  expect(download.suggestedFilename()).toMatch(/\.pdf$/);
  expect(await download.failure()).toBeNull();
});

test('reads a picked booklet on the first visit after losing signal', async ({ page, context }) => {
  await page.goto('/?fake=1&seed=walkthrough#/booklet');
  const screen = page.locator('[data-screen="S13"]');
  await expect(screen.getByRole('button', { name: 'Pick the PDF' })).toBeVisible();
  await page.waitForLoadState('networkidle');
  await context.setOffline(true);

  await screen.locator('input[type="file"]').setInputFiles(bookletPath);
  await expect(screen.getByRole('heading', { name: 'Pages to send' })).toBeVisible();
});

test('reads the walkthrough booklet on the first visit after losing signal', async ({ page, context }) => {
  await page.goto('/?fake=1&seed=walkthrough#/booklet');
  const screen = page.locator('[data-screen="S13"]');
  const useWalkthrough = screen.getByRole('button', { name: 'Use the walkthrough booklet' });
  await expect(useWalkthrough).toBeVisible();
  await page.waitForLoadState('networkidle');
  await context.setOffline(true);

  await useWalkthrough.click();
  await expect(screen.getByRole('heading', { name: 'Pages to send' })).toBeVisible();
});

