import { expect, type Page } from '@playwright/test';

/**
 * Registers a new end user through the Keycloak page, as a person would, and comes back to the app
 * signed in. A new account has no trips, no debt and no card, so a test owes nothing to the others.
 */
export async function registerNewEndUser(page: Page): Promise<void> {
  const id = `e2e-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
  // A throwaway password for a throwaway account on the local stack.
  const password = `Pw-${id}`;

  await page.goto('/');
  await page.getByRole('button', { name: 'Create an account' }).click();
  await page.locator('#username').fill(id);
  await page.locator('#password').fill(password);
  await page.locator('#password-confirm').fill(password);
  await page.locator('#email').fill(`${id}@example.test`);
  await page.locator('#firstName').fill('E2E');
  await page.locator('#lastName').fill('Sailor');
  // An adult, so that BR1 (minimum driver age) allows every boat type.
  await page.locator('#birthdate').fill('1990-05-15');
  await page.locator('input[type=submit]').click();

  // Keycloak sends the browser back to the app, signed in, on the end user's home.
  await expect(page.getByRole('link', { name: 'Wallet' })).toBeVisible();
}

/** Saves the test card of the fake payment gateway (US-16), needed to reserve or unlock. */
export async function addTestCard(page: Page): Promise<void> {
  await page.getByRole('link', { name: 'Wallet' }).click();
  await page.getByRole('button', { name: 'Add Card' }).click();
  await page.getByRole('button', { name: 'Use Test Card' }).click();
  await expect(page.getByText(/ending \d{4}/)).toBeVisible();
}
