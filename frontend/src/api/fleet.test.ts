import {
  ApiError,
  activateBoat,
  deactivateBoat,
  getState,
  loadBoat,
  loadBoats,
  loadDocks,
  registerBoat,
  type BoatResponse,
  type DockResponse,
} from './store';

const DOCK_ID = 'd0c0a000-0000-4000-8000-0000000000aa';
const BERTH_ID = 'be000000-0000-4000-8000-000000000002';

const FISH_MARKET: DockResponse = {
  id: DOCK_ID,
  name: 'Fish Market',
  district: null,
  latitude: 40.641817,
  longitude: -8.66465,
  berthCount: 2,
  berthsInService: 2,
  berths: [
    { id: 'be000000-0000-4000-8000-000000000001', number: 1, inService: true },
    { id: BERTH_ID, number: 2, inService: true },
  ],
};

const MOORED: BoatResponse = {
  id: '0b0a0000-0000-4000-8000-000000000016',
  code: 'B-16',
  type: 'STANDARD',
  state: 'AVAILABLE',
  homeDockId: DOCK_ID,
  status: {
    batteryPercent: 72,
    berthId: BERTH_ID,
    latitude: 40.641817,
    longitude: -8.66465,
    locked: true,
    pluggedIn: true,
    faults: [],
  },
};

const ON_THE_CANAL: BoatResponse = {
  ...MOORED,
  id: '0b0a0000-0000-4000-8000-000000000017',
  code: 'B-17',
  state: 'IN_USE',
  status: { ...MOORED.status!, berthId: null, pluggedIn: false, locked: false },
};

const REGISTERED: BoatResponse = {
  ...MOORED,
  id: '0b0a0000-0000-4000-8000-000000000018',
  code: 'B-18',
  type: 'XL',
  state: 'INACTIVE',
  status: null,
};

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

async function expectRefusal(action: Promise<unknown>, status: number, detail: string) {
  const error = await action.catch((e: unknown) => e);
  expect(error).toBeInstanceOf(ApiError);
  expect(error).toMatchObject({ status, message: detail });
}

const boatWithId = (id: string) => getState().boats.find((b) => b.id === id);

describe('the fleet from the REST API (BRK-678)', () => {
  beforeEach(async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(200, [FISH_MARKET])));
    await loadDocks();
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(reply(200, [MOORED, ON_THE_CANAL, REGISTERED])),
    );
    await loadBoats();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('places a moored boat at the dock and berth of its telemetry', () => {
    expect(boatWithId(MOORED.id)).toEqual({
      id: MOORED.id,
      code: 'B-16',
      type: 'STANDARD',
      state: 'AVAILABLE',
      battery: 72,
      dockId: DOCK_ID,
      berth: 2,
      pluggedIn: true,
      unlockCode: '',
      reservedBy: null,
      awaitingTelemetry: false,
    });
    expect(getState().boatsError).toBeNull();
  });

  it('shows a boat out of a berth on the canal', () => {
    expect(boatWithId(ON_THE_CANAL.id)).toMatchObject({ dockId: null, berth: null });
  });

  it('shows a boat that has not reported yet at its home dock, with no battery reading', () => {
    expect(boatWithId(REGISTERED.id)).toMatchObject({
      dockId: DOCK_ID,
      berth: null,
      pluggedIn: false,
      awaitingTelemetry: true,
    });
  });

  it('keeps the boats it has and records the error when the API cannot be reached', async () => {
    const before = getState().boats;
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    await loadBoats();

    expect(getState().boats).toBe(before);
    expect(getState().boatsError).toBe('The server cannot be reached.');
  });

  it('reloads one boat for its page with its latest telemetry', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      reply(200, {
        ...MOORED,
        state: 'CHARGING',
        status: { ...MOORED.status!, batteryPercent: 20 },
      }),
    );
    vi.stubGlobal('fetch', fetchMock);

    await loadBoat(MOORED.id);

    expect(fetchMock.mock.calls[0][0]).toBe(`/api/v1/boats/${MOORED.id}`);
    expect(boatWithId(MOORED.id)).toMatchObject({ state: 'CHARGING', battery: 20 });
    expect(getState().boats).toHaveLength(3);
  });

  it('registers a boat and adds it to the fleet', async () => {
    const created = { ...REGISTERED, id: '0b0a0000-0000-4000-8000-000000000019', code: 'B-19' };
    const fetchMock = vi.fn().mockResolvedValue(reply(201, created));
    vi.stubGlobal('fetch', fetchMock);

    const boat = await registerBoat(' b-19 ', 'XL', DOCK_ID);

    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/boats');
    expect(JSON.parse(fetchMock.mock.calls[0][1].body as string)).toEqual({
      code: 'b-19',
      type: 'XL',
      homeDockId: DOCK_ID,
    });
    expect(boat).toMatchObject({ code: 'B-19', state: 'INACTIVE' });
    expect(getState().boats.at(-1)).toEqual(boat);
  });

  it.each([
    [409, 'A boat with code B-16 is already registered.'],
    [404, `Dock ${DOCK_ID} does not exist.`],
    [400, 'Check the fields and try again.'],
  ])('passes on a refused registration (%i) and adds no boat', async (status, detail) => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(reply(status, status === 400 ? {} : { detail })),
    );

    await expectRefusal(registerBoat('B-16', 'STANDARD', DOCK_ID), status, detail);
    expect(getState().boats).toHaveLength(3);
  });

  it('activates a boat and shows its new state', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(reply(200, { ...REGISTERED, state: 'CHARGING', status: MOORED.status }));
    vi.stubGlobal('fetch', fetchMock);

    const boat = await activateBoat(REGISTERED.id);

    expect(fetchMock.mock.calls[0][0]).toBe(`/api/v1/boats/${REGISTERED.id}/activation`);
    expect(fetchMock.mock.calls[0][1].method).toBe('POST');
    expect(boat.state).toBe('CHARGING');
    expect(boatWithId(REGISTERED.id)?.state).toBe('CHARGING');
  });

  it('deactivates a boat and shows it inactive', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(200, { ...MOORED, state: 'INACTIVE' }));
    vi.stubGlobal('fetch', fetchMock);

    await deactivateBoat(MOORED.id);

    expect(fetchMock.mock.calls[0][0]).toBe(`/api/v1/boats/${MOORED.id}/deactivation`);
    expect(boatWithId(MOORED.id)?.state).toBe('INACTIVE');
  });

  it('passes on a refused activation (BR19) and keeps the boat as it was', async () => {
    const detail = 'B-18 must be moored in a berth and plugged in before it is activated.';
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(409, { detail })));
    const before = getState().boats;

    await expectRefusal(activateBoat(REGISTERED.id), 409, detail);
    expect(getState().boats).toBe(before);
  });

  it('passes on a refused deactivation and keeps the boat as it was', async () => {
    const detail = 'B-17 is on a trip. Deactivate it once it is back.';
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(409, { detail })));
    const before = getState().boats;

    await expectRefusal(deactivateBoat(ON_THE_CANAL.id), 409, detail);
    expect(getState().boats).toBe(before);
  });
});
