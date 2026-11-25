import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { expect, test, type Locator, type Page } from '@playwright/test';

// A 320 x 568 phone with all text at 200% and the keyboard open (260 px, as the reach check: 308 left). On every screen
// of layout.routes.json that has a text field, each field with focus shows whole with nothing on top of it, and each
// main or delete button can be brought into view, whole and uncovered. Only the least scroll is used, as a phone browser does.
const KEYBOARD = 260;

type Step = { click?: string; fill?: [string, string]; wait?: number; waitFor?: string; eval?: string };
type Route = { name: string; path: string; steps?: Step[]; waitFor?: string; settleMs?: number };
const config = JSON.parse(readFileSync(resolve(process.cwd(), '..', 'layout.routes.json'), 'utf8')) as { routes: Route[]; waitFor: string };

async function runStep(page: Page, step: Step) {
  if (step.click) await page.click(step.click);
  else if (step.fill) await page.fill(step.fill[0], step.fill[1]);
  else if (step.waitFor) await page.waitForSelector(step.waitFor, { timeout: 15_000 });
  else if (step.wait) await page.waitForTimeout(step.wait);
  else if (step.eval) await page.evaluate(step.eval);
}

const bigText = (page: Page) => page.evaluate(() => {
  const els = [...document.querySelectorAll<HTMLElement>('body *')];
  const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
  els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i]! * 2}px`, 'important'); });
  window.dispatchEvent(new Event('resize'));
});

/** What covers an element: a point near each edge must give the element itself (or what is in it, or its label). */
const covered = (el: Locator) => el.evaluate((node) => {
  const r = node.getBoundingClientRect();
  const x = Math.min(innerWidth - 2, Math.max(1, r.left + r.width / 2));
  // A box taller than what is left of the screen cannot show whole: the part on the screen must be uncovered.
  const tall = r.height > innerHeight;
  const top = tall ? Math.max(r.top, 0) : r.top;
  const bottom = tall ? Math.min(r.bottom, innerHeight) : r.bottom;
  const labels = [...((node as HTMLInputElement).labels ?? [])];
  const faults = [top + 4, (top + bottom) / 2, bottom - 4].flatMap((y) => {
    const hit = document.elementFromPoint(x, y);
    return hit && (node === hit || node.contains(hit) || labels.some((l) => l.contains(hit)))
      ? [] : [`${Math.round(y)}: ${hit ? String(hit.className || hit.tagName) : 'off the screen'}`];
  });
  return faults.length ? `${Math.round(r.top)} to ${Math.round(r.bottom)} of ${innerHeight}, covered at ${faults.join(', ')}` : '';
});

for (const route of config.routes) {
  test(`keyboard open at 320 x 568, 200% text: ${route.name}`, async ({ page }, info) => {
    test.skip(info.project.name !== 'phone');
    await page.setViewportSize({ width: 320, height: 568 });
    await page.goto(route.path);
    await page.waitForSelector(route.waitFor ?? config.waitFor);
    for (const step of route.steps ?? []) await runStep(page, step);
    await page.waitForTimeout(route.settleMs ?? 400);
    // With a sheet open, only the sheet is in use: the page behind it is not.
    const scope = (await page.locator('[role=dialog]:visible, [role=alertdialog]:visible').count())
      ? page.locator('[role=dialog]:visible, [role=alertdialog]:visible').last() : page.locator('main');
    const fields = scope.locator(':is(textarea, input:not([type=checkbox], [type=radio], [type=file], [type=hidden])):visible');
    const count = await fields.count();
    test.skip(count === 0, 'no text field');
    await bigText(page);
    await page.waitForTimeout(300);
    const shot = `${process.env.SHOT_DIR ?? 'test-results/keyboard'}/${route.name.replace(/\W+/g, '-')}`;
    const faults: string[] = [];
    const see = async (el: Locator, what: string) => {
      await el.evaluate((node) => node.scrollIntoView({ block: 'nearest' }));
      await page.waitForTimeout(250);
      const fault = await covered(el);
      if (fault) faults.push(`${what} ${fault}`);
    };
    for (let i = 0; i < count; i++) {
      const field = fields.nth(i);
      await page.setViewportSize({ width: 320, height: 568 });
      if (await field.isDisabled()) continue;
      await field.focus();
      await page.setViewportSize({ width: 320, height: 568 - KEYBOARD });
      await page.waitForTimeout(250);
      const label = await field.evaluate((el) => (el as HTMLInputElement).labels?.[0]?.textContent?.trim() || el.id || el.tagName);
      await see(field, `field "${label}"`);
      if (i === 0) await page.screenshot({ path: `${shot}.png` });
    }
    await page.setViewportSize({ width: 320, height: 568 - KEYBOARD });
    const buttons = scope.locator('.btn.main:visible, .btn.danger:visible');
    const mains = await buttons.count();
    for (let i = 0; i < mains; i++) {
      const button = buttons.nth(i);
      await see(button, `button "${(await button.innerText()).trim()}"`);
    }
    if (mains) await page.screenshot({ path: `${shot}-button.png` });
    console.log(`checked ${route.name}: ${count} fields, ${mains} buttons, ${faults.length} faults`);
    expect(faults).toEqual([]);
  });
}
