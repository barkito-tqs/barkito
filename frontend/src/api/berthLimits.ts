/**
 * The berth limits through the REST API (US-27): the client manager reads and changes how many
 * boats each dock takes (BR14).
 */

import { http } from './http';

/** A dock with its physical berths, its berth limit, the boats moored there and its free berths. */
export interface DockBerths {
  id: string;
  name: string;
  district: string | null;
  berthCount: number;
  berthLimit: number;
  mooredBoats: number;
  freeBerths: number;
}

/** Every dock, by name. */
export function getBerthLimits(): Promise<DockBerths[]> {
  return http.get<DockBerths[]>('/docks/berth-limits');
}

/** Changes the berth limit of a dock; below 0 or above its physical berths it is refused (422). */
export function saveBerthLimit(dockId: string, limit: number): Promise<DockBerths> {
  return http.put<DockBerths>(`/docks/${dockId}/berth-limit`, { limit });
}
