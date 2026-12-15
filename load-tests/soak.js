import { tripLoop, tripSetup, tripTeardown, tripThresholds } from './lib/trip.js';

/**
 * Soak test: the SLO2 load (50 users on the trip loop) for 30 minutes. It finds what only shows up
 * with time, such as memory that is never freed or database connections that are not given back:
 * SLO2 must still hold at the end (p95 < 500 ms per step, errors < 1 %).
 */
const USERS = 50;

export const options = {
  teardownTimeout: '5m',
  setupTimeout: '2m',
  scenarios: {
    soak: { executor: 'constant-vus', vus: USERS, duration: __ENV.SOAK_DURATION || '30m' },
  },
  thresholds: {
    ...tripThresholds(500),
    reserve_conflicts: ['rate<0.25'],
  },
};

export const setup = () => tripSetup(USERS);
export const teardown = tripTeardown;
export default tripLoop;
