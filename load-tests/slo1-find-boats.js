import { check, sleep } from 'k6';
import { DOCK_IDS, get } from './lib/api.js';
import { endUsers } from './lib/setup.js';

/**
 * SLO1 (Product Specification 4.2): finding boats is fast. The p95 latency of "available boats by
 * dock" stays under 300 ms with 100 concurrent users.
 */
const USERS = 100;

export const options = {
  scenarios: {
    find_boats: {
      executor: 'constant-vus',
      vus: USERS,
      duration: __ENV.DURATION || '2m',
    },
  },
  thresholds: {
    'http_req_duration{step:find_boats}': ['p(95)<300'],
    'http_req_failed{step:find_boats}': ['rate<0.01'],
    checks: ['rate>0.99'],
  },
};

export function setup() {
  return { tokens: endUsers(USERS) };
}

export default function ({ tokens }) {
  const token = tokens[(__VU - 1) % tokens.length];
  const dock = DOCK_IDS[Math.floor(Math.random() * DOCK_IDS.length)];
  const response = get(`/docks/${dock}/boats`, token, { step: 'find_boats' });
  check(response, { 'available boats: 200': (r) => r.status === 200 });
  // A person looks at the list before choosing another dock.
  sleep(1);
}
