import { expect, test } from '@playwright/test';
import { addTestCard, registerNewEndUser } from './support/endUser';
import { withTheServiceOpenAllDay } from './support/rules';
import {
  endTheTrip,
  reserveAStandardBoat,
  sailToAnotherDock,
  unlockWithItsCode,
} from './support/trip';

/** Euros as the web UI shows them, e.g. 1.00 €. */
const euros = (cents: number) =>
  new Intl.NumberFormat('en-IE', { style: 'currency', currency: 'EUR' }).format(cents / 100);

/** Cents from a price the web UI shows. */
const cents = (text: string) => Math.round(Number(text.replace(/[^\d.]/g, '')) * 100);

test.describe('the core flow of an end user (US-10, US-12, US-13)', { tag: '@critical' }, () => {
  const operator = withTheServiceOpenAllDay();

  test('reserve a boat, unlock it with its code and end the trip in a free berth', async ({
    page,
  }) => {
    await registerNewEndUser(page);
    await addTestCard(page);

    const boatCode = await reserveAStandardBoat(page);
    // The reservation counts down on My trip (BR8); the user goes to unlock the boat.
    await unlockWithItsCode(page, operator(), boatCode);
    await sailToAnotherDock(page);
    await endTheTrip(page);

    const receipt = page.locator('article.receipt');
    await expect(receipt.getByText(boatCode)).toBeVisible();
    const line = (term: string | RegExp) =>
      receipt.locator('dt', { hasText: term }).locator('xpath=following-sibling::dd[1]');

    // BR11: STANDARD unlock fee; BR8: one started minute of hold at 0.25 €.
    await expect(line('Unlock fee')).toHaveText(euros(100));
    await expect(line('Hold fee')).toHaveText(euros(25));
    // BR11: 0.50 € per started minute; how many depends on how long the boat took to reach a dock.
    const perMinute = euros(50).replace('.', '\\.');
    await expect(line(new RegExp(`^\\d+ min × ${perMinute}$`))).toBeVisible();
    const lines = await receipt.locator('dd').allTextContents();
    const total = cents(lines.at(-1)!);
    const sum = lines.slice(0, -1).reduce((acc, text) => acc + cents(text), 0);
    expect(total).toBe(sum);
  });
});
