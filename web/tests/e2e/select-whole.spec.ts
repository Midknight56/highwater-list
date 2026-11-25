// At 200% text the chosen value of a drop down list reads whole. A native list never wraps: at 320 px a long choice ran
// under the kit's arrow. A list too narrow for its value shows the value in full under it, at the person's own text size
// (the text is not shrunk). Every screen of layout.routes.json that has a list is walked, each list on its longest
// choice.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { expect, test, type Page } from '@playwright/test';

/** Each element's own text size doubled, as Android's largest text does to px sizes (as reach-320). */
async function largest(page: Page) {
  await page.evaluate(() => {
    const els = [...document.querySelectorAll('body *')] as HTMLElement[];
    const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
    els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i]! * 2}px`, 'important'); });
    window.dispatchEvent(new Event('resize'));
  });
  await page.waitForTimeout(250);
}

/** Each drop down on screen whose chosen words show whole nowhere: not in its box and not under it. */
const unread = (page: Page) => page.locator('select').evaluateAll((all) => (all as HTMLSelectElement[]).flatMap((el) => {
  if (!el.getClientRects().length) return [];
  const words = el.selectedOptions[0]?.text.trim() ?? '';
  const cs = getComputedStyle(el);
  const ctx = document.createElement('canvas').getContext('2d')!;
  ctx.font = `${cs.fontWeight} ${cs.fontSize} ${cs.fontFamily}`;
  const room = el.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
  if (ctx.measureText(words).width <= room + 1) return [];
  const under = el.closest('.select-wrap')?.querySelector('[data-select-whole]') as HTMLElement | null;
  if (under && under.textContent === words && under.getClientRects().length && under.scrollWidth <= under.clientWidth + 1
    && under.getBoundingClientRect().right <= document.documentElement.clientWidth + 1) return [];
  return [`"${words}": ${Math.round(ctx.measureText(words).width)} px in ${Math.round(room)}`];
}));

/** Each arrow stays inside its own list's box when the line under it shows. */
const arrowsOut = (page: Page) => page.locator('.select-wrap').evaluateAll((wraps) => wraps.filter((wrap) => {
  const box = wrap.querySelector('select')!.getBoundingClientRect();
  const arrow = wrap.querySelector('.icon')!.getBoundingClientRect();
  return box.height > 0 && !(arrow.top >= box.top - 1 && arrow.bottom <= box.bottom + 1);
}).length);

/** Picks each list's longest choice (a choice may bring up further lists: they are picked too). */
async function longestChoices(page: Page) {
  const lists = page.locator('select:visible');
  for (let i = 0; i < await lists.count(); i++) {
    const value = await lists.nth(i).evaluate((el) => [...(el as HTMLSelectElement).options]
      .sort((a, b) => b.text.trim().length - a.text.trim().length)[0]!.value);
    await lists.nth(i).selectOption(value);
    await page.waitForTimeout(100);
  }
  await page.waitForTimeout(200);
}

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

// The screens that draw a list, by name, so a screen that loses its list is noticed. "setup other money" is the setup
// screen with the choice that brings up the decimal places list.
const WITH_LISTS = ['S2 setup', 'setup other money', 'S3 add room', 'S5 photo review', 'S6 typed line rows', 'S7 item',
  'S7 item new', 'S14 card date', 'S19 claim details', 'S21 questions'];
const routes: Route[] = [...config.routes,
  { name: 'setup other money', path: '/?fake=1#/setup', steps: [{ eval: "(() => { const s = document.querySelector('#cur'); s.value = 'other'; s.dispatchEvent(new Event('change', { bubbles: true })); })()" }, { waitFor: '#places' }] }];

for (const width of [320, 390]) {
  for (const route of routes.filter((r) => WITH_LISTS.includes(r.name))) {
    test(`the lists read whole at ${width} px: ${route.name}`, async ({ page }) => {
      await page.setViewportSize({ width, height: 700 });
      await page.goto(route.path);
      await page.waitForSelector(route.waitFor ?? config.waitFor);
      for (const step of route.steps ?? []) await runStep(page, step);
      await page.waitForTimeout(route.settleMs ?? 400);
      await expect(page.locator('select:visible').first()).toBeVisible();
      await largest(page);
      expect(await unread(page)).toEqual([]);
      await longestChoices(page);
      expect(await unread(page)).toEqual([]);
      expect(await arrowsOut(page)).toBe(0);
      // Mid screen first, clear of the pinned tab bar.
      await page.locator('select:visible').first().evaluate((el) => el.scrollIntoView({ block: 'center' }));
      await page.screenshot({ path: `test-results/select-whole/${route.name.replace(/ /g, '-')}-${test.info().project.name}-${width}.png` });
    });
  }
}

// Every list of the app is the kit's, so each one has the arrow and the whole choice line.
for (const route of routes) {
  test(`every list is the kit list: ${route.name}`, async ({ page }, info) => {
    test.skip(info.project.name !== 'phone');
    await page.goto(route.path);
    await page.waitForSelector(route.waitFor ?? config.waitFor);
    for (const step of route.steps ?? []) await runStep(page, step);
    await page.waitForTimeout(route.settleMs ?? 400);
    expect(await page.locator('select:visible').count()).toBe(await page.locator('.select-wrap > select:visible').count());
  });
}

test('a list that fits shows its words once', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 700 });
  await page.goto('/?fake=1&seed=walkthrough#/up?ask=1');
  await expect(page.getByRole('combobox').first()).toBeVisible();
  await expect(page.locator('[data-select-whole]')).toHaveCount(0);
});
