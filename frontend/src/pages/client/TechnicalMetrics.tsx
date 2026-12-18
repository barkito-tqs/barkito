import { useEffect, useState } from 'react';
import { ApiError } from '../../api/http';
import {
  getTechnicalMetrics,
  type TechnicalMetric,
  type TechnicalMetrics as MetricsOfWindow,
  type MetricsWindow,
} from '../../api/technicalMetrics';
import { Alert, Badge, PageHead, Stat } from '../../components/ui';
import { formatPercent } from '../../lib/format';

const WINDOWS: { window: MetricsWindow; label: string }[] = [
  { window: '1h', label: 'Last hour' },
  { window: '24h', label: 'Last 24 hours' },
  { window: '7d', label: 'Last 7 days' },
];

const DEFAULT_WINDOW: MetricsWindow = '24h';

type Answer = {
  window: MetricsWindow;
  request: number;
  metrics?: MetricsOfWindow;
  error?: string;
};

/**
 * US-32: the platform's technical metrics over a window, against the SLOs. The client manager
 * checks how reliable the service was; nothing refreshes on its own.
 */
export function TechnicalMetrics() {
  const [window, setWindow] = useState<MetricsWindow>(DEFAULT_WINDOW);
  const [request, setRequest] = useState(0);
  const [answer, setAnswer] = useState<Answer | null>(null);
  // The figures of another window or request are never shown under the one being loaded.
  const current = answer?.window === window && answer?.request === request ? answer : null;
  const metrics = current?.metrics;

  useEffect(() => {
    let live = true;
    getTechnicalMetrics(window)
      .then((loaded) => {
        if (live) setAnswer({ window, request, metrics: loaded });
      })
      .catch((e: unknown) => {
        if (live) {
          setAnswer({
            window,
            request,
            error: e instanceof ApiError ? e.message : 'Something went wrong.',
          });
        }
      });
    return () => {
      live = false;
    };
  }, [window, request]);

  return (
    <>
      <PageHead
        eyebrow="Municipality of Ria Nova"
        title="Technical metrics"
        lead="How reliable the platform was, against its service level objectives."
        actions={
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => setRequest((n) => n + 1)}
          >
            Refresh
          </button>
        }
      />
      <div className="segmented" role="group" aria-label="Window">
        {WINDOWS.map(({ window: code, label }) => (
          <button
            key={code}
            type="button"
            aria-pressed={window === code}
            onClick={() => setWindow(code)}
          >
            {label}
          </button>
        ))}
      </div>
      {!current && (
        <p className="small muted" role="status">
          Loading the metrics…
        </p>
      )}
      {current?.error && <Alert tone="danger">{current.error}</Alert>}
      {metrics && (
        <dl className="stats">
          <Stat
            label="API latency (p95)"
            value={
              <Figure
                metric={metrics.apiLatencyP95Ms}
                format={(value) => `${Math.round(value)} ms`}
              />
            }
            hint="All API requests"
          />
          <Stat
            label="API error rate"
            value={
              <Figure metric={metrics.apiErrorRate} format={(value) => formatPercent(value, 2)} />
            }
            hint="Server errors over all API requests"
          />
          <Stat
            label="Finding boats (p95)"
            value={
              <Figure
                metric={metrics.findBoatsLatencyP95Ms}
                format={(value) => `${Math.round(value)} ms`}
              />
            }
            hint="SLO1 · under 300 ms"
          />
          <Stat
            label="Trip loop latency (p95)"
            value={
              <Figure
                metric={metrics.tripLoopLatencyP95Ms}
                format={(value) => `${Math.round(value)} ms`}
              />
            }
            hint="SLO2 · each step under 500 ms"
          />
          <Stat
            label="Trip loop error rate"
            value={
              <Figure
                metric={metrics.tripLoopErrorRate}
                format={(value) => formatPercent(value, 2)}
              />
            }
            hint="SLO2 · under 1 %"
          />
          <Stat
            label="Telemetry lag (p95)"
            value={
              <Figure
                metric={metrics.telemetryLagP95Ms}
                format={(value) => `${(value / 1000).toFixed(2)} s`}
              />
            }
            hint="SLO3 · under 2 s"
          />
        </dl>
      )}
    </>
  );
}

function Figure({
  metric,
  format,
}: {
  metric: TechnicalMetric;
  format: (value: number) => string;
}) {
  const text = metric.value === null ? '—' : format(metric.value);
  return (
    <>
      <span>{text}</span>
      {metric.met === true && (
        <>
          {' '}
          <Badge tone="ok">Met</Badge>
        </>
      )}
      {metric.met === false && (
        <>
          {' '}
          <Badge tone="danger">Broken</Badge>
        </>
      )}
      {metric.met === null && metric.bound !== null && (
        <>
          {' '}
          <Badge tone="idle">No data</Badge>
        </>
      )}
    </>
  );
}
