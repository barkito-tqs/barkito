import { test, type APIRequestContext } from '@playwright/test';
import { changeRulesOfUse, rulesOfUse, staffApi, type RulesOfUse } from './staff';

/**
 * Registers hooks that open the service all day for the tests of a describe block (BR6 reads the
 * real clock, so a run at night would be refused) and put the rules of use back after, whatever
 * the tests changed. Gives the operator's API for the tests to use.
 */
export function withTheServiceOpenAllDay(): () => APIRequestContext {
  let operator: APIRequestContext | undefined;
  let rulesBefore: RulesOfUse | undefined;

  test.beforeAll(async ({ browser }) => {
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

  return () => operator!;
}
