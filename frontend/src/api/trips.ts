/**
 * Unlocking a boat (US-12) and ending a trip (US-13) through the REST API. The customer is the signed-in user of the token, so no
 * user id is sent.
 */

import { toMapPoint } from '../domain/geo';
import type { BoatState, BoatType, ProblemCategory } from '../domain/types';

export type { ProblemCategory };
import { ApiError, http } from './http';

/** A berth the trip can end in. */
export interface FreeBerth {
  id: string;
  number: number;
}

/**
 * The price of an ended trip, shown apart: the unlock fee, the minutes up to the maximum, the
 * overtime minutes past it, the hold fee of its reservation and the recovery fee of an abandoned
 * trip, then the total, in cents (BR8, BR11, BR12, BR15).
 */
export interface ApiTripPrice {
  unlockCents: number;
  normalMinutes: number;
  minutesCents: number;
  overtimeMinutes: number;
  overtimeCents: number;
  holdFeeCents: number;
  /** BR15: charged when an abandoned trip ended outside a dock; 0 when there is none. */
  recoveryFeeCents: number;
  totalCents: number;
}

/**
 * The user's trip, with the boat's state and battery now (null before its first reading) and its
 * maximum duration before overtime (BR12). Once it ends, `endedAt`, the total and its breakdown are
 * set (BR11); a trip that ended before the breakdown was stored has only the total. While it is in
 * progress, the dock the boat reports being at (null on the canal) and its free berths, where the
 * user chooses to end it (BR14).
 */
export interface ApiTrip {
  id: string;
  boatId: string;
  boatCode: string;
  boatType: BoatType;
  boatState: BoatState;
  batteryPercent: number | null;
  status: 'IN_PROGRESS' | 'ENDED';
  startedAt: string;
  endedAt: string | null;
  maxMinutes: number;
  /** The people on board, driver included (BR4). */
  passengers: number;
  priceCents: number | null;
  price: ApiTripPrice | null;
  dockId: string | null;
  freeBerths: FreeBerth[];
}

interface FreeBerthsResponse {
  dockId: string;
  name: string;
  latitude: number;
  longitude: number;
  freeBerths: number;
}

/** A dock and how many boats it can still take, placed on the canal map (BR14). */
export interface DockFreeBerths extends FreeBerthsResponse {
  x: number;
  y: number;
}

export async function freeBerthsPerDock(): Promise<DockFreeBerths[]> {
  const docks = await http.get<FreeBerthsResponse[]>('/docks/free-berths');
  return docks.map((dock) => ({ ...dock, ...toMapPoint(dock.latitude, dock.longitude) }));
}

/**
 * US-29: an ended trip on the user's dashboard: its boat, the names of the docks it went from and
 * to, when, and its price as charged (BR8, BR11, BR12). `startDock` is null when it was not
 * recorded; `endDock` is null when the trip did not end in a berth.
 */
export interface ApiPastTrip {
  id: string;
  boatCode: string;
  boatType: BoatType;
  startDock: string | null;
  endDock: string | null;
  startedAt: string;
  endedAt: string;
  price: ApiTripPrice;
}

/** US-29: the user's ended trips, the last one to end first. */
export function pastTrips(): Promise<ApiPastTrip[]> {
  return http.get<ApiPastTrip[]>('/trips');
}

/** The user's trip in progress, or null when there is none. */
export async function currentTrip(): Promise<ApiTrip | null> {
  try {
    return await http.get<ApiTrip>('/trips/current');
  } catch (e) {
    if (e instanceof ApiError && e.status === 404) return null;
    throw e;
  }
}

/**
 * US-12: unlocks the boat whose QR code holds this code (or which has it printed below the QR
 * code), with this many people on board, and gives back the trip it started.
 */
export function unlockBoat(unlockCode: string, passengers: number): Promise<ApiTrip> {
  return http.post<ApiTrip>('/trips', { unlockCode, passengers });
}

/** US-38: a problem the user reports with the boat when ending the trip; the note is optional. */
export interface ReportedProblem {
  category: ProblemCategory;
  note?: string;
}

/**
 * Ends the trip in the berth the user chose (BR14), reporting a problem with the boat if any
 * (US-38), and gives it back ended.
 */
export function endCurrentTrip(berthId: string, problem?: ReportedProblem): Promise<ApiTrip> {
  return http.post<ApiTrip>('/trips/current/end', problem ? { berthId, problem } : { berthId });
}

/** BR14: why the trip cannot end in the chosen berth. */
export type TripEndReason =
  'NOT_MOORED' | 'WRONG_DOCK' | 'BERTH_NOT_IN_SERVICE' | 'DOCK_FULL' | 'BERTH_TAKEN';

/** The nearest dock with a free berth, measured from the boat. */
export interface NearestDock {
  dockId: string;
  name: string;
  latitude: number;
  longitude: number;
  freeBerths: number;
  distanceMetres: number;
}

export interface TripEndRefusal {
  message: string;
  reason: TripEndReason;
  /** Null when no dock has a free berth. */
  nearestDock: NearestDock | null;
}

/** The refusal in a 409 from ending the trip (BR14), or null for any other error. */
export function tripEndRefusalOf(error: unknown): TripEndRefusal | null {
  if (!(error instanceof ApiError) || error.status !== 409) return null;
  return {
    message: error.message,
    reason: error.problem.reason as TripEndReason,
    nearestDock: (error.problem.nearestDock as NearestDock | undefined) ?? null,
  };
}
