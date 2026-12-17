import { Page, expect } from '@playwright/test';

export const PASSWORD = process.env['E2E_PASSWORD'] ?? 'password123';

export async function login(page: Page, username: string): Promise<void> {
  await page.goto('/login');
  await page.evaluate(() => localStorage.clear());
  await page.goto('/login');
  await page.getByTestId('username').fill(username);
  await page.getByTestId('password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/campaigns$/);
}

export async function logout(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/login/);
}

/** Opens a campaign from the list by searching for its unique title. */
export async function openCampaign(page: Page, title: string): Promise<void> {
  await page.goto('/campaigns');
  await page.getByTestId('search').fill(title);
  await page.getByRole('link', { name: title }).click();
  await expect(page.getByTestId('campaign-title')).toHaveText(title);
}

export async function act(page: Page, action: string, comment?: string): Promise<void> {
  await page.getByTestId(`action-${action}`).click();
  if (comment) {
    await page.getByTestId('comment').fill(comment);
  }
  await page.getByTestId('confirm').click();
  await expect(page.getByRole('status')).toContainText('done');
}

export function uniqueTitle(prefix: string): string {
  return `${prefix} ${Date.now().toString(36).toUpperCase()}`;
}
