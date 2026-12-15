import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end tests (BRK-1440): Chromium drives the web UI of the whole system, started with Docker
 * Compose (docs/qa/e2e-tests.md). They do not start it themselves.
 */
export default defineConfig({
  testDir: './e2e',
  // One trip takes about a minute: the boat sails to another dock before the trip can end.
  timeout: 3 * 60_000,
  expect: { timeout: 10_000 },
  // The tests share the fleet and the rules of use, so they run one at a time.
  workers: 1,
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  retries: 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:3000',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
