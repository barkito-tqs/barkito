import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { DOCK_IDS, get } from './lib/api.js';
import { tripLoop, tripSetup, tripTeardown, tripThresholds } from './lib/trip.js';

/**
 * Stress test: three times the load of the SLOs (300 users finding boats, 150 on the trip loop),
 * reached step by step and held for a few minutes. The system may slow down but must not break:
 * errors stay under 1 % and the p95 under 1 s, twice the SLO2 target.
 */
const FINDERS = 300;
const TRAVELLERS = 150;
const STRESS_P95_MS = 1000;
const HOLD = __ENV.DURATION || '3m';
/** The peak starts once both ramps have reached it, 2 min into the run. */
const PEAK_FROM_MS = 2 * 60 * 1000;
const PEAK_UNTIL_MS = PEAK_FROM_MS + seconds(HOLD) * 1000;

/** Seconds of a k6 duration such as "3m", "90s" or "1m30s". */
function seconds(duration) {
  const parts = /^(?:(\d+)m)?(?:(\d+)s)?$/.exec(duration);
  if (!parts) throw new Error(`Unsupported duration ${duration}: use minutes and seconds`);
  return Number(parts[1] || 0) * 60 + Number(parts[2] || 0);
}

const ramp = (target) => [
  { duration: '1m', target: target / 3 },
  { duration: '1m', target },
  { duration: HOLD, target },
  { duration: '30s', target: 0 },
];

/**
 * Tags every request of the iteration with `phase: peak` while both scenarios hold three times the
 * SLO load, so the thresholds judge the peak and not the ramps.
 */
function tagThePhase() {
  const elapsedMs = Date.now() - exec.scenario.startTime;
  exec.vu.metrics.tags.phase =
    elapsedMs >= PEAK_FROM_MS && elapsedMs < PEAK_UNTIL_MS ? 'peak' : 'ramp';
}

/** The trip thresholds, on the requests made at the peak only. */
const peakTripThresholds = Object.fromEntries(
  Object.entries(tripThresholds(STRESS_P95_MS)).map(([metric, rules]) => [
    metric.endsWith('}') ? metric.replace(/}$/, ',phase:peak}') : metric,
    rules,
  ]),
);

export const options = {
  teardownTimeout: '5m',
  setupTimeout: '5m',
  scenarios: {
    find_boats: { executor: 'ramping-vus', stages: ramp(FINDERS), exec: 'findBoats' },
    trip_loop: { executor: 'ramping-vus', stages: ramp(TRAVELLERS), exec: 'travel' },
  },
  thresholds: {
    'http_req_duration{step:find_boats,phase:peak}': [`p(95)<${STRESS_P95_MS}`],
    'http_req_failed{step:find_boats,phase:peak}': ['rate<0.01'],
    ...peakTripThresholds,
    // Errors count over the whole run too: breaking while ramping up is still breaking.
    'http_req_failed{slo:trip}': ['rate<0.01'],
  },
};

// k6 numbers the virtual users of both scenarios together (1 to 450): one end user each, so two
// virtual users never share an account and end each other's trip.
export const setup = () => tripSetup(FINDERS + TRAVELLERS);

export const teardown = tripTeardown;

export function findBoats({ tokens }) {
  tagThePhase();
  const dock = DOCK_IDS[Math.floor(Math.random() * DOCK_IDS.length)];
  const response = get(`/docks/${dock}/boats`, tokens[(__VU - 1) % tokens.length], {
    step: 'find_boats',
  });
  check(response, { 'available boats: 200': (r) => r.status === 200 });
  sleep(1);
}

export function travel(data) {
  tagThePhase();
  tripLoop(data);
}
