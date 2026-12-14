import { render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import type { ApiPastTrip } from '../../api/trips';
import { formatCents } from '../../domain/pricing';
import { SignedInAs } from '../../test/session';
import { Trips } from './Trips';

function reply(status: number, body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );
}

/** A 12-minute STANDARD trip from Old Market to University: 1.00 € + 12 × 0.50 €. */
function aPastTrip(changes: Partial<ApiPastTrip> = {}): ApiPastTrip {
  return {
    id: 't-1',
    boatCode: 'BK-T01',
    boatType: 'STANDARD',
    startDock: 'Old Market',
    endDock: 'University',
    startedAt: '2026-12-09T10:00:00Z',
    endedAt: '2026-12-09T10:12:00Z',
    price: {
      unlockCents: 100,
      normalMinutes: 12,
      minutesCents: 600,
      overtimeMinutes: 0,
      overtimeCents: 0,
      holdFeeCents: 0,
      recoveryFeeCents: 0,
      totalCents: 700,
    },
    ...changes,
  };
}

interface Api {
  past?: ApiPastTrip[];
  pastStatus?: number;
  current?: unknown;
  currentStatus?: number;
}

/** The REST API with the user's past trips and, when given, their trip in progress. */
function theApi({ past = [], pastStatus = 200, current, currentStatus }: Api) {
  const fetchMock = vi.fn((url: string) => {
    if (url === '/api/v1/trips') return reply(pastStatus, past);
    if (url === '/api/v1/trips/current') {
      if (currentStatus) return reply(currentStatus, { status: currentStatus });
      return current ? reply(200, current) : reply(404, { status: 404 });
    }
    return reply(404, { status: 404 });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

function openTrips() {
  return render(
    <MemoryRouter initialEntries={['/trips']}>
      <SignedInAs userId="u-francisca">
        <Trips />
      </SignedInAs>
    </MemoryRouter>,
  );
}

async function theReceipt(title: string) {
  const heading = await screen.findByRole('heading', { name: title });
  return within(heading.closest('article') as HTMLElement);
}

describe('the user dashboard (US-29)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('shows each past trip with its charges apart (BR11)', async () => {
    theApi({ past: [aPastTrip()] });

    openTrips();

    const receipt = await theReceipt('Old Market → University');
    expect(receipt.getByText('BK-T01')).toBeInTheDocument();
    expect(receipt.getByText('Unlock fee').nextSibling).toHaveTextContent(formatCents(100));
    expect(receipt.getByText('12 min').nextSibling).toHaveTextContent(formatCents(600));
    expect(receipt.getByText('Total').nextSibling).toHaveTextContent(formatCents(700));
    expect(receipt.queryByText(/overtime/)).not.toBeInTheDocument();
    expect(receipt.queryByText('Hold fee')).not.toBeInTheDocument();
    expect(receipt.queryByText('Recovery fee')).not.toBeInTheDocument();
  });

  it('shows the overtime and the hold fee only when there are some (BR8, BR12)', async () => {
    theApi({
      past: [
        aPastTrip({
          price: {
            unlockCents: 100,
            normalMinutes: 90,
            minutesCents: 4500,
            overtimeMinutes: 10,
            overtimeCents: 750,
            holdFeeCents: 125,
            recoveryFeeCents: 0,
            totalCents: 5475,
          },
        }),
      ],
    });

    openTrips();

    const receipt = await theReceipt('Old Market → University');
    expect(receipt.getByText('10 min overtime').nextSibling).toHaveTextContent(formatCents(750));
    expect(receipt.getByText('Hold fee').nextSibling).toHaveTextContent(formatCents(125));
    expect(receipt.getByText('Total').nextSibling).toHaveTextContent(formatCents(5475));
  });

  it('shows the recovery fee of an abandoned trip (BR15)', async () => {
    theApi({
      past: [
        aPastTrip({
          endDock: null,
          price: {
            unlockCents: 100,
            normalMinutes: 10,
            minutesCents: 500,
            overtimeMinutes: 0,
            overtimeCents: 0,
            holdFeeCents: 0,
            recoveryFeeCents: 2000,
            totalCents: 2600,
          },
        }),
      ],
    });

    openTrips();

    const receipt = await theReceipt('Old Market → Ended on the canal');
    expect(receipt.getByText('Recovery fee').nextSibling).toHaveTextContent(formatCents(2000));
    expect(receipt.getByText('Total').nextSibling).toHaveTextContent(formatCents(2600));
  });

  it('explains a start dock that was not recorded', async () => {
    theApi({ past: [aPastTrip({ startDock: null })] });

    openTrips();

    expect(
      await screen.findByRole('heading', { name: 'Start dock not recorded → University' }),
    ).toBeInTheDocument();
  });

  it('explains a trip that ended on the canal', async () => {
    theApi({ past: [aPastTrip({ endDock: null })] });

    openTrips();

    expect(
      await screen.findByRole('heading', { name: 'Old Market → Ended on the canal' }),
    ).toBeInTheDocument();
  });

  it('sums the trips, the time on the water and what was spent', async () => {
    theApi({
      past: [
        aPastTrip(),
        aPastTrip({
          id: 't-2',
          startedAt: '2026-12-09T11:00:00Z',
          endedAt: '2026-12-09T11:20:00Z',
          price: {
            unlockCents: 200,
            normalMinutes: 20,
            minutesCents: 2000,
            overtimeMinutes: 0,
            overtimeCents: 0,
            holdFeeCents: 0,
            recoveryFeeCents: 0,
            totalCents: 2200,
          },
        }),
      ],
    });

    openTrips();

    await screen.findAllByRole('heading', { name: 'Old Market → University' });
    const trips = screen.getByText('Trips').parentElement as HTMLElement;
    expect(within(trips).getByText('2')).toBeInTheDocument();
    expect(screen.getByText('Time on the water').nextSibling).toHaveTextContent('32 min');
    expect(screen.getByText('Spent').nextSibling).toHaveTextContent(formatCents(2900));
  });

  it('shows the clock of the trip in progress and a way to open it', async () => {
    theApi({
      current: {
        id: 't-9',
        boatCode: 'BK-T09',
        status: 'IN_PROGRESS',
        startedAt: new Date(Date.now() - 5 * 60_000).toISOString(),
      },
    });

    openTrips();

    expect(await screen.findByRole('link', { name: 'Open my trip' })).toHaveAttribute(
      'href',
      '/trip',
    );
    expect(screen.getByText('Active trip').nextSibling).toHaveTextContent(/^0[45]:\d\d/);
  });

  it('says there are no trips yet', async () => {
    theApi({});

    openTrips();

    expect(await screen.findByRole('heading', { name: 'No Trips Yet' })).toBeInTheDocument();
    expect(screen.getByText('Active trip').nextSibling).toHaveTextContent('None');
  });

  it('says when the trips could not be loaded, and shows no totals', async () => {
    theApi({ pastStatus: 500 });

    openTrips();

    expect(
      await screen.findByText('Your trips could not be loaded. Try again later.'),
    ).toBeInTheDocument();
    expect(screen.getByText('Spent').nextSibling).toHaveTextContent('—');
    expect(screen.getByText('Time on the water').nextSibling).toHaveTextContent('—');
  });

  it('does not say there is no active trip when it could not be loaded', async () => {
    theApi({ currentStatus: 500 });

    openTrips();

    await screen.findByRole('heading', { name: 'No Trips Yet' });
    await waitFor(() =>
      expect(screen.getByText('Active trip').nextSibling).toHaveTextContent('Unavailable'),
    );
  });
});
