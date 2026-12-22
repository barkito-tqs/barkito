import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';
import { DOCK_IDS, expectStatus, get, post } from './lib/api.js';
import { endUsers, giveTestCard, openAllDay, restoreRules } from './lib/setup.js';

/**
 * SLO4 (Product Specification 4.2): a boat is never reserved twice. 50 users reserve the same boat
 * at the same instant: exactly 1 reservation succeeds and the other 49 are refused with 409.
 */
const USERS = 50;
/** Time for every virtual user to be ready before the shared start instant. */
const START_DELAY_MS = 5000;

const won = new Counter('reservations_won');
const refused = new Counter('reservations_refused');

export const options = {
  setupTimeout: '2m',
  scenarios: {
    same_boat: {
      executor: 'per-vu-iterations',
      vus: USERS,
      iterations: 1,
      maxDuration: '1m',
    },
  },
  thresholds: {
    reservations_won: ['count==1'],
    reservations_refused: [`count==${USERS - 1}`],
    checks: ['rate==1'],
  },
};

export function setup() {
  // Everything that can fail comes before the rules change, so a failed setup leaves them alone.
  const tokens = endUsers(USERS);
  tokens.forEach(giveTestCard);
  const boat = DOCK_IDS.flatMap(
    (dock) => expectStatus(get(`/docks/${dock}/boats`, tokens[0], { step: 'setup' }), 200, 'boats').json(),
  )[0];
  if (!boat) throw new Error('No bookable boat to race for');
  const rules = openAllDay();
  return { rules, tokens, boatId: boat.id, startAt: Date.now() + START_DELAY_MS };
}

export default function ({ tokens, boatId, startAt }) {
  sleep(Math.max(0, startAt - Date.now()) / 1000);
  const response = post('/reservations', { boatId }, tokens[__VU - 1], { step: 'reserve' });
  check(response, { 'reserve: 201 or 409': (r) => r.status === 201 || r.status === 409 });
  if (response.status === 201) won.add(1);
  if (response.status === 409) refused.add(1);
}

/** Cancels the winner's reservation and puts the rules back, so the boat is bookable again. */
export function teardown({ rules, tokens }) {
  try {
    for (const token of tokens) {
      const current = get('/reservations/current', token, { step: 'setup' });
      if (current.status === 200) {
        post(`/reservations/${current.json('id')}/cancel`, {}, token, { step: 'setup' });
      }
    }
  } finally {
    restoreRules(rules);
  }
}
