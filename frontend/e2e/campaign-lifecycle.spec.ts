import { Page, expect, test } from '@playwright/test';

import { act, login, logout, openCampaign, uniqueTitle } from './support';

async function fillEmailRequest(page: Page, title: string, budget: number): Promise<void> {
  await page.getByTestId('title').fill(title);
  await page.getByTestId('type').selectOption('EMAIL');
  await page.getByTestId('budget').fill(String(budget));
  await page.locator('select[formcontrolname=region]').selectOption('NA');
  await page.locator('input[formcontrolname=startDate]').fill('2027-03-01');
  await page.locator('input[formcontrolname=endDate]').fill('2027-03-31');
  await page.getByTestId('field-audienceSegment').selectOption('Loyalty members');
  await page.getByTestId('field-subjectLine').fill('Your rewards are waiting');
  await page.getByTestId('field-sendVolume').fill('25000');
  await page.locator('#f-senderEmail').fill('news@example.com');
}

test.describe.serial('campaign lifecycle', () => {
  const title = uniqueTitle('E2E Email');

  test('requester sees validation, the live approval route, and submits', async ({ page }) => {
    await login(page, 'alice');
    await page.getByRole('link', { name: 'New request' }).first().click();

    await page.getByTestId('title').fill(title);
    await page.getByTestId('submit').click();
    await expect(page.getByText('Complete all required fields before submitting for approval.')).toBeVisible();
    await expect(page.getByText('Subject line is required')).toBeVisible();

    await fillEmailRequest(page, title, 60000);
    const route = page.getByTestId('route-preview');
    await expect(route).toContainText('MARKETING');
    await expect(route).toContainText('FINANCE');

    await page.getByTestId('submit').click();
    await expect(page.getByTestId('campaign-title')).toHaveText(title);
    await expect(page.locator('.badge').first()).toHaveText('Submitted');
    await expect(page.getByTestId('audit')).toContainText('Submitted');
  });

  test('step-1 approver gets notified, approves; finance cannot jump ahead before that', async ({ page }) => {
    await login(page, 'carol');
    await openCampaign(page, title);
    await expect(page.getByText('Nothing for you to do here right now.')).toBeVisible();
    await logout(page);

    await login(page, 'bob');
    await expect(page.getByTestId('unread-count')).toBeVisible();
    await page.getByRole('link', { name: 'Approvals' }).click();
    const row = page.getByTestId('inbox-table').locator('tr', { hasText: title });
    await expect(row).toContainText('MARKETING');
    await row.getByRole('link', { name: 'Review' }).click();
    await act(page, 'APPROVE', 'Creative looks good');
    await expect(page.locator('.active-row')).toContainText('FINANCE');
  });

  test('finance approves and the owner can run the campaign to completion', async ({ page }) => {
    await login(page, 'carol');
    await openCampaign(page, title);
    await act(page, 'APPROVE');
    await expect(page.locator('.badge').first()).toHaveText('Approved');
    await logout(page);

    await login(page, 'alice');
    await page.getByRole('button', { name: 'Notifications' }).click();
    await expect(page.locator('.bell-panel')).toContainText(title);

    await openCampaign(page, title);
    await act(page, 'START');
    await page.getByTestId('action-UPDATE_PROGRESS').click();
    await page.getByTestId('progress').evaluate((el: HTMLInputElement) => {
      el.value = '60';
      el.dispatchEvent(new Event('input', { bubbles: true }));
    });
    await page.getByTestId('confirm').click();
    await expect(page.getByText('60%').first()).toBeVisible();
    await act(page, 'COMPLETE', 'Wrapped up');
    await expect(page.locator('.badge').first()).toHaveText('Completed');

    const audit = page.getByTestId('audit');
    for (const entry of ['Created', 'Submitted', 'Approval granted', 'Approved', 'Started', 'Progress updated', 'Completed']) {
      await expect(audit).toContainText(entry);
    }
  });
});

test.describe.serial('rejection and rework', () => {
  const title = uniqueTitle('E2E Rework');

  test('approver must explain a rejection; owner reopens and edits', async ({ page }) => {
    await login(page, 'alice');
    await page.goto('/campaigns/new');
    await fillEmailRequest(page, title, 5000);
    await page.getByTestId('submit').click();
    await expect(page.getByTestId('campaign-title')).toHaveText(title);
    await logout(page);

    await login(page, 'maria');
    await openCampaign(page, title);
    await page.getByTestId('action-REJECT').click();
    await page.getByTestId('confirm').click();
    await expect(page.getByText('A comment is required when rejecting')).toBeVisible();
    await page.getByTestId('comment').fill('Subject line needs legal review');
    await page.getByTestId('confirm').click();
    await expect(page.locator('.badge').first()).toHaveText('Rejected');
    await logout(page);

    await login(page, 'alice');
    await openCampaign(page, title);
    await expect(page.getByTestId('audit')).toContainText('Subject line needs legal review');
    await act(page, 'REOPEN');
    await page.getByRole('link', { name: 'Edit draft' }).click();
    await page.getByTestId('field-subjectLine').fill('Updated subject');
    await page.getByTestId('save-draft').click();
    await expect(page.getByTestId('campaign-title')).toHaveText(title);
    await expect(page.getByText('Updated subject')).toBeVisible();
  });
});

test('approver-only users cannot reach admin or request pages', async ({ page }) => {
  await login(page, 'dave');
  await expect(page.getByRole('link', { name: 'New request' })).toHaveCount(0);
  await page.goto('/admin/rules');
  await expect(page).toHaveURL(/\/campaigns$/);
});
