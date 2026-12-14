import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { SignedInAs } from '../../test/session';
import { formatCents } from '../../domain/pricing';
import { MyTrip } from './MyTrip';

const FRANCISCA_ID = 'u-francisca';

function reply(status: number, body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );
}

interface FreeBerth {
  id: string;
  number: number;
}

/** The trip in progress, with the boat at a dock with free berths 2 and 3 unless said otherwise. */
function aTrip(
  batteryPercent = 60,
  dockId: string | null = 'd-1',
  freeBerths: FreeBerth[] = [
    { id: 'berth-2', number: 2 },
    { id: 'berth-3', number: 3 },
  ],
) {
  return {
    id: 't-1',
    boatId: 'b-1',
    boatCode: 'BK-T01',
    boatType: 'STANDARD',
    boatState: 'IN_USE',
    batteryPercent,
    status: 'IN_PROGRESS',
    startedAt: new Date(Date.now() - 12 * 60_000).toISOString(),
    endedAt: null,
    maxMinutes: 90,
    priceCents: null,
    price: null,
    dockId,
    freeBerths,
  };
}

function dock(name: string, freeBerths: number) {
  return { dockId: `id-${name}`, name, latitude: 40.6405, longitude: -8.6538, freeBerths };
}

interface Api {
  trip?: ReturnType<typeof aTrip>;
  freeBerths?: unknown[];
  ended?: unknown;
  endStatus?: number;
}

/** The REST API with the user's trip in progress, the free berths and the answer to ending it. */
function theApi({ trip = aTrip(), freeBerths = [], ended, endStatus = 200 }: Api) {
  const fetchMock = vi.fn((url: string) => {
    if (url === '/api/v1/trips/current') return reply(200, trip);
    if (url === '/api/v1/docks/free-berths') return reply(200, freeBerths);
    if (url === '/api/v1/trips/current/end') return reply(endStatus, ended);
    return reply(404, { status: 404 });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

function openMyTrip() {
  return render(
    <MemoryRouter initialEntries={['/trip']}>
      <SignedInAs userId={FRANCISCA_ID}>
        <MyTrip />
      </SignedInAs>
    </MemoryRouter>,
  );
}

/** The body sent to end the trip, once the page sent it. */
async function bodyOfTheEndRequest(fetchMock: ReturnType<typeof theApi>) {
  return waitFor(() => {
    const call = fetchMock.mock.calls.find(([url]) => url === '/api/v1/trips/current/end') as
      [string, RequestInit] | undefined;
    expect(call).toBeDefined();
    return call?.[1].body;
  });
}

describe('the trip in progress in My Trip (US-13)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('shows the trip from the server', async () => {
    theApi({});

    openMyTrip();

    expect(await screen.findByRole('heading', { name: /BK-T01/ })).toBeInTheDocument();
  });

  it('shows how many berths in service each dock has free, from the server (BR14)', async () => {
    theApi({ freeBerths: [dock('Test Quay', 2), dock('Full Quay', 0)] });

    openMyTrip();

    expect(await screen.findByText('Test Quay — 2 free')).toBeInTheDocument();
    expect(screen.getByText('Full Quay — full')).toBeInTheDocument();
  });

  it('warns about a low battery reported by the boat (US-08)', async () => {
    theApi({ trip: aTrip(15) });

    openMyTrip();

    expect(await screen.findByText('Battery at 15 %.')).toBeInTheDocument();
  });

  it('offers the free berths of the dock the boat is at (BR14)', async () => {
    theApi({});

    openMyTrip();

    const berth = await screen.findByRole('combobox', { name: /berth/i });
    expect(Array.from(berth.querySelectorAll('option')).map((o) => o.textContent)).toEqual([
      'Berth 2',
      'Berth 3',
    ]);
    expect(berth).toHaveValue('berth-2');
  });

  it('ends the trip without a problem unless the user reports one (US-38)', async () => {
    const fetchMock = theApi({ ended: aTrip() });
    openMyTrip();

    expect(await screen.findByRole('checkbox', { name: /report a problem/i })).not.toBeChecked();
    expect(screen.queryByRole('combobox', { name: /what is wrong/i })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /end trip/i }));

    expect(await bodyOfTheEndRequest(fetchMock)).toBe(JSON.stringify({ berthId: 'berth-2' }));
  });

  it('ends the trip reporting a problem with its category and note (US-38)', async () => {
    const fetchMock = theApi({ ended: aTrip() });
    openMyTrip();

    fireEvent.click(await screen.findByRole('checkbox', { name: /report a problem/i }));
    fireEvent.change(screen.getByRole('combobox', { name: /what is wrong/i }), {
      target: { value: 'ENGINE' },
    });
    fireEvent.change(screen.getByRole('textbox', { name: /tell us more/i }), {
      target: { value: 'Noisy when it speeds up' },
    });
    fireEvent.click(screen.getByRole('button', { name: /end trip/i }));

    expect(await bodyOfTheEndRequest(fetchMock)).toBe(
      JSON.stringify({
        berthId: 'berth-2',
        problem: { category: 'ENGINE', note: 'Noisy when it speeds up' },
      }),
    );
  });

  it('reports a problem without a note when the user writes none (US-38)', async () => {
    const fetchMock = theApi({ ended: aTrip() });
    openMyTrip();

    fireEvent.click(await screen.findByRole('checkbox', { name: /report a problem/i }));
    fireEvent.change(screen.getByRole('combobox', { name: /what is wrong/i }), {
      target: { value: 'HULL' },
    });
    fireEvent.click(screen.getByRole('button', { name: /end trip/i }));

    expect(await bodyOfTheEndRequest(fetchMock)).toBe(
      JSON.stringify({ berthId: 'berth-2', problem: { category: 'HULL' } }),
    );
  });

  it('cannot end the trip while the boat is on the canal (BR14)', async () => {
    theApi({ trip: aTrip(60, null, []) });

    openMyTrip();

    expect(
      await screen.findByText('Bring the boat to a dock to end your trip.'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('combobox', { name: /berth/i })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: /end trip/i })).toBeDisabled();
  });

  it('offers the berths once the boat reaches a dock, without a reload (BR14)', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const onTheCanal = aTrip(60, null, []);
    const atADock = aTrip(60, 'd-1', [{ id: 'berth-4', number: 4 }]);
    let readings = 0;
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/trips/current')
          return reply(200, readings++ === 0 ? onTheCanal : atADock);
        if (url === '/api/v1/docks/free-berths') return reply(200, []);
        return reply(404, { status: 404 });
      }),
    );

    openMyTrip();
    expect(
      await screen.findByText('Bring the boat to a dock to end your trip.'),
    ).toBeInTheDocument();
    await vi.advanceTimersByTimeAsync(5_000);

    expect(await screen.findByRole('combobox', { name: /berth/i })).toHaveValue('berth-4');
    expect(screen.getByRole('button', { name: /end trip/i })).toBeEnabled();
    vi.useRealTimers();
  });

  it('cannot end the trip at a dock with no free berth (BR14)', async () => {
    theApi({ trip: aTrip(60, 'd-1', []) });

    openMyTrip();

    expect(
      await screen.findByText('This dock has no free berth. Head to another dock on the map.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /end trip/i })).toBeDisabled();
  });

  it('ends the trip and shows what it cost', async () => {
    const trip = aTrip();
    const fetchMock = theApi({
      trip,
      ended: {
        ...trip,
        status: 'ENDED',
        boatState: 'CHARGING',
        endedAt: new Date().toISOString(),
        priceCents: 750,
        price: {
          unlockCents: 100,
          normalMinutes: 13,
          minutesCents: 650,
          overtimeMinutes: 0,
          overtimeCents: 0,
          holdFeeCents: 0,
          recoveryFeeCents: 0,
          totalCents: 750,
        },
      },
    });

    openMyTrip();
    fireEvent.change(await screen.findByRole('combobox', { name: /berth/i }), {
      target: { value: 'berth-3' },
    });
    fireEvent.click(screen.getByRole('button', { name: /end trip/i }));

    expect(await screen.findByText(formatCents(750))).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/trips/current/end',
      expect.objectContaining({ method: 'POST', body: JSON.stringify({ berthId: 'berth-3' }) }),
    );
  });

  it('says why the trip cannot end and shows the nearest dock with a free berth (BR14)', async () => {
    theApi({
      endStatus: 409,
      ended: {
        status: 409,
        detail: 'Moor the boat in a free berth of a dock to end your trip.',
        reason: 'NOT_MOORED',
        nearestDock: {
          dockId: 'd-2',
          name: 'Fish Quay',
          latitude: 40.636,
          longitude: -8.6426,
          freeBerths: 2,
          distanceMetres: 350,
        },
      },
    });

    openMyTrip();
    fireEvent.click(await screen.findByRole('button', { name: /end trip/i }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Moor the boat in a free berth of a dock to end your trip.',
    );
    expect(screen.getByRole('alert')).toHaveTextContent(
      'Nearest dock with a free berth: Fish Quay (2 free, 350 m away).',
    );
    expect(screen.getByRole('button', { name: /end trip/i })).toBeEnabled();
  });

  it('only says why when no dock has a free berth', async () => {
    theApi({
      endStatus: 409,
      ended: { status: 409, detail: 'Moor the boat.', reason: 'NOT_MOORED' },
    });

    openMyTrip();
    fireEvent.click(await screen.findByRole('button', { name: /end trip/i }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Moor the boat.');
    expect(screen.getByRole('alert')).not.toHaveTextContent('Nearest dock');
  });
});
