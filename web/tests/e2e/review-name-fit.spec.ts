// At 200% text each item waiting for review keeps a name box that can be read. The box shared one row with the source
// chip and was squeezed to one letter on a 320 px phone.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { expect, test } from '@playwright/test';

type Step = { click?: string; fill?: [string, string]; wait?: number; waitFor?: string; eval?: string };
type Route = { name: string; path: string; steps?: Step[]; waitFor?: string; settleMs?: number };
const config = JSON.parse(readFileSync(resolve(process.cwd(), '..', 'layout.routes.json'), 'utf8')) as { routes: Route[]; waitFor: string };

for (const width of [320, 390]) {
  for (const route of config.routes.filter((r) => ['S5 photo review', 'S6 typed line rows'].includes(r.name))) {
    test(`each name box is wide enough at ${width} px: ${route.name}`, async ({ page }) => {
      await page.setViewportSize({ width, height: 700 });
      await page.goto(route.path);
      await page.waitForSelector(route.waitFor ?? config.waitFor);
      for (const step of route.steps ?? []) {
        if (step.click) await page.click(step.click);
        else if (step.fill) await page.fill(step.fill[0], step.fill[1]);
        else if (step.waitFor) await page.waitForSelector(step.waitFor, { timeout: 15_000 });
        else if (step.wait) await page.waitForTimeout(step.wait);
        else if (step.eval) await page.evaluate(step.eval);
      }
      await page.waitForTimeout(route.settleMs ?? 400);
      // Each element's own text size doubled, as Android's largest text does to px sizes.
      await page.evaluate(() => {
        const els = [...document.querySelectorAll('body *')] as HTMLElement[];
        const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
        els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i]! * 2}px`, 'important'); });
      });
      await page.waitForTimeout(250);
      const names = page.locator('.row-line input.grow:not([type=number]):visible');
      await expect(names.first()).toBeVisible();
      const narrow = await names.evaluateAll((all) => all.flatMap((el) => {
        const box = el.getBoundingClientRect().width, row = el.parentElement!.getBoundingClientRect().width;
        return box >= row * 0.7 ? [] : [`${(el as HTMLInputElement).value}: box ${Math.round(box)} px in a row of ${Math.round(row)}`];
      }));
      expect(narrow).toEqual([]);
      await names.first().evaluate((el) => el.scrollIntoView({ block: 'center' }));
      await page.screenshot({ path: `test-results/review-name/${route.name.replace(/ /g, '-')}-${test.info().project.name}-${width}.png` });
    });
  }
}
