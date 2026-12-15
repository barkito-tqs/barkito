import { tripLoop, tripSetup, tripTeardown, tripThresholds } from './lib/trip.js';

/**
 * SLO2 (Product Specification 4.2): the trip loop is fast. With 50 concurrent users, the p95
 * latency of each step (reserve, unlock, end trip) stays under 500 ms, with an error rate under 1 %.
 * The loop itself, and why a 409 is not an error, are in lib/trip.js.
 */
const USERS = 50;

export const options = {
  teardownTimeout: '5m',
  setupTimeout: '2m',
  scenarios: {
    trip_loop: {
      executor: 'constant-vus',
      vus: USERS,
      duration: __ENV.DURATION || '2m',
    },
  },
  thresholds: {
    ...tripThresholds(500),
    // A few users racing for one boat is normal; most reservations refused is not.
    reserve_conflicts: ['rate<0.25'],
  },
};

export const setup = () => tripSetup(USERS);
export const teardown = tripTeardown;
export default tripLoop;
