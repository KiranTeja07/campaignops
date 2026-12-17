import { expect, test } from '@playwright/test';

import { login, openCampaign } from './support';

/** Regenerates docs/screenshots against a freshly seeded stack: `SCREENSHOTS=1 npx playwright test screenshots`. */
test.skip(!process.env['SCREENSHOTS'], 'Set SCREENSHOTS=1 to regenerate documentation screenshots');
test.use({ viewport: { width: 1440, height: 900 } });

const out = (name: string) => `../docs/screenshots/${name}.png`;

test('documentation screenshots', async ({ page }) => {
  await page.goto('/login');
  await page.evaluate(() => localStorage.clear());
  await page.goto('/login');
  await page.screenshot({ path: out('login') });

  await login(page, 'admin');
  await expect(page.getByTestId('campaign-table').locator('tbody tr').first()).toBeVisible();
  await page.screenshot({ path: out('campaign-list'), fullPage: true });

  await page.goto('/admin/rules');
  await expect(page.getByTestId('rules-table').locator('tbody tr').first()).toBeVisible();
  await page.getByRole('button', { name: 'Preview route' }).click();
  await expect(page.getByTestId('rule-preview').locator('.route li').first()).toBeVisible();
  await page.screenshot({ path: out('approval-rules'), fullPage: true });

  await login(page, 'alice');
  await page.goto('/campaigns/new');
  await page.getByTestId('title').fill('Summer Flash Sale');
  await page.getByTestId('type').selectOption('PROMOTION');
  await page.getByTestId('budget').fill('300000');
  await page.locator('select[formcontrolname=region]').selectOption('EU');
  await expect(page.getByTestId('route-preview')).toContainText('EXECUTIVE');
  await page.screenshot({ path: out('campaign-form'), fullPage: true });

  await login(page, 'carol');
  await openCampaign(page, 'Black Friday Mega Promo');
  await expect(page.getByTestId('audit').locator('li').first()).toBeVisible();
  await page.screenshot({ path: out('campaign-detail'), fullPage: true });

  await page.getByRole('link', { name: 'Approvals' }).click();
  await expect(page.getByTestId('inbox-table').locator('tbody tr').first()).toBeVisible();
  await page.getByRole('button', { name: 'Notifications' }).click();
  await expect(page.locator('.bell-panel')).toBeVisible();
  await page.screenshot({ path: out('approvals-inbox') });
});
