import { ApiError } from './http';
import {
  availableBoats,
  currentReservation,
  reserveBoat,
  type ActiveReservation,
} from './reservations';

const RESERVATION: ActiveReservation = {
  id: 'r-1',
  boatId: 'b-1',
  boatCode: 'BK-001',
  boatType: 'STANDARD',
  dockId: 'd0c0a000-0000-4000-8000-000000000001',
  status: 'ACTIVE',
  startedAt: '2026-11-29T10:00:00Z',
  expiresAt: '2026-11-29T10:15:00Z',
};

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

async function refusal(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise;
  } catch (e) {
    expect(e).toBeInstanceOf(ApiError);
    return e as ApiError;
  }
  throw new Error('expected the request to be refused');
}

describe('reservations through the REST API (US-10)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('lists the boats available at a dock', async () => {
    const boat = { id: 'b-1', code: 'BK-001', type: 'STANDARD', batteryPercent: 80 };
    const fetchMock = vi.fn().mockResolvedValue(reply(200, [boat]));
    vi.stubGlobal('fetch', fetchMock);

    expect(await availableBoats('dock-1')).toEqual([boat]);
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/docks/dock-1/boats', expect.anything());
  });

  it('reserves a boat by its id', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(201, RESERVATION));
    vi.stubGlobal('fetch', fetchMock);

    expect(await reserveBoat('b-1')).toEqual(RESERVATION);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/reservations',
      expect.objectContaining({ method: 'POST', body: JSON.stringify({ boatId: 'b-1' }) }),
    );
  });

  it.each([
    [409, 'BK-001 is not available to reserve; pick another boat.'],
    [422, 'Reservations are accepted from 08:00 to 21:45.'],
  ])('shows the reason of a refused reservation (%i)', async (status, detail) => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(status, { status, detail })));

    const error = await refusal(reserveBoat('b-1'));

    expect(error.status).toBe(status);
    expect(error.message).toBe(detail);
  });

  it('gives the active reservation', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(200, RESERVATION)));

    expect(await currentReservation()).toEqual(RESERVATION);
  });

  it('gives null when there is no active reservation', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(404, { status: 404 })));

    expect(await currentReservation()).toBeNull();
  });

  it('still reports other errors of the active reservation', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    expect((await refusal(currentReservation())).status).toBe(503);
  });
});
