import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import type { TechnicalMetrics as MetricsOfWindow } from '../../api/technicalMetrics';
import { TechnicalMetrics } from './TechnicalMetrics';

const SAMPLE: MetricsOfWindow = {
  window: '24h',
  apiLatencyP95Ms: { value: 150, bound: null, met: null },
  apiErrorRate: { value: 0.002, bound: null, met: null },
  findBoatsLatencyP95Ms: { value: 180, bound: 300, met: true },
  tripLoopLatencyP95Ms: { value: 620, bound: 500, met: false },
  tripLoopErrorRate: { value: 0.004, bound: 0.01, met: true },
  telemetryLagP95Ms: { value: 1200, bound: 2000, met: true },
};

const reply = (status: number, body: unknown) =>
  Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );

function theApi(answer: (url: string) => Promise<Response> = () => reply(200, SAMPLE)) {
  const fetchMock = vi.fn(answer);
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

const stat = async (label: string): Promise<HTMLElement> => {
  const term = await screen.findByText(label, { selector: 'dt' });
  return term.nextElementSibling as HTMLElement;
};

describe('the client manager checks the technical metrics (US-32)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('shows each figure with its SLO verdict', async () => {
    const api = theApi();
    render(<TechnicalMetrics />);

    expect(screen.getByText('Loading the metrics…')).toBeInTheDocument();
    expect(await stat('Finding boats (p95)')).toHaveTextContent('180 ms');
    expect(within(await stat('Finding boats (p95)')).getByText('Met')).toBeInTheDocument();
    expect(await stat('Trip loop latency (p95)')).toHaveTextContent('620 ms');
    expect(within(await stat('Trip loop latency (p95)')).getByText('Broken')).toBeInTheDocument();
    expect(await stat('Trip loop error rate')).toHaveTextContent('0.4%');
    expect(within(await stat('Trip loop error rate')).getByText('Met')).toBeInTheDocument();
    expect(await stat('Telemetry lag (p95)')).toHaveTextContent('1.20 s');
    expect(within(await stat('Telemetry lag (p95)')).getByText('Met')).toBeInTheDocument();
    const apiLatency = await stat('API latency (p95)');
    expect(within(apiLatency).getByText('150 ms')).toBeInTheDocument();
    expect(within(apiLatency).queryByText(/Met|Broken|No data/)).not.toBeInTheDocument();
    expect(await stat('API error rate')).toHaveTextContent('0.2%');
    await waitFor(() =>
      expect(api.mock.lastCall?.[0]).toBe('/api/v1/technical-metrics?window=24h'),
    );
  });

  it('asks for the chosen window', async () => {
    const api = theApi();
    render(<TechnicalMetrics />);
    await stat('API latency (p95)');

    fireEvent.click(screen.getByRole('button', { name: 'Last 7 days' }));

    await waitFor(() => expect(api.mock.lastCall?.[0]).toBe('/api/v1/technical-metrics?window=7d'));
    expect(screen.getByRole('button', { name: 'Last 7 days' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
  });

  it('refresh asks again', async () => {
    const api = theApi();
    render(<TechnicalMetrics />);
    await stat('API latency (p95)');

    fireEvent.click(screen.getByRole('button', { name: 'Refresh' }));

    await waitFor(() => expect(api).toHaveBeenCalledTimes(2));
    expect(api.mock.calls.map((call) => call[0])).toEqual([
      '/api/v1/technical-metrics?window=24h',
      '/api/v1/technical-metrics?window=24h',
    ]);
  });

  it('shows a dash when there is nothing to measure', async () => {
    theApi(() =>
      reply(200, {
        ...SAMPLE,
        telemetryLagP95Ms: { value: null, bound: 2000, met: null },
      }),
    );
    render(<TechnicalMetrics />);

    const lag = await stat('Telemetry lag (p95)');
    expect(within(lag).getByText('—')).toBeInTheDocument();
    expect(within(lag).getByText('No data')).toBeInTheDocument();
  });

  it('shows a dash and broken when the p95 is past the largest bucket', async () => {
    theApi(() =>
      reply(200, {
        ...SAMPLE,
        tripLoopLatencyP95Ms: { value: null, bound: 500, met: false },
      }),
    );
    render(<TechnicalMetrics />);

    const loop = await stat('Trip loop latency (p95)');
    expect(within(loop).getByText('—')).toBeInTheDocument();
    expect(within(loop).getByText('Broken')).toBeInTheDocument();
  });

  it('shows why the metrics are unavailable', async () => {
    theApi(() =>
      reply(503, {
        status: 503,
        detail: 'The metrics store cannot be reached. Try again in a moment.',
      }),
    );
    render(<TechnicalMetrics />);

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'The metrics store cannot be reached. Try again in a moment.',
    );
  });
});
