import { expect, type APIRequestContext, type Page } from '@playwright/test';
import { unlockCodeOf } from './staff';

/** The simulator's E2E mode sails a boat to another dock in 13–36 s; the trip page reads it every 5 s. */
export const BOAT_REACHES_A_DOCK = 90_000;

/** Reserves a STANDARD boat at the first dock that has one bookable, and gives its code. */
export async function reserveAStandardBoat(page: Page): Promise<string> {
  await page.goto('/boats?type=STANDARD');
  // The docks list counts the bookable boats of the chosen type at each dock.
  await page
    .getByRole('region', { name: 'Docks' })
    .getByRole('link')
    .filter({ hasText: /\d+ boats?$/ })
    .first()
    .click();
  const reserve = page.getByRole('button', { name: /^Reserve BK-\d+$/ }).first();
  const boatCode = /BK-\d+/.exec((await reserve.textContent()) ?? '')![0];
  await reserve.click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: `Reserve ${boatCode}` })
    .click();
  return boatCode;
}

/**
 * From the reservation countdown, unlocks the boat by typing the code printed on its label, which
 * the operator's API gives since a test cannot look at the boat.
 */
export async function unlockWithItsCode(
  page: Page,
  operator: APIRequestContext,
  boatCode: string,
): Promise<void> {
  const unlockCode = await unlockCodeOf(operator, boatCode);
  await page.getByRole('link', { name: 'Scan the QR Code' }).click();
  await page.getByRole('button', { name: 'Type the Code' }).click();
  await page.getByLabel('Code below the QR code').fill(unlockCode);
  await page.getByRole('button', { name: 'Unlock and Start Trip' }).click();
}

/**
 * Waits for the simulator to sail the boat to another dock, until its free berths can be chosen
 * (BR14). Waiting for it to leave first means the trip never ends at the dock it left.
 */
export async function sailToAnotherDock(page: Page): Promise<void> {
  await expect(page.getByText('Bring the boat to a dock to end your trip.')).toBeVisible({
    timeout: BOAT_REACHES_A_DOCK,
  });
  await expect(page.getByLabel('Berth to moor in')).toBeVisible({ timeout: BOAT_REACHES_A_DOCK });
}

export async function endTheTrip(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'End Trip' }).click();
  await expect(
    page.getByRole('heading', { name: 'Thanks for Sailing with Barkito' }),
  ).toBeVisible();
}
