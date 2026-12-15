import { expect, request, type APIRequestContext, type Browser, type Page } from '@playwright/test';

/** Staff accounts of the dev realm (keycloak/barkito-realm.json); their password is a dev one. */
export type StaffUser = 'operator' | 'client-manager';
export type StaffAccount = StaffUser | 'technician' | 'technician-rui';

const STAFF_PASSWORD = process.env.BARKITO_STAFF_PASSWORD ?? 'barkito-staff';

/** A page of each staff area that reads the REST API as soon as it opens. */
const PAGE_THAT_CALLS_THE_API: Record<StaffUser, string> = {
  operator: 'Fleet',
  'client-manager': 'Rules of use',
};

/** Signs a staff user in through the Keycloak page, as a person would. */
export async function signInAsStaff(page: Page, username: StaffAccount): Promise<void> {
  await page.goto('/');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.locator('#username').fill(username);
  await page.locator('#password').fill(STAFF_PASSWORD);
  await page.locator('#kc-login').click();
}

/**
 * The REST API as a staff user. barkito-web only signs in through the Keycloak page, so this signs
 * in there in a browser context of its own, opens a page that reads the API and keeps the bearer
 * token the app sends.
 */
export async function staffApi(browser: Browser, username: StaffUser): Promise<APIRequestContext> {
  const context = await browser.newContext();
  try {
    const page = await context.newPage();
    await signInAsStaff(page, username);
    const link = page.getByRole('link', { name: PAGE_THAT_CALLS_THE_API[username] });
    const apiCall = page.waitForRequest(
      (r) => r.url().includes('/api/v1/') && r.headers()['authorization'] !== undefined,
    );
    await link.click();
    const authorization = (await apiCall).headers()['authorization'];
    const baseURL = new URL(page.url()).origin;
    return await request.newContext({
      baseURL,
      extraHTTPHeaders: { Authorization: authorization },
    });
  } finally {
    await context.close();
  }
}

/** The rules of use (US-26), as GET and PUT /api/v1/rules-of-use take them. */
export interface RulesOfUse {
  maxTripMinutes: number;
  opensAt: string;
  closesAt: string;
  minDriverAge: Record<string, number>;
}

export async function rulesOfUse(api: APIRequestContext): Promise<RulesOfUse> {
  const response = await api.get('/api/v1/rules-of-use');
  expect(response.ok()).toBeTruthy();
  return (await response.json()) as RulesOfUse;
}

export async function changeRulesOfUse(api: APIRequestContext, rules: RulesOfUse): Promise<void> {
  const response = await api.put('/api/v1/rules-of-use', { data: rules });
  expect(response.ok(), await response.text()).toBeTruthy();
}

/** A boat as the operator's fleet list shows it. */
export async function boatOf(
  api: APIRequestContext,
  boatCode: string,
): Promise<{ code: string; state: string; unlockCode: string | null }> {
  const response = await api.get('/api/v1/boats');
  expect(response.ok()).toBeTruthy();
  const boats = (await response.json()) as {
    code: string;
    state: string;
    unlockCode: string | null;
  }[];
  const boat = boats.find((b) => b.code === boatCode);
  expect(boat, boatCode).toBeTruthy();
  return boat!;
}

/** The code printed below a boat's QR code (US-12), which only the operator's API shows. */
export async function unlockCodeOf(api: APIRequestContext, boatCode: string): Promise<string> {
  const { unlockCode } = await boatOf(api, boatCode);
  expect(unlockCode, `unlock code of ${boatCode}`).toBeTruthy();
  return unlockCode!;
}
