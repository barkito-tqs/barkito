/**
 * Reservations through the REST API (US-10). The customer is the signed-in user of the token, so
 * no user id is sent.
 */

import type { BoatType } from '../domain/types';
import { ApiError, http } from './http';

/** A boat an end user can book at a dock (US-09). */
export interface AvailableBoat {
  id: string;
  code: string;
  type: BoatType;
  batteryPercent: number;
}

/** The user's reservation, held until `expiresAt` (BR8). */
export interface ActiveReservation {
  id: string;
  boatId: string;
  boatCode: string;
  boatType: BoatType;
  /** Where the boat is moored; null when telemetry has not placed it in a berth. */
  dockId: string | null;
  status: 'ACTIVE' | 'CONVERTED' | 'CANCELLED' | 'EXPIRED';
  startedAt: string;
  expiresAt: string;
}

export function availableBoats(dockId: string): Promise<AvailableBoat[]> {
  return http.get<AvailableBoat[]>(`/docks/${encodeURIComponent(dockId)}/boats`);
}

export function reserveBoat(boatId: string): Promise<ActiveReservation> {
  return http.post<ActiveReservation>('/reservations', { boatId });
}

/** The user's active reservation, or null when there is none. */
export async function currentReservation(): Promise<ActiveReservation | null> {
  try {
    return await http.get<ActiveReservation>('/reservations/current');
  } catch (e) {
    if (e instanceof ApiError && e.status === 404) return null;
    throw e;
  }
}
