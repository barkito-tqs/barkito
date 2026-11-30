import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { SessionProvider } from '../../auth/session';
import { MyTrip } from './MyTrip';

const SESSION_KEY = 'barkito.session.userId';
const FRANCISCA_ID = 'u-francisca';
const SEEN_KEY = 'barkito.seenReservationNotices';

const MINUTE = 60_000;

/** A Standard reservation of BK-001 that started `heldMs` ago. */
function activeReservation(heldMs: number) {
  const startedAt = Date.now() - heldMs;
  return {
    id: 'r-1',
    boatId: 'b-1',
    boatCode: 'BK-001',
    boatType: 'STANDARD',
    dockId: 'd0c0a000-0000-4000-8000-000000000001',
    status: 'ACTIVE',
    startedAt: new Date(startedAt).toISOString(),
    expiresAt: new Date(startedAt + 15 * MINUTE).toISOString(),
    endedAt: null,
    endReason: null,
    holdFeeCents: null,
  };
}

function ended(status: string, endReason: string, holdFeeCents: number) {
  return {
    ...activeReservation(20 * MINUTE),
    status,
    endReason,
    holdFeeCents,
    endedAt: new Date().toISOString(),
  };
}

function reply(status: number, body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );
}

interface Api {
  current?: unknown | (() => unknown);
  latest?: unknown | (() => unknown);
  cancelled?: unknown;
  cancelStatus?: number;
  cancelDetail?: string;
}

const answer = (value: unknown | (() => unknown)) =>
  typeof value === 'function' ? (value as () => unknown)() : value;

/** The REST API with the user's current and latest reservation, and the answer to a cancel. */
function theApi({
  current,
  latest,
  cancelled,
  cancelStatus = 200,
  cancelDetail = 'This reservation has already ended.',
}: Api) {
  const fetchMock = vi.fn((url: string) => {
    if (url === '/api/v1/reservations/current') {
      const value = answer(current);
      return value ? reply(200, value) : reply(404, { status: 404 });
    }
    if (url === '/api/v1/reservations/latest') {
      const value = answer(latest);
      return value ? reply(200, value) : reply(404, { status: 404 });
    }
    if (url === '/api/v1/reservations/r-1/cancel') {
      return cancelStatus === 200
        ? reply(200, cancelled)
        : reply(cancelStatus, {
            status: cancelStatus,
            detail: cancelDetail,
          });
    }
    return reply(404, { status: 404 });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

function openMyTrip() {
  window.localStorage.setItem(SESSION_KEY, FRANCISCA_ID);
  return render(
    <MemoryRouter initialEntries={['/trip']}>
      <SessionProvider>
        <MyTrip />
      </SessionProvider>
    </MemoryRouter>,
  );
}

describe('cancelling a reservation in My Trip (US-11)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    window.localStorage.clear();
  });

  it('asks before cancelling, with the fee so far', async () => {
    theApi({ current: activeReservation(4 * MINUTE + 20_000) });
    openMyTrip();

    fireEvent.click(await screen.findByRole('button', { name: 'Cancel Reservation' }));

    expect(screen.getByText('Cancel now? Hold fee so far: about €1.25')).toBeInTheDocument();
  });

  it('keeps the reservation when the user changes their mind', async () => {
    const fetchMock = theApi({ current: activeReservation(MINUTE) });
    openMyTrip();

    fireEvent.click(await screen.findByRole('button', { name: 'Cancel Reservation' }));
    fireEvent.click(screen.getByRole('button', { name: 'Keep It' }));

    expect(screen.getByRole('button', { name: 'Cancel Reservation' })).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalledWith(
      '/api/v1/reservations/r-1/cancel',
      expect.anything(),
    );
  });

  it('cancels and says what will be charged', async () => {
    const fetchMock = theApi({
      current: activeReservation(4 * MINUTE + 20_000),
      cancelled: ended('CANCELLED', 'CANCELLED_BY_USER', 125),
    });
    openMyTrip();

    fireEvent.click(await screen.findByRole('button', { name: 'Cancel Reservation' }));
    fireEvent.click(screen.getByRole('button', { name: 'Yes, Cancel' }));

    expect(
      await screen.findByText('Reservation cancelled · €1.25 will be charged'),
    ).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/reservations/r-1/cancel',
      expect.objectContaining({ method: 'POST' }),
    );
  });
});

describe('when the hold runs out around a cancel (US-11, BR8)', () => {
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    window.localStorage.clear();
  });

  it('says the reservation expired when the server expired it instead of cancelling', async () => {
    theApi({
      current: activeReservation(14 * MINUTE),
      cancelled: ended('EXPIRED', 'EXPIRED', 375),
    });
    openMyTrip();

    fireEvent.click(await screen.findByRole('button', { name: 'Cancel Reservation' }));
    fireEvent.click(screen.getByRole('button', { name: 'Yes, Cancel' }));

    expect(
      await screen.findByText('Your reservation of BK-001 expired · €3.75 will be charged'),
    ).toBeInTheDocument();
    expect(screen.queryByText(/Reservation cancelled/)).not.toBeInTheDocument();
  });

  it('shows the real state when the reservation already ended before the cancel', async () => {
    let endedByTheJob = false;
    theApi({
      current: () => (endedByTheJob ? null : activeReservation(14 * MINUTE)),
      latest: () => (endedByTheJob ? ended('EXPIRED', 'EXPIRED', 375) : null),
      cancelStatus: 409,
    });
    openMyTrip();

    fireEvent.click(await screen.findByRole('button', { name: 'Cancel Reservation' }));
    endedByTheJob = true;
    fireEvent.click(screen.getByRole('button', { name: 'Yes, Cancel' }));

    expect(
      await screen.findByText('Your reservation of BK-001 expired · €3.75 will be charged'),
    ).toBeInTheDocument();
  });

  it('keeps asking the server when the device clock runs ahead of it', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    let serverExpired = false;
    theApi({
      current: () => (serverExpired ? null : activeReservation(16 * MINUTE)),
      latest: () => (serverExpired ? ended('EXPIRED', 'EXPIRED', 375) : null),
    });
    openMyTrip();
    expect(await screen.findByRole('button', { name: 'Cancel Reservation' })).toBeInTheDocument();

    serverExpired = true;
    await vi.advanceTimersByTimeAsync(10_000);

    expect(
      await screen.findByText('Your reservation of BK-001 expired · €3.75 will be charged'),
    ).toBeInTheDocument();
  });
});

describe('a cancel the server cannot take yet (US-11)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    window.localStorage.clear();
  });

  it('lets the user try again when the reservation is still being made', async () => {
    const detail = 'This reservation is still being made; try again in a moment.';
    theApi({ current: activeReservation(MINUTE), cancelStatus: 409, cancelDetail: detail });
    openMyTrip();

    fireEvent.click(await screen.findByRole('button', { name: 'Cancel Reservation' }));
    fireEvent.click(screen.getByRole('button', { name: 'Yes, Cancel' }));

    expect(await screen.findByText(detail)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Cancel Reservation' })).toBeEnabled();
  });
});

describe('a reservation that ended while the user was away (US-11)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    window.localStorage.clear();
  });

  it('says once that the reservation expired and what it costs', async () => {
    theApi({ latest: ended('EXPIRED', 'EXPIRED', 375) });
    const { unmount } = openMyTrip();

    expect(
      await screen.findByText('Your reservation of BK-001 expired · €3.75 will be charged'),
    ).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Dismiss' }));
    unmount();

    openMyTrip();
    expect(await screen.findByText('You Have No Reservation or Trip')).toBeInTheDocument();
    expect(screen.queryByText(/expired ·/)).not.toBeInTheDocument();
    expect(JSON.parse(window.localStorage.getItem(SEEN_KEY) ?? '[]')).toEqual(['r-1']);
  });

  it('remembers only the latest notices it showed', async () => {
    const older = Array.from({ length: 25 }, (_, i) => `old-${i}`);
    window.localStorage.setItem(SEEN_KEY, JSON.stringify(older));
    theApi({ latest: ended('EXPIRED', 'EXPIRED', 375) });
    openMyTrip();

    await screen.findByText('Your reservation of BK-001 expired · €3.75 will be charged');
    const seen: string[] = JSON.parse(window.localStorage.getItem(SEEN_KEY) ?? '[]');
    expect(seen).toHaveLength(20);
    expect(seen.at(-1)).toBe('r-1');
  });

  it('says that a fault cancelled the reservation at no charge', async () => {
    theApi({ latest: ended('CANCELLED', 'BOAT_FAULT', 0) });
    openMyTrip();

    expect(
      await screen.findByText(
        'Your reservation of BK-001 was cancelled because the boat reported a fault · no charge',
      ),
    ).toBeInTheDocument();
  });

  it('says nothing about a reservation the user cancelled themselves', async () => {
    theApi({ latest: ended('CANCELLED', 'CANCELLED_BY_USER', 125) });
    openMyTrip();

    expect(await screen.findByText('You Have No Reservation or Trip')).toBeInTheDocument();
    expect(screen.queryByText(/Your reservation of/)).not.toBeInTheDocument();
  });
});
