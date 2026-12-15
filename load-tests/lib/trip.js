import { check, sleep } from 'k6';
import { Counter, Rate } from 'k6/metrics';
import { CREATED_OR_CONFLICT, DOCK_IDS, FOUND_OR_NONE, get, post } from './api.js';
import { endUsers, giveTestCard, openAllDay, restoreRules, unlockCodes } from './setup.js';

/**
 * The trip loop of an end user (SLO2, and the smoke, stress and soak runs): pick a bookable boat,
 * reserve it, unlock it with its code, end the trip in a free berth of its dock.
 *
 * Run it with BARKITO_MQTT_ENABLED=false (docs/qa/load-tests.md): the boats stay at their dock, so
 * a trip ends at once in the berth its boat has just freed. A 409 when two users race for the same
 * boat or berth is the right answer (SLO4), not an error: the user tries another one.
 */

/** The three steps whose latency SLO2 bounds; their requests carry the tag `slo: trip`. */
export const TRIP_STEPS = ['reserve', 'unlock', 'end_trip'];

/** Trips that went through all three steps: a run where none does proves nothing. */
const tripsCompleted = new Counter('trips_completed');
/** Reservations refused because another user took the boat first; a few are normal, not most. */
const reserveConflicts = new Rate('reserve_conflicts');

const tags = (step) => ({ step, slo: 'trip' });

/** Per-step latency thresholds, the error rate of the trip steps, and at least one trip done. */
export function tripThresholds(p95Ms) {
  return {
    ...Object.fromEntries(TRIP_STEPS.map((s) => [`http_req_duration{step:${s}}`, [`p(95)<${p95Ms}`]])),
    'http_req_failed{slo:trip}': ['rate<0.01'],
    trips_completed: ['count>0'],
  };
}

/**
 * Users with the test card, the unlock codes, and the service open all day. Give one user per
 * virtual user of the whole test: a virtual user takes user number __VU, and two sharing one
 * would end each other's trips. Everything that can
 * fail comes before the rules change, so a failed setup leaves them alone.
 */
export function tripSetup(users) {
  const tokens = endUsers(users);
  tokens.forEach(giveTestCard);
  const codes = unlockCodes();
  return { rules: openAllDay(), tokens, codes };
}

/**
 * Leaves the fleet as it was found: k6 stops virtual users halfway through an iteration when a
 * scenario ramps down or ends, so a trip or a reservation can be left behind, and the boat with it.
 * Each user ends their trip in progress and cancels their reservation; then the rules are put back.
 */
export function tripTeardown({ rules, tokens }) {
  const cleanup = { step: 'setup' };
  try {
    for (const token of tokens) {
      const trip = get('/trips/current', token, cleanup, { responseCallback: FOUND_OR_NONE });
      const berth = trip.status === 200 ? (trip.json('freeBerths') || [])[0] : null;
      if (berth) post('/trips/current/end', { berthId: berth.id }, token, cleanup);
      const reservation = get('/reservations/current', token, cleanup, {
        responseCallback: FOUND_OR_NONE,
      });
      if (reservation.status === 200) {
        post(`/reservations/${reservation.json('id')}/cancel`, {}, token, cleanup);
      }
    }
  } finally {
    restoreRules(rules);
  }
}

/** A bookable boat at a random dock, or null when none is free right now. */
function pickABoat(token) {
  const dock = DOCK_IDS[Math.floor(Math.random() * DOCK_IDS.length)];
  const boats = get(`/docks/${dock}/boats`, token, { step: 'find_boats' }).json() || [];
  return boats.length ? boats[Math.floor(Math.random() * boats.length)] : null;
}

/** Ends the trip in progress in one of its dock's free berths; true once it has ended. */
function endTrip(token) {
  const trip = get('/trips/current', token, { step: 'read_trip' }, { responseCallback: FOUND_OR_NONE });
  if (trip.status !== 200) return false;
  const berths = trip.json('freeBerths') || [];
  if (!berths.length) return false;
  const berth = berths[Math.floor(Math.random() * berths.length)];
  const ended = post('/trips/current/end', { berthId: berth.id }, token, tags('end_trip'), {
    responseCallback: CREATED_OR_CONFLICT,
  });
  const answered = check(ended, {
    'end trip: 200 or 409': (r) => r.status === 200 || r.status === 409,
  });
  return answered && ended.status === 200;
}

/**
 * One trip of the virtual user's end user; true when it went through all three steps. `thinkTime`
 * is false for a run that measures nothing but whether the loop works.
 */
export function tripLoop({ tokens, codes }, { thinkTime = true } = {}) {
  const token = tokens[(__VU - 1) % tokens.length];
  // A trip left in progress by an earlier iteration ends first.
  const current = get('/trips/current', token, { step: 'read_trip' }, { responseCallback: FOUND_OR_NONE });
  if (current.status === 200) {
    if (!endTrip(token)) sleep(1);
    return false;
  }

  const boat = pickABoat(token);
  if (!boat) {
    sleep(1);
    return false;
  }

  const reserved = post('/reservations', { boatId: boat.id }, token, tags('reserve'), {
    responseCallback: CREATED_OR_CONFLICT,
  });
  check(reserved, { 'reserve: 201 or 409': (r) => r.status === 201 || r.status === 409 });
  reserveConflicts.add(reserved.status === 409);
  if (reserved.status !== 201) return false;

  const unlocked = post('/trips', { unlockCode: codes[boat.id], passengers: 1 }, token, tags('unlock'));
  if (!check(unlocked, { 'unlock: 201': (r) => r.status === 201 })) return false;

  // Another user may moor in the chosen berth first: then pick another one.
  let ended = endTrip(token);
  for (let attempt = 1; attempt < 3 && !ended; attempt++) {
    sleep(0.2);
    ended = endTrip(token);
  }
  if (ended) tripsCompleted.add(1);
  // A person walks to the next boat.
  if (thinkTime) sleep(1 + Math.random() * 2);
  return ended;
}
