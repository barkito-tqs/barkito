import { toMapPoint } from '../domain/geo';
import { ApiError } from './http';
import {
  currentTrip,
  endCurrentTrip,
  freeBerthsPerDock,
  tripEndRefusalOf,
  type ApiTrip,
} from './trips';

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

const TRIP: ApiTrip = {
  id: 't-1',
  boatId: 'b-1',
  boatCode: 'BK-T01',
  boatType: 'STANDARD',
  boatState: 'IN_USE',
  batteryPercent: 60,
  status: 'IN_PROGRESS',
  startedAt: '2026-11-30T10:00:00Z',
  endedAt: null,
  maxMinutes: 90,
  priceCents: null,
  price: null,
  dockId: 'd-1',
  freeBerths: [{ id: 'berth-2', number: 2 }],
};

describe('ending a trip through the REST API (US-13)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('lists the free berths of each dock, placed on the canal map (BR14)', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      reply(200, [
        {
          dockId: 'd-1',
          name: 'Old Market',
          latitude: 40.6405,
          longitude: -8.6538,
          freeBerths: 2,
        },
      ]),
    );
    vi.stubGlobal('fetch', fetchMock);

    expect(await freeBerthsPerDock()).toEqual([
      {
        dockId: 'd-1',
        name: 'Old Market',
        latitude: 40.6405,
        longitude: -8.6538,
        ...toMapPoint(40.6405, -8.6538),
        freeBerths: 2,
      },
    ]);
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/docks/free-berths', expect.anything());
  });

  it('loads the trip in progress', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(200, TRIP));
    vi.stubGlobal('fetch', fetchMock);

    expect(await currentTrip()).toEqual(TRIP);
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/trips/current', expect.anything());
  });

  it('has no trip in progress when the server answers 404', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(404, { status: 404 })));

    expect(await currentTrip()).toBeNull();
  });

  it('ends the trip in progress in the berth the user chose (BR14)', async () => {
    const ended = {
      ...TRIP,
      status: 'ENDED',
      endedAt: '2026-11-30T10:12:20Z',
      priceCents: 750,
      price: {
        unlockCents: 100,
        normalMinutes: 13,
        minutesCents: 650,
        overtimeMinutes: 0,
        overtimeCents: 0,
        holdFeeCents: 0,
        totalCents: 750,
      },
    };
    const fetchMock = vi.fn().mockResolvedValue(reply(200, ended));
    vi.stubGlobal('fetch', fetchMock);

    expect(await endCurrentTrip('berth-2')).toEqual(ended);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/trips/current/end',
      expect.objectContaining({ method: 'POST' }),
    );
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({ berthId: 'berth-2' });
  });

  it('reads why the end was refused and the nearest dock with a free berth (BR14)', () => {
    const nearestDock = {
      dockId: 'd-2',
      name: 'Fish Quay',
      latitude: 40.636,
      longitude: -8.6426,
      freeBerths: 2,
      distanceMetres: 350,
    };
    const refused = new ApiError(409, 'Moor the boat in a free berth.', {
      reason: 'NOT_MOORED',
      nearestDock,
    });

    expect(tripEndRefusalOf(refused)).toEqual({
      message: 'Moor the boat in a free berth.',
      reason: 'NOT_MOORED',
      nearestDock,
    });
  });

  it('has no nearest dock to show when no berth is free anywhere', () => {
    const refused = new ApiError(409, 'Moor the boat.', { reason: 'NOT_MOORED' });

    expect(tripEndRefusalOf(refused)?.nearestDock).toBeNull();
  });

  it('treats any other error as something other than a refusal', () => {
    expect(tripEndRefusalOf(new ApiError(502, 'Gateway down.'))).toBeNull();
  });
});
