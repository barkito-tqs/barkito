import { expect, test, type APIRequestContext, type Page } from '@playwright/test';
import { addTestCard, registerNewEndUser } from './support/endUser';
import {
  changeRulesOfUse,
  rulesOfUse,
  staffApi,
  unlockCodeOf,
  type RulesOfUse,
} from './support/staff';

/** The trip, the boat sailing to another dock and the receipt take about a minute. */
const BOAT_REACHES_A_DOCK = 90_000;

/** Euros as the web UI shows them, e.g. 1.00 €. */
const euros = (cents: number) =>
  new Intl.NumberFormat('en-IE', { style: 'currency', currency: 'EUR' }).format(cents / 100);

/** Cents from a price the web UI shows. */
const cents = (text: string) => Math.round(Number(text.replace(/[^\d.]/g, '')) * 100);

/** Reserves a STANDARD boat at the first dock that has one bookable, and gives its code. */
async function reserveAStandardBoat(page: Page): Promise<string> {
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

test.describe('the core flow of an end user (US-10, US-12, US-13)', () => {
  let operator: APIRequestContext | undefined;
  let rulesBefore: RulesOfUse | undefined;

  test.beforeAll(async ({ browser }) => {
    // BR6 reads the real clock: open all day, so the test runs at any hour.
    const clientManager = await staffApi(browser, 'client-manager');
    try {
      rulesBefore = await rulesOfUse(clientManager);
      await changeRulesOfUse(clientManager, {
        ...rulesBefore,
        opensAt: '00:00',
        closesAt: '23:59',
      });
    } finally {
      await clientManager.dispose();
    }
    operator = await staffApi(browser, 'operator');
  });

  test.afterAll(async ({ browser }) => {
    try {
      if (rulesBefore) {
        // A token of its own: the one from beforeAll may have expired (5 min) by now.
        const clientManager = await staffApi(browser, 'client-manager');
        try {
          await changeRulesOfUse(clientManager, rulesBefore);
        } finally {
          await clientManager.dispose();
        }
      }
    } finally {
      await operator?.dispose();
    }
  });

  test('reserve a boat, unlock it with its code and end the trip in a free berth', async ({
    page,
  }) => {
    await registerNewEndUser(page);
    await addTestCard(page);

    const boatCode = await reserveAStandardBoat(page);
    // The code printed on the boat's label, which the user reads at the dock.
    const unlockCode = await unlockCodeOf(operator!, boatCode);

    // The reservation counts down on My trip (BR8); the user goes to unlock the boat.
    await page.getByRole('link', { name: 'Scan the QR Code' }).click();
    await page.getByRole('button', { name: 'Type the Code' }).click();
    await page.getByLabel('Code below the QR code').fill(unlockCode);
    await page.getByRole('button', { name: 'Unlock and Start Trip' }).click();

    // The simulator sails the boat to another dock; once it is there, its free berths can be
    // chosen (BR14). Waiting for it to leave first means the trip never ends at the dock it left.
    await expect(page.getByText('Bring the boat to a dock to end your trip.')).toBeVisible({
      timeout: BOAT_REACHES_A_DOCK,
    });
    await expect(page.getByLabel('Berth to moor in')).toBeVisible({
      timeout: BOAT_REACHES_A_DOCK,
    });
    await page.getByRole('button', { name: 'End Trip' }).click();

    await expect(
      page.getByRole('heading', { name: 'Thanks for Sailing with Barkito' }),
    ).toBeVisible();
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
