/**
 * The business KPIs through the REST API (US-31): the client manager reads them for a period. Days
 * are `yyyy-MM-dd` in Lisbon time, ratios go from 0 to 1, and a figure with nothing to measure is
 * null.
 */

import type { Period } from '../domain/periods';
import { http } from './http';

export interface KpiSummary extends Period {
  trips: number;
  tripsPerDay: number;
  /** Trip time over the operating time of the boats in service. */
  utilisation: number | null;
  ticketsDue: number;
  ticketsClosedInTime: number;
  /** Share of the tickets due that were closed by their SLA deadline (BR18). */
  availability: number | null;
  repairsClosed: number;
  /** In operating hours. */
  averageRepairHours: number | null;
}

export interface Kpis extends Period {
  total: KpiSummary;
  /** Monday to Sunday, the first and the last cut at the ends of the period. */
  weeks: KpiSummary[];
  tripsPerDay: { day: string; trips: number }[];
  boatsInService: number;
  repairDeadlineHours: number;
}

/** A period outside the limits is refused with 422. */
export function getKpis({ from, to }: Period): Promise<Kpis> {
  return http.get<Kpis>(`/kpis?${new URLSearchParams({ from, to })}`);
}
