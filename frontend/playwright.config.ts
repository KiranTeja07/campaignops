import { defineConfig, devices } from '@playwright/test';

/**
 * Browser journeys against a running stack (backend with demo seed + this UI).
 * Local: `npm start` + backend, then `npm run e2e` (uses installed Chrome).
 * CI/Docker: set E2E_BASE_URL and PW_CHANNEL="" after `npx playwright install chromium`.
 */
const channel = process.env['PW_CHANNEL'] ?? 'chrome';

export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  workers: 1,
  retries: process.env['CI'] ? 1 : 0,
  reporter: [['list'], ['html', { open: 'never', outputFolder: 'playwright-report' }]],
  use: {
    baseURL: process.env['E2E_BASE_URL'] ?? 'http://localhost:4200',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chrome', use: { ...devices['Desktop Chrome'], ...(channel ? { channel } : {}) } }],
});
