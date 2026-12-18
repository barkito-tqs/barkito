/**
 * The platform's technical metrics through the REST API (US-32): API latency p95, API error rate
 * and telemetry lag for the last hour, 24 hours or 7 days, against the SLO1 to SLO3 bounds.
 */

import { http } from './http';

export type MetricsWindow = '1h' | '24h' | '7d';

export interface TechnicalMetric {
  value: number | null;
  bound: number | null;
  met: boolean | null;
}

export interface TechnicalMetrics {
  window: MetricsWindow;
  apiLatencyP95Ms: TechnicalMetric;
  apiErrorRate: TechnicalMetric;
  findBoatsLatencyP95Ms: TechnicalMetric;
  tripLoopLatencyP95Ms: TechnicalMetric;
  tripLoopErrorRate: TechnicalMetric;
  telemetryLagP95Ms: TechnicalMetric;
}

export function getTechnicalMetrics(window: MetricsWindow): Promise<TechnicalMetrics> {
  return http.get<TechnicalMetrics>('/technical-metrics?window=' + window);
}
