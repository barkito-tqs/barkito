import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { DOCK_IDS, get } from './lib/api.js';
import { endUsers } from './lib/setup.js';

/**
 * Spike test: a quiet dock list (10 users) is hit by 300 users within 10 s, as when a crowd leaves a
 * concert by the canal; the crowd stays a minute and goes. Errors stay under 1 % throughout, and
 * once the crowd has gone, finding boats is back within SLO1 (p95 < 300 ms).
 */
const QUIET = 10;
const CROWD = 300;
const SLO1_P95_MS = 300;

/** The stages, in seconds; requests after the crowd has gone are tagged `phase: recovery`. */
const BASELINE_S = 30;
const SURGE_S = 10;
const PEAK_S = 60;
const DROP_S = 10;
const RECOVERY_S = 60;
const RECOVERY_FROM_MS = (BASELINE_S + SURGE_S + PEAK_S + DROP_S) * 1000;

export const options = {
  scenarios: {
    spike: {
      executor: 'ramping-vus',
      startVUs: QUIET,
      stages: [
        { duration: `${BASELINE_S}s`, target: QUIET },
        { duration: `${SURGE_S}s`, target: CROWD },
        { duration: `${PEAK_S}s`, target: CROWD },
        { duration: `${DROP_S}s`, target: QUIET },
        { duration: `${RECOVERY_S}s`, target: QUIET },
      ],
    },
  },
  thresholds: {
    'http_req_failed{step:find_boats}': ['rate<0.01'],
    'http_req_duration{phase:recovery}': [`p(95)<${SLO1_P95_MS}`],
    checks: ['rate>0.99'],
  },
};

export function setup() {
  return { tokens: endUsers(CROWD) };
}

export default function ({ tokens }) {
  const elapsedMs = Date.now() - exec.scenario.startTime;
  const phase = elapsedMs >= RECOVERY_FROM_MS ? 'recovery' : 'spike';
  const dock = DOCK_IDS[Math.floor(Math.random() * DOCK_IDS.length)];
  const response = get(`/docks/${dock}/boats`, tokens[(__VU - 1) % tokens.length], {
    step: 'find_boats',
    phase,
  });
  check(response, { 'available boats: 200': (r) => r.status === 200 });
  sleep(1);
}
