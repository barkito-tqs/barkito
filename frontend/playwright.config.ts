import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end tests (BRK-1440): Chromium drives the web UI of the whole system, started with Docker
 * Compose (docs/qa/e2e-tests.md). They do not start it themselves.
 * BRK-3337: each spec is tagged @critical (runs on every PR to develop) or @extended (also on the
 * release PR to main); `npm run test:e2e -- --grep @critical` runs only the critical ones.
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
  // BRK-3337: on CI a failed test runs once more; one that passes then is reported as flaky.
  retries: process.env.CI ? 1 : 0,
  // BRK-3337: on CI the github reporter also annotates the run, so a flaky test shows on the PR
  reporter: process.env.CI ? [['list'], ['github'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:3000',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
