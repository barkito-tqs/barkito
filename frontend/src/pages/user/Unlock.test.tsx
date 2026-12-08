import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { SessionProvider } from '../../auth/session';
import { Unlock } from './Unlock';

const SESSION_KEY = 'barkito.session.userId';
const FRANCISCA_ID = 'u-francisca';

function reply(status: number, body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );
}

const TRIP = {
  id: 't-1',
  boatId: 'b-1',
  boatCode: 'BK-001',
  boatType: 'STANDARD',
  boatState: 'IN_USE',
  batteryPercent: 80,
  status: 'IN_PROGRESS',
  startedAt: new Date().toISOString(),
  endedAt: null,
  maxMinutes: 90,
  passengers: 2,
  priceCents: null,
  price: null,
  dockId: null,
  freeBerths: [],
};

const RESERVATION = {
  id: 'r-1',
  boatId: 'b-1',
  boatCode: 'BK-001',
  boatType: 'STANDARD',
  dockId: 'd-1',
  status: 'ACTIVE',
  startedAt: new Date().toISOString(),
  expiresAt: new Date(Date.now() + 15 * 60_000).toISOString(),
  endedAt: null,
  endReason: null,
  holdFeeCents: null,
};

interface Api {
  trip?: unknown;
  reservation?: unknown;
  unlockStatus?: number;
  unlocked?: unknown;
}

/** The REST API: no trip and no reservation unless given, and the answer to unlocking. */
function theApi({ trip, reservation, unlockStatus = 201, unlocked = TRIP }: Api) {
  const fetchMock = vi.fn((url: string, init?: RequestInit) => {
    if (url === '/api/v1/trips' && init?.method === 'POST') return reply(unlockStatus, unlocked);
    if (url === '/api/v1/trips/current') return trip ? reply(200, trip) : reply(404, {});
    if (url === '/api/v1/reservations/current')
      return reservation ? reply(200, reservation) : reply(404, {});
    return reply(404, { status: 404 });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

function openUnlock() {
  window.localStorage.setItem(SESSION_KEY, FRANCISCA_ID);
  return render(
    <MemoryRouter initialEntries={['/unlock']}>
      <SessionProvider>
        <Routes>
          <Route path="/unlock" element={<Unlock />} />
          <Route path="/trip" element={<p>My trip page</p>} />
        </Routes>
      </SessionProvider>
    </MemoryRouter>,
  );
}

async function typeTheCode(code: string) {
  fireEvent.click(await screen.findByRole('button', { name: /code/i, pressed: false }));
  fireEvent.change(screen.getByLabelText('Code below the QR code'), { target: { value: code } });
}

function unlockRequestsOf(fetchMock: ReturnType<typeof theApi>) {
  return fetchMock.mock.calls.filter(
    ([url, init]) => url === '/api/v1/trips' && init?.method === 'POST',
  );
}

describe('unlocking a boat with its QR code (US-12)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    window.localStorage.clear();
  });

  it('unlocks with the typed code and the passengers, then opens the trip', async () => {
    const fetchMock = theApi({});
    openUnlock();

    await typeTheCode('722692');
    fireEvent.click(screen.getByRole('button', { name: 'One person more' }));
    fireEvent.click(screen.getByRole('button', { name: 'Unlock and Start Trip' }));

    expect(await screen.findByText('My trip page')).toBeInTheDocument();
    expect(unlockRequestsOf(fetchMock)[0][1]?.body).toBe(
      JSON.stringify({ unlockCode: '722692', passengers: 2 }),
    );
  });

  it('asks for the six digits before sending anything', async () => {
    const fetchMock = theApi({});
    openUnlock();

    await typeTheCode('72269');
    fireEvent.click(screen.getByRole('button', { name: 'Unlock and Start Trip' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(/6 digits/);
    expect(unlockRequestsOf(fetchMock)).toHaveLength(0);
  });

  it.each([
    [404, 'This code is not valid.'],
    [409, 'This code is not valid. Scan or type the code of the boat you reserved.'],
    [422, 'A STANDARD boat carries at most 5 people.'],
    [504, 'The boat did not answer. Try again.'],
    [429, 'Too many invalid codes. Try again in a few minutes.'],
  ])('shows why the server refused it (%i)', async (status, detail) => {
    theApi({ unlockStatus: status, unlocked: { status, detail } });
    openUnlock();

    await typeTheCode('722692');
    fireEvent.click(screen.getByRole('button', { name: 'Unlock and Start Trip' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(detail);
    expect(screen.queryByText('My trip page')).not.toBeInTheDocument();
  });

  it('reminds the user of the boat they reserved', async () => {
    theApi({ reservation: RESERVATION });
    openUnlock();

    expect(await screen.findByText('BK-001')).toBeInTheDocument();
    expect(screen.getByText(/you reserved/i)).toBeInTheDocument();
  });

  it('sends a user already on a trip to that trip', async () => {
    theApi({ trip: TRIP });
    openUnlock();

    expect(
      await screen.findByRole('heading', { name: 'You Are Already on a Trip' }),
    ).toBeInTheDocument();
  });

  describe('scanning the QR code', () => {
    /** A camera and a QR reader that finds the code at once, as Chrome on Android would. */
    function aCameraThatReads(rawValue: string) {
      vi.stubGlobal(
        'BarcodeDetector',
        class {
          detect() {
            return Promise.resolve([{ rawValue }]);
          }
        },
      );
      Object.defineProperty(navigator, 'mediaDevices', {
        configurable: true,
        value: { getUserMedia: () => Promise.resolve({ getTracks: () => [] }) },
      });
      vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue();
    }

    afterEach(() => {
      Reflect.deleteProperty(navigator, 'mediaDevices');
      vi.restoreAllMocks();
    });

    it('fills in the code it reads and waits for the user to confirm', async () => {
      const fetchMock = theApi({});
      aCameraThatReads('722692');
      openUnlock();

      expect(await screen.findByDisplayValue('722692')).toBeInTheDocument();
      expect(unlockRequestsOf(fetchMock)).toHaveLength(0);
      expect(screen.queryByText('My trip page')).not.toBeInTheDocument();
    });

    it('unlocks with the code it read once the user confirms the passengers', async () => {
      const fetchMock = theApi({});
      aCameraThatReads('722692');
      openUnlock();

      await screen.findByDisplayValue('722692');
      fireEvent.click(screen.getByRole('button', { name: 'One person more' }));
      fireEvent.click(screen.getByRole('button', { name: 'Unlock and Start Trip' }));

      expect(await screen.findByText('My trip page')).toBeInTheDocument();
      expect(unlockRequestsOf(fetchMock)[0][1]?.body).toBe(
        JSON.stringify({ unlockCode: '722692', passengers: 2 }),
      );
    });
  });

  it('never lists the codes of the boats', async () => {
    theApi({});
    openUnlock();

    await screen.findByRole('heading', { name: 'Unlock a Boat' });
    expect(screen.queryByText(/codes on the boats/i)).not.toBeInTheDocument();
  });
});
