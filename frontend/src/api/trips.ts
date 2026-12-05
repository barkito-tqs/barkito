/**
 * Ending a trip through the REST API (US-13). The customer is the signed-in user of the token, so no
 * user id is sent.
 */

import { toMapPoint } from '../domain/geo';
import type { BoatState, BoatType } from '../domain/types';
import { ApiError, http } from './http';

/** A berth the trip can end in. */
export interface FreeBerth {
  id: string;
  number: number;
}

/**
 * The user's trip, with the boat's state and battery now (null before its first reading). Once it
 * ends, `endedAt` and the price in cents are set (BR11). While it is in progress, the dock the boat
 * reports being at (null on the canal) and its free berths, where the user chooses to end it (BR14).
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
  priceCents: number | null;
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

/** A dock and how many of its berths in service are free, placed on the canal map (BR14). */
export interface DockFreeBerths extends FreeBerthsResponse {
  x: number;
  y: number;
}

export async function freeBerthsPerDock(): Promise<DockFreeBerths[]> {
  const docks = await http.get<FreeBerthsResponse[]>('/docks/free-berths');
  return docks.map((dock) => ({ ...dock, ...toMapPoint(dock.latitude, dock.longitude) }));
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

/** Ends the trip in the berth the user chose (BR14), and gives it back ended. */
export function endCurrentTrip(berthId: string): Promise<ApiTrip> {
  return http.post<ApiTrip>('/trips/current/end', { berthId });
}

/** BR14: why the trip cannot end in the chosen berth. */
export type TripEndReason = 'NOT_MOORED' | 'WRONG_DOCK' | 'BERTH_NOT_IN_SERVICE' | 'BERTH_TAKEN';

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
