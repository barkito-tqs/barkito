/**
 * The SLA deadlines through the REST API (US-28): the client manager reads and changes the time to
 * close a ticket of each type, in whole minutes (BR18).
 */

import type { SlaDeadlines } from '../domain/types';
import { http } from './http';

export type { SlaDeadlines };

export function getSlaDeadlines(): Promise<SlaDeadlines> {
  return http.get<SlaDeadlines>('/sla-deadlines');
}

/** Replaces every deadline; a value outside the limits is refused with 422. */
export function saveSlaDeadlines(deadlines: SlaDeadlines): Promise<SlaDeadlines> {
  return http.put<SlaDeadlines>('/sla-deadlines', deadlines);
}
