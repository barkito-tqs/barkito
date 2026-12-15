import { endUserToken, staffToken } from './tokens.js';
import { expectStatus, get, post, put } from './api.js';

/**
 * Preparation shared by the scripts. Requests made here carry the tag `step: setup`, so the SLO
 * thresholds, which filter on their own steps, never count them.
 */
const SETUP = { step: 'setup' };

/** End users of this run only, so no history of an earlier run (BR2, BR9) leaks in. */
export function endUsers(count) {
  const run = `${Date.now().toString(36)}${Math.floor(Math.random() * 1e4)}`;
  return Array.from({ length: count }, (_, i) => endUserToken(`k6-${run}-${i + 1}`));
}

/** Saves the test card of the FAKE payment gateway (US-16): reserving and unlocking need one. */
export function giveTestCard(token) {
  const setupIntent = expectStatus(post('/payment-method/setup-intent', {}, token, SETUP), 201, 'card setup');
  const { setupId, mode } = setupIntent.json();
  if (mode !== 'FAKE') {
    throw new Error(`The payment gateway is ${mode}: run the load tests without a Stripe key`);
  }
  expectStatus(put('/payment-method', { setupId }, token, SETUP), 200, 'save card');
}

/**
 * Opens the service all day (BR6 reads the real clock, so a run at night would be refused) and
 * returns the rules in force, for restoreRules to put back.
 */
export function openAllDay() {
  const manager = staffToken('CLIENT_MANAGER');
  const rules = expectStatus(get('/rules-of-use', manager, SETUP), 200, 'read rules').json();
  expectStatus(
    put('/rules-of-use', { ...rules, opensAt: '00:00', closesAt: '23:59' }, manager, SETUP),
    200,
    'open all day',
  );
  return rules;
}

export function restoreRules(rules) {
  if (rules) {
    expectStatus(put('/rules-of-use', rules, staffToken('CLIENT_MANAGER'), SETUP), 200, 'restore rules');
  }
}

/** The unlock code of every boat, by boat id: the code printed on its label (US-12). */
export function unlockCodes() {
  const boats = expectStatus(get('/boats', staffToken('OPERATOR'), SETUP), 200, 'list boats').json();
  return Object.fromEntries(boats.map((b) => [b.id, b.unlockCode]));
}
