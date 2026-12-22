import { check } from 'k6';
import { DOCK_IDS, get } from './lib/api.js';
import { tripLoop, tripSetup, tripTeardown } from './lib/trip.js';

/**
 * Smoke test: one end user finds boats and makes one trip, once. It checks that the system and the
 * scripts work at all before the heavy runs; the workflow runs nothing else when it fails.
 */

/** Enough tries to find a dock with a bookable boat among the six. */
const MAX_ATTEMPTS = 12;

export const options = {
  teardownTimeout: '5m',
  scenarios: {
    smoke: { executor: 'per-vu-iterations', vus: 1, iterations: 1, maxDuration: '1m' },
  },
  thresholds: {
    checks: ['rate==1'],
    trips_completed: ['count==1'],
    'http_req_failed{slo:trip}': ['rate==0'],
  },
};

export const setup = () => tripSetup(1);
export const teardown = tripTeardown;

export default function (data) {
  for (const dock of DOCK_IDS) {
    const boats = get(`/docks/${dock}/boats`, data.tokens[0], { step: 'find_boats' });
    check(boats, { 'available boats: 200': (r) => r.status === 200 });
  }
  // A random dock may have no bookable boat: try again until one trip has gone through.
  let attempts = 0;
  while (attempts < MAX_ATTEMPTS && !tripLoop(data, { thinkTime: false })) {
    attempts++;
  }
}
