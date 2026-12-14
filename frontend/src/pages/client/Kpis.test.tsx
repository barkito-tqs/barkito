import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import type { KpiSummary, Kpis as KpisOfPeriod } from '../../api/kpis';
import { Kpis } from './Kpis';

const WEEK: KpiSummary = {
  from: '2026-12-08',
  to: '2026-12-13',
  trips: 4,
  tripsPerDay: 0.667,
  utilisation: 0.15,
  ticketsDue: 4,
  ticketsClosedInTime: 3,
  availability: 0.75,
  repairsClosed: 2,
  averageRepairHours: 9.5,
};

const NOTHING: KpiSummary = {
  from: '2026-12-14',
  to: '2026-12-14',
  trips: 0,
  tripsPerDay: 0,
  utilisation: null,
  ticketsDue: 0,
  ticketsClosedInTime: 0,
  availability: null,
  repairsClosed: 0,
  averageRepairHours: null,
};

/** The last 7 days up to 14 December 2026: a week cut at Tuesday, and a Monday with nothing yet. */
const LAST_7_DAYS: KpisOfPeriod = {
  from: '2026-12-08',
  to: '2026-12-14',
  total: { ...WEEK, to: '2026-12-14', tripsPerDay: 0.571, utilisation: 0.125 },
  weeks: [WEEK, NOTHING],
  tripsPerDay: [
    { day: '2026-12-08', trips: 3 },
    { day: '2026-12-09', trips: 1 },
    { day: '2026-12-10', trips: 0 },
    { day: '2026-12-11', trips: 0 },
    { day: '2026-12-12', trips: 0 },
    { day: '2026-12-13', trips: 0 },
    { day: '2026-12-14', trips: 0 },
  ],
  boatsInService: 18,
  repairDeadlineHours: 24,
};

const reply = (status: number, body: unknown) =>
  Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );

function theApi(answer: (url: string) => Promise<Response> = () => reply(200, LAST_7_DAYS)) {
  const fetchMock = vi.fn(answer);
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

const expectLastRequest = (api: ReturnType<typeof theApi>, url: string) =>
  waitFor(() => expect(api.mock.lastCall?.[0]).toBe(url));
const stat = async (label: string) =>
  (await screen.findByText(label, { selector: 'dt' })).nextElementSibling;

describe('the client manager follows the business KPIs (US-31)', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-14T10:00:00Z') });
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('shows the KPIs of the last 7 days', async () => {
    const api = theApi();
    render(<Kpis />);

    expect(screen.getByText('Loading the KPIs…')).toBeInTheDocument();
    expect(await stat('Utilisation')).toHaveTextContent('12.5%of 18 boats in service');
    expect(await stat('Availability')).toHaveTextContent('75%3 of 4 tickets within the SLA');
    expect(await stat('Trips per day')).toHaveTextContent('0.64 trips');
    expect(await stat('Time to repair')).toHaveTextContent('9 h 30 minSLA 24 h');
    await expectLastRequest(api, '/api/v1/kpis?from=2026-12-08&to=2026-12-14');

    const days = within(screen.getByRole('list', { name: 'Trips per day' })).getAllByRole(
      'listitem',
    );
    expect(days).toHaveLength(7);
    expect(days[0]).toHaveTextContent('8 Dec: 3 trips');

    const [, first, second] = screen.getAllByRole('row');
    expect(first).toHaveTextContent('8 Dec – 13 Dec');
    expect(within(second).getAllByText('No data')).toHaveLength(3);
    // a week cut to one day, and the year of the period, which may cover two
    expect(within(second).getAllByRole('cell')[0]).toHaveTextContent(/^14 Dec$/);
    expect(screen.getByText('8 Dec 2026 – 14 Dec 2026 · 4 trips')).toBeInTheDocument();
  });

  it('changes the period with the shortcuts and with free dates', async () => {
    const api = theApi();
    render(<Kpis />);
    await stat('Utilisation');

    fireEvent.click(screen.getByRole('button', { name: 'Last 30 days' }));
    await expectLastRequest(api, '/api/v1/kpis?from=2026-11-15&to=2026-12-14');

    fireEvent.click(screen.getByRole('button', { name: 'Previous month' }));
    await expectLastRequest(api, '/api/v1/kpis?from=2026-11-01&to=2026-11-30');
    expect(screen.getByLabelText('From')).toHaveValue('2026-11-01');

    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2026-10-05' } });
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2026-10-11' } });
    expect(api).toHaveBeenCalledTimes(3);
    fireEvent.click(screen.getByRole('button', { name: 'Show' }));
    await expectLastRequest(api, '/api/v1/kpis?from=2026-10-05&to=2026-10-11');
    expect(await stat('Utilisation')).toBeInTheDocument();
  });

  it('shows why a period is refused, with nothing to export', async () => {
    theApi(() => reply(422, { status: 422, detail: 'The period cannot end in the future.' }));
    render(<Kpis />);

    expect(await screen.findByText('The period cannot end in the future.')).toBeInTheDocument();
    expect(screen.queryByText('Utilisation')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Export CSV' })).toBeDisabled();
  });

  it('says so when the period has no trips', async () => {
    theApi(() =>
      reply(200, {
        ...LAST_7_DAYS,
        total: NOTHING,
        weeks: [NOTHING],
        tripsPerDay: [{ day: '2026-12-14', trips: 0 }],
      }),
    );
    render(<Kpis />);

    expect(await screen.findByText('No trips in this period')).toBeInTheDocument();
    expect(await stat('Availability')).toHaveTextContent('No data');
  });

  it('exports the figures as a CSV that a Portuguese Excel opens', async () => {
    theApi();
    const files: Blob[] = [];
    vi.stubGlobal(
      'URL',
      class extends URL {
        static createObjectURL(blob: Blob) {
          files.push(blob);
          return 'blob:kpis';
        }
        static revokeObjectURL() {}
      },
    );
    let fileName = '';
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      fileName = this.download;
    });
    render(<Kpis />);
    await stat('Utilisation');

    fireEvent.click(screen.getByRole('button', { name: 'Export CSV' }));

    expect(fileName).toBe('barkito-kpis-2026-12-08-to-2026-12-14.csv');
    const lines = (await textOf(files[0])).split('\n');
    expect(lines.slice(0, 5)).toEqual([
      'scope;from;to;trips;trips_per_day;utilisation_percent;tickets_due;tickets_closed_in_time;availability_percent;repairs_closed;average_repair_hours',
      'period;2026-12-08;2026-12-14;4;0,57;12,5;4;3;75;2;9,5',
      'week;2026-12-08;2026-12-13;4;0,67;15;4;3;75;2;9,5',
      'week;2026-12-14;2026-12-14;0;0;;0;0;;0;',
      'day;2026-12-08;2026-12-08;3;;;;;;;',
    ]);
    expect(lines).toHaveLength(11);
  });
});

/** jsdom's Blob has no text(). */
function textOf(blob: Blob): Promise<string> {
  return new Promise((resolve) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.readAsText(blob);
  });
}
