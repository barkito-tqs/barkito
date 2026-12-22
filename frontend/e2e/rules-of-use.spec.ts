import { expect, test } from '@playwright/test';
import { addTestCard, registerNewEndUser } from './support/endUser';
import { withTheServiceOpenAllDay } from './support/rules';
import { signInAsStaff } from './support/staff';
import {
  endTheTrip,
  reserveAStandardBoat,
  sailToAnotherDock,
  unlockWithItsCode,
} from './support/trip';

/** Maximum trip durations to switch between, so the change is visible whatever was set before. */
const MAX_TRIP_MINUTES = ['45', '50'] as const;

test.describe(
  'the rules of use the client manager sets reach the end user (US-26, BR12)',
  { tag: '@extended' },
  () => {
    // Also puts the previous rules back after the test, whatever it changed.
    const operator = withTheServiceOpenAllDay();

    test('a new maximum trip duration is the overtime limit of the next trip', async ({
      page,
      browser,
    }) => {
      // The client manager changes the maximum trip duration in the client backoffice.
      const managerContext = await browser.newContext();
      const managerPage = await managerContext.newPage();
      await signInAsStaff(managerPage, 'client-manager');
      // The form starts with default rules; wait for the ones in force before changing them.
      const rulesInForce = managerPage.waitForResponse(
        (r) => r.url().endsWith('/api/v1/rules-of-use') && r.request().method() === 'GET' && r.ok(),
      );
      await managerPage.getByRole('link', { name: 'Rules of use' }).click();
      const current = String(
        ((await (await rulesInForce).json()) as { maxTripMinutes: number }).maxTripMinutes,
      );
      const maxTrip = managerPage.getByLabel('Maximum trip duration (minutes)');
      await expect(maxTrip).toHaveValue(current);
      const newMaxTripMinutes =
        current === MAX_TRIP_MINUTES[0] ? MAX_TRIP_MINUTES[1] : MAX_TRIP_MINUTES[0];
      await maxTrip.fill(newMaxTripMinutes);
      await managerPage.getByRole('button', { name: 'Save Trip Rules' }).click();
      await expect(managerPage.getByText(/^Saved\. The new rules apply/)).toBeVisible();
      await managerContext.close();

      // An end user starts a trip: overtime starts at the new maximum (BR12).
      await registerNewEndUser(page);
      await addTestCard(page);
      const boatCode = await reserveAStandardBoat(page);
      await unlockWithItsCode(page, operator(), boatCode);
      const overtimeFrom = page
        .locator('dt', { hasText: 'Overtime from' })
        .locator('xpath=following-sibling::dd[1]');
      await expect(overtimeFrom).toHaveText(`${newMaxTripMinutes} min`);

      // The trip ends normally, so the boat is moored again for the next test.
      await sailToAnotherDock(page);
      await endTheTrip(page);
    });
  },
);
