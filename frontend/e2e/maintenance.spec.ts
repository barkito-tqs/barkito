import { expect, test } from '@playwright/test';
import { addTestCard, registerNewEndUser } from './support/endUser';
import { withTheServiceOpenAllDay } from './support/rules';
import { boatOf, signInAsStaff } from './support/staff';
import {
  endTheTrip,
  reserveAStandardBoat,
  sailToAnotherDock,
  unlockWithItsCode,
} from './support/trip';

/** The Field Technicians of the dev realm: the name the operator sees, and their Keycloak user. */
const TECHNICIANS = { 'Tiago Ferreira': 'technician', 'Rui Matos': 'technician-rui' } as const;
type TechnicianName = keyof typeof TECHNICIANS;

test.describe(
  'a problem reported with a boat is repaired (US-38, US-21, US-23, US-22)',
  { tag: '@extended' },
  () => {
    const operator = withTheServiceOpenAllDay();

    test('the user reports it, the operator assigns a technician, the technician closes the ticket', async ({
      page,
      browser,
    }) => {
      // The end user reports a problem as they end their trip (US-38): the boat needs a repair.
      await registerNewEndUser(page);
      await addTestCard(page);
      const boatCode = await reserveAStandardBoat(page);
      await unlockWithItsCode(page, operator(), boatCode);
      await sailToAnotherDock(page);
      await page.getByLabel('Report a problem with the boat').check();
      await page.getByLabel('What is wrong?').selectOption('ENGINE');
      await page
        .getByLabel('Tell us more (optional)')
        .fill('The engine stops when it goes faster.');
      await endTheTrip(page);
      await expect
        .poll(async () => (await boatOf(operator(), boatCode)).state)
        .toBe('REPAIR_REQUIRED');

      // A REPAIR ticket opened and assigned by itself (US-21); the operator gives it to the other
      // Field Technician (US-23), so the reassignment changes something.
      const operatorContext = await browser.newContext();
      const operatorPage = await operatorContext.newPage();
      await signInAsStaff(operatorPage, 'operator');
      // The page starts with sample technicians; wait for the real ones before choosing.
      const realTechnicians = operatorPage.waitForResponse(
        (r) => r.url().endsWith('/api/v1/technicians') && r.ok(),
      );
      await operatorPage.getByRole('link', { name: 'Tickets', exact: true }).click();
      await realTechnicians;
      const technicianOfTicket = operatorPage
        .getByRole('row')
        .filter({ hasText: boatCode })
        .getByRole('combobox');
      const assigned = (await technicianOfTicket.locator('option:checked').textContent()) ?? '';
      const other: TechnicianName = assigned === 'Rui Matos' ? 'Tiago Ferreira' : 'Rui Matos';
      const reassigned = operatorPage.waitForResponse(
        (r) => r.url().endsWith('/technician') && r.request().method() === 'PUT',
      );
      await technicianOfTicket.selectOption({ label: other });
      expect((await reassigned).ok()).toBeTruthy();
      await expect(technicianOfTicket.locator('option:checked')).toHaveText(other);
      await operatorContext.close();

      // The technician sees what the user reported and closes the ticket once repaired (US-22).
      const technicianContext = await browser.newContext();
      const technicianPage = await technicianContext.newPage();
      await signInAsStaff(technicianPage, TECHNICIANS[other]);
      await technicianPage.getByRole('link', { name: boatCode }).click();
      await expect(technicianPage.getByText('The engine stops when it goes faster.')).toBeVisible();
      await technicianPage.getByRole('button', { name: 'Close Ticket' }).click();
      await expect(technicianPage).toHaveURL(/\/my-tickets$/);
      await technicianContext.close();

      // Back at its dock, plugged in and charged, the boat is in service again (BR20).
      await expect.poll(async () => (await boatOf(operator(), boatCode)).state).toBe('AVAILABLE');
    });
  },
);
