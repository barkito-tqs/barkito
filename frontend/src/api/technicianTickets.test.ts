import {
  ApiError,
  addMyTicketNote,
  closeMyTicket,
  getState,
  loadMyTickets,
  type TicketResponse,
} from './store';

const CHARGE: TicketResponse = {
  id: 't-charge',
  boatId: 'b-12',
  boatCode: 'B-12',
  type: 'CHARGE',
  status: 'OPEN',
  technicianId: 'tiago',
  technicianName: 'Tiago Ferreira',
  openedAt: '2026-11-26T08:00:00Z',
  dueAt: '2026-11-26T10:00:00Z',
  onSiteDueAt: null,
  closedAt: null,
  overdue: false,
  arrivedAt: null,
  onSiteOverdue: false,
  boatDockId: null,
  notes: [],
  reportedProblem: null,
};

const TOW: TicketResponse = {
  ...CHARGE,
  id: 't-tow',
  boatCode: 'B-21',
  type: 'TOW',
  dueAt: '2026-11-26T12:00:00Z',
  onSiteDueAt: '2026-11-26T08:30:00Z',
};

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe("the technician's tickets from the REST API (US-22)", () => {
  beforeEach(async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(200, [CHARGE, TOW])));
    await loadMyTickets();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('loads the open tickets with their deadlines', () => {
    expect(getState().myTickets).toEqual([
      {
        id: 't-charge',
        type: 'CHARGE',
        boatId: 'b-12',
        boatCode: 'B-12',
        openedAt: Date.parse('2026-11-26T08:00:00Z'),
        dueAt: Date.parse('2026-11-26T10:00:00Z'),
        onSiteDueAt: null,
        arrivedAt: null,
        boatDockId: null,
        closedAt: null,
        notes: [],
        reportedProblem: null,
      },
      expect.objectContaining({
        id: 't-tow',
        onSiteDueAt: Date.parse('2026-11-26T08:30:00Z'),
        arrivedAt: null,
        boatDockId: null,
      }),
    ]);
    expect(getState().myTicketsError).toBeNull();
  });

  it('keeps the tickets it has and records why they could not be loaded', async () => {
    const before = getState().myTickets;
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    await loadMyTickets();

    expect(getState().myTickets).toBe(before);
    expect(getState().myTicketsError).toBe('The server cannot be reached.');
  });

  it('posts a note and shows it on the ticket', async () => {
    const withNote = {
      ...CHARGE,
      notes: [{ technicianId: 'tiago', text: 'On my way', createdAt: '2026-11-26T08:10:00Z' }],
      reportedProblem: null,
    };
    const fetchMock = vi.fn().mockResolvedValue(reply(201, withNote));
    vi.stubGlobal('fetch', fetchMock);

    await addMyTicketNote('t-charge', 'On my way');

    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/technician/tickets/t-charge/notes');
    expect(JSON.parse(fetchMock.mock.calls[0][1].body as string)).toEqual({ text: 'On my way' });
    expect(getState().myTickets[0].notes).toEqual([
      { text: 'On my way', createdAt: Date.parse('2026-11-26T08:10:00Z') },
    ]);
  });

  it('removes a closed ticket from the open ones', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(
        reply(200, { ...CHARGE, status: 'CLOSED', closedAt: '2026-11-26T09:40:00Z' }),
      );
    vi.stubGlobal('fetch', fetchMock);

    const closed = await closeMyTicket('t-charge');

    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/technician/tickets/t-charge/closure');
    expect(closed.closedAt).toBe(Date.parse('2026-11-26T09:40:00Z'));
    expect(getState().myTickets.map((t) => t.id)).toEqual(['t-tow']);
  });

  it('keeps a ticket open when the closing is refused', async () => {
    const detail = 'B-12 does not report being plugged in yet.';
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(409, { detail })));

    const error = await closeMyTicket('t-charge').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 409, message: detail });
    expect(getState().myTickets.map((t) => t.id)).toEqual(['t-charge', 't-tow']);
  });
});
