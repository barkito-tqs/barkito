import {
  ApiError,
  activateBoat,
  freeBerthsOf,
  getState,
  loadBoats,
  loadDocks,
  receiveDashboardChange,
  registerBoat,
  retireBoat,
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
  berthLimit: 2,
  berthsInService: 2,
  berths: [
    { id: 'be000000-0000-4000-8000-000000000001', number: 1, inService: true },
    { id: BERTH_ID, number: 2, inService: true },
  ],
};

const MOORED: BoatResponse = {
  id: '0b0a0000-0000-4000-8000-000000000016',
  code: 'B-16',
  unlockCode: '316042',
  type: 'STANDARD',
  state: 'AVAILABLE',
  homeDockId: DOCK_ID,
  berthId: BERTH_ID,
  retirementReason: null,
  status: {
    batteryPercent: 72,
    dockId: DOCK_ID,
    latitude: 40.641817,
    longitude: -8.66465,
    locked: true,
    pluggedIn: true,
    faults: [],
  },
};

const REGISTERED: BoatResponse = {
  ...MOORED,
  id: '0b0a0000-0000-4000-8000-000000000018',
  code: 'B-18',
  type: 'XL',
  state: 'INACTIVE',
  berthId: null,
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
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(200, [MOORED, REGISTERED])));
    await loadBoats();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('places each boat at the dock of its telemetry and the berth it is moored in, or at its home dock before any', () => {
    expect(boatWithId(MOORED.id)).toMatchObject({
      state: 'AVAILABLE',
      battery: 72,
      dockId: DOCK_ID,
      berth: 2,
      pluggedIn: true,
      awaitingTelemetry: false,
    });
    expect(boatWithId(REGISTERED.id)).toMatchObject({
      dockId: DOCK_ID,
      berth: null,
      awaitingTelemetry: true,
    });
  });

  it('registers a boat and adds it to the fleet', async () => {
    const created = { ...REGISTERED, id: '0b0a0000-0000-4000-8000-000000000019', code: 'B-19' };
    const fetchMock = vi.fn().mockResolvedValue(reply(201, created));
    vi.stubGlobal('fetch', fetchMock);

    const boat = await registerBoat('B-19', 'XL', DOCK_ID);

    expect(JSON.parse(fetchMock.mock.calls[0][1].body as string)).toEqual({
      code: 'B-19',
      type: 'XL',
      homeDockId: DOCK_ID,
    });
    expect(getState().boats.at(-1)).toEqual(boat);
  });

  it('passes on a duplicate code and adds no boat', async () => {
    const detail = 'A boat with code B-16 is already registered.';
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(409, { detail })));

    await expectRefusal(registerBoat('B-16', 'STANDARD', DOCK_ID), 409, detail);
    expect(getState().boats).toHaveLength(2);
  });

  it('lists the free berths of a dock to activate a boat in (BR19)', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(200, [{ id: BERTH_ID, number: 2 }]));
    vi.stubGlobal('fetch', fetchMock);

    expect(await freeBerthsOf(DOCK_ID)).toEqual([{ id: BERTH_ID, number: 2 }]);
    expect(fetchMock.mock.calls[0][0]).toBe(`/api/v1/docks/${DOCK_ID}/free-berths`);
  });

  it('activates a boat through its endpoint and shows its new state', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(reply(200, { ...REGISTERED, state: 'CHARGING', status: MOORED.status }));
    vi.stubGlobal('fetch', fetchMock);

    await activateBoat(REGISTERED.id, BERTH_ID);

    expect(fetchMock.mock.calls[0][0]).toBe(`/api/v1/boats/${REGISTERED.id}/activation`);
    expect(JSON.parse(fetchMock.mock.calls[0][1].body as string)).toEqual({ berthId: BERTH_ID });
    expect(boatWithId(REGISTERED.id)?.state).toBe('CHARGING');
  });

  it('passes on a refused activation (BR19) and keeps the boat as it was', async () => {
    const detail = 'B-18 must be at a dock and plugged in before it is activated.';
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(409, { detail })));
    const before = getState().boats;

    await expectRefusal(activateBoat(REGISTERED.id, BERTH_ID), 409, detail);
    expect(getState().boats).toBe(before);
  });

  it('retires a boat for a reason and shows it retired (US-06)', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(
        reply(200, { ...REGISTERED, state: 'RETIRED', retirementReason: 'LOST', berthId: null }),
      );
    vi.stubGlobal('fetch', fetchMock);

    await retireBoat(REGISTERED.id, 'LOST');

    expect(fetchMock.mock.calls[0][0]).toBe(`/api/v1/boats/${REGISTERED.id}/retirement`);
    expect(JSON.parse(fetchMock.mock.calls[0][1].body as string)).toEqual({ reason: 'LOST' });
    expect(boatWithId(REGISTERED.id)?.state).toBe('RETIRED');
  });
});

describe('a fleet page opened before the docks are loaded (BRK-678)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('loads the docks first, so a moored boat is still placed at its berth', async () => {
    vi.resetModules();
    const store = await import('./store');
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) =>
        Promise.resolve(reply(200, url.endsWith('/docks') ? [FISH_MARKET] : [MOORED])),
      ),
    );

    await store.loadBoats();

    expect(store.getState().boats).toEqual([
      expect.objectContaining({ id: MOORED.id, dockId: DOCK_ID, berth: 2 }),
    ]);
  });
  it('reloads the fleet once for the changes that arrive together (US-30)', async () => {
    vi.useFakeTimers();
    try {
      const fetchMock = vi
        .fn()
        .mockImplementation((url: string) =>
          Promise.resolve(reply(200, url.endsWith('/boats') ? [MOORED] : [FISH_MARKET])),
        );
      vi.stubGlobal('fetch', fetchMock);
      await loadDocks();

      receiveDashboardChange({ what: 'FLEET', subjectId: MOORED.id });
      receiveDashboardChange({ what: 'FLEET', subjectId: MOORED.id });
      receiveDashboardChange({ what: 'FLEET', subjectId: MOORED.id });
      await vi.runAllTimersAsync();

      const boatLoads = fetchMock.mock.calls.filter(([url]) => url === '/api/v1/boats');
      expect(boatLoads).toHaveLength(1);
    } finally {
      vi.useRealTimers();
    }
  });
});
