import { Page, expect, test } from '@playwright/test';

import { PASSWORD } from './support';

/**
 * Records the README demo against a freshly seeded stack:
 *   DEMO=1 npx playwright test demo
 * The raw WebM lands in test-results/; docs/demo/ holds the converted MP4 and GIF.
 */
test.skip(!process.env['DEMO'], 'Set DEMO=1 to record the demo video');
test.use({
  viewport: { width: 1280, height: 720 },
  video: { mode: 'on', size: { width: 1280, height: 720 } },
});
test.setTimeout(240_000);

const TITLE = 'Summer Loyalty Email';
const PAUSE = 1200;

async function caption(page: Page, text: string): Promise<void> {
  await page.evaluate((t) => {
    let el = document.getElementById('demo-caption');
    if (!el) {
      el = document.createElement('div');
      el.id = 'demo-caption';
      el.style.cssText =
        'position:fixed;left:50%;bottom:24px;transform:translateX(-50%);z-index:9999;max-width:80%;' +
        'background:rgba(21,27,44,.92);color:#fff;padding:10px 18px;border-radius:8px;' +
        'font:600 16px Segoe UI,system-ui,sans-serif;box-shadow:0 6px 20px rgba(0,0,0,.3);pointer-events:none';
      document.body.appendChild(el);
    }
    el.textContent = t;
  }, text);
  await page.waitForTimeout(PAUSE);
}

async function signIn(page: Page, username: string, who: string): Promise<void> {
  await page.goto('/login');
  await page.evaluate(() => localStorage.clear());
  await page.goto('/login');
  await caption(page, `Signing in as ${who}`);
  await page.getByTestId('username').pressSequentially(username, { delay: 60 });
  await page.getByTestId('password').pressSequentially(PASSWORD, { delay: 30 });
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/campaigns$/);
  await expect(page.getByTestId('campaign-table').locator('tbody tr').first()).toBeVisible();
}

async function openCampaign(page: Page): Promise<void> {
  await page.getByTestId('search').pressSequentially('Summer', { delay: 60 });
  await page.getByRole('link', { name: TITLE }).click();
  await expect(page.getByTestId('campaign-title')).toHaveText(TITLE);
}

async function perform(page: Page, action: string, comment?: string): Promise<void> {
  await page.getByTestId(`action-${action}`).click();
  if (comment) await page.getByTestId('comment').pressSequentially(comment, { delay: 25 });
  await page.waitForTimeout(400);
  await page.getByTestId('confirm').click();
  await expect(page.getByRole('status')).toContainText('done');
  await page.waitForTimeout(PAUSE);
}

test('CampaignOps demo', async ({ page }) => {
  // 1. Requester: dashboard and a new request with a dynamic form
  await signIn(page, 'alice', 'Alice (requester)');
  await caption(page, 'Campaign list: status, owner, dates, progress and who each request is waiting on');
  await page.getByText('Submitted').first().hover();
  await page.waitForTimeout(PAUSE);

  await page.getByRole('link', { name: 'New request' }).first().click();
  await caption(page, 'New request: the form below is generated from the campaign type definition');
  await page.getByTestId('title').pressSequentially(TITLE, { delay: 40 });
  await page.getByTestId('type').selectOption('EMAIL');
  await page.getByTestId('budget').fill('75000');
  await page.locator('input[formcontrolname=startDate]').fill('2027-06-01');
  await page.locator('input[formcontrolname=endDate]').fill('2027-06-30');
  await caption(page, 'Validation runs client-side and server-side; submitting an incomplete form is refused');
  await page.getByTestId('submit').click();
  await page.waitForTimeout(PAUSE * 1.5);

  await page.getByTestId('field-audienceSegment').selectOption('Loyalty members');
  await page.getByTestId('field-subjectLine').pressSequentially('Your summer rewards are here', { delay: 30 });
  await page.getByTestId('field-sendVolume').fill('40000');
  await page.locator('#f-senderEmail').fill('news@campaignops.dev');
  await caption(page, 'Approval route is computed live from the rules: budget ≥ 50k adds FINANCE at step 2');
  await expect(page.getByTestId('route-preview')).toContainText('FINANCE');
  await page.waitForTimeout(PAUSE);
  await page.getByTestId('submit').click();
  await expect(page.getByTestId('campaign-title')).toHaveText(TITLE);
  await caption(page, 'Submitted: MARKETING is the active approval step; the audit trail records every action');
  await page.waitForTimeout(PAUSE);

  // 2. Step-1 approver gets a notification and approves
  await signIn(page, 'bob', 'Bob (MARKETING approver)');
  await caption(page, 'Bob got a notification from the event pipeline (transactional outbox → Kafka in production)');
  await page.getByRole('button', { name: 'Notifications' }).click();
  await page.waitForTimeout(PAUSE * 1.5);
  await page.getByRole('button', { name: 'Notifications' }).click();
  await page.getByRole('link', { name: 'Approvals' }).click();
  await caption(page, 'Approvals inbox: only tasks currently waiting on Bob’s groups');
  await page.getByTestId('inbox-table').locator('tr', { hasText: TITLE }).getByRole('link', { name: 'Review' }).click();
  await perform(page, 'APPROVE', 'Creative and audience look good');
  await caption(page, 'Step 1 done; the request moves on to FINANCE');

  // 3. Finance approves
  await signIn(page, 'carol', 'Carol (FINANCE approver)');
  await openCampaign(page);
  await perform(page, 'APPROVE', 'Budget approved');
  await caption(page, 'All required groups approved → status Approved');

  // 4. Owner runs the campaign to completion
  await signIn(page, 'alice', 'Alice (owner)');
  await openCampaign(page);
  await perform(page, 'START');
  await caption(page, 'In progress: the owner reports progress');
  await page.getByTestId('action-UPDATE_PROGRESS').click();
  await page.getByTestId('progress').evaluate((el: HTMLInputElement) => {
    el.value = '70';
    el.dispatchEvent(new Event('input', { bubbles: true }));
  });
  await page.waitForTimeout(500);
  await page.getByTestId('confirm').click();
  await expect(page.getByRole('status')).toContainText('done');
  await page.waitForTimeout(PAUSE);
  await perform(page, 'COMPLETE', 'Campaign delivered');
  await caption(page, 'Completed. The audit history shows the full, append-only trail of who did what and when');
  await page.getByTestId('audit').scrollIntoViewIfNeeded();
  await page.waitForTimeout(PAUSE * 2);

  // 5. Admin: configurable routing rules
  await signIn(page, 'admin', 'Admin');
  await page.getByRole('link', { name: 'Approval rules' }).click();
  await caption(page, 'Admins configure routing rules by type, region, priority and budget band');
  await page.getByTestId('rule-preview').locator('input[formcontrolname=budget]').fill('300000');
  await page.getByRole('button', { name: 'Preview route' }).click();
  await expect(page.getByTestId('rule-preview').locator('.route li').first()).toBeVisible();
  await caption(page, 'Preview: a 300k EU email goes MARKETING → FINANCE + LEGAL (parallel) → EXECUTIVE');
  await page.waitForTimeout(PAUSE);
  await page.getByRole('link', { name: 'Campaign types' }).click();
  await page.getByRole('button', { name: /Email campaign/ }).click();
  await caption(page, 'Campaign types define the dynamic form fields and their validation');
  await page.waitForTimeout(PAUSE * 1.5);
});
