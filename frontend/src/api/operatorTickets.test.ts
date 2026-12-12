import {
  getState,
  loadTickets,
  reassignTicket,
  receiveOperatorAlert,
  type TicketResponse,
} from './store';

const TOW: TicketResponse = {
  id: '7c1e0000-0000-4000-8000-000000000001',
  boatId: '0b0a0000-0000-4000-8000-000000000021',
  boatCode: 'B-21',
  type: 'TOW',
  status: 'OPEN',
  technicianId: null,
  technicianName: null,
  openedAt: '2026-11-26T08:00:00Z',
  dueAt: '2026-11-26T10:00:00Z',
  onSiteDueAt: '2026-11-26T08:30:00Z',
  closedAt: null,
  overdue: false,
  arrivedAt: null,
  onSiteOverdue: false,
  boatDockId: null,
  notes: [
    {
      technicianId: 'tiago',
      text: 'Boat drifting near the bridge',
      createdAt: '2026-11-26T08:05:00Z',
    },
  ],
  reportedProblem: null,
};

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe("the operator's tickets from the REST API (BRK-679)", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('shows no seed tickets when the first load fails', async () => {
    vi.resetModules();
    const store = await import('./store');
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    await store.loadTickets();

    expect(store.getState().tickets).toEqual([]);
    expect(store.getState().ticketsError).toBe('The server cannot be reached.');
  });

  it('loads every ticket with its boat code, technician, deadlines and notes', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(200, [TOW]));
    vi.stubGlobal('fetch', fetchMock);

    await loadTickets();

    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/tickets');
    expect(getState().tickets).toEqual([
      {
        id: TOW.id,
        type: 'TOW',
        boatId: TOW.boatId,
        boatCode: 'B-21',
        technicianId: null,
        technicianName: null,
        openedAt: Date.parse(TOW.openedAt),
        dueAt: Date.parse(TOW.dueAt),
        onSiteDueAt: Date.parse('2026-11-26T08:30:00Z'),
        closedAt: null,
        overdue: false,
        notes: ['Boat drifting near the bridge'],
      },
    ]);
    expect(getState().ticketsError).toBeNull();
  });

  it('keeps the tickets it has and records the error when the API cannot be reached', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(200, [TOW])));
    await loadTickets();
    const before = getState().tickets;
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    await loadTickets();

    expect(getState().tickets).toBe(before);
    expect(getState().ticketsError).toBe('The server cannot be reached.');
  });
  it('shows an overdue ticket alert to the operator and reloads the tickets (US-24)', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(200, [TOW]));
    vi.stubGlobal('fetch', fetchMock);

    receiveOperatorAlert({
      type: 'TICKET_OVERDUE',
      subjectId: TOW.id,
      message: 'The TOW ticket of boat B-21 missed its SLA deadline.',
      raisedAt: '2026-11-26T10:00:01Z',
    });

    expect(getState().notices.at(-1)).toMatchObject({
      audience: 'OPERATOR',
      tone: 'danger',
      text: 'The TOW ticket of boat B-21 missed its SLA deadline.',
    });
    await vi.waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith('/api/v1/tickets', expect.anything()),
    );
  });
  it('shows a low-battery alert without reloading the tickets (BR7)', () => {
    const fetchMock = vi.fn();
    vi.stubGlobal('fetch', fetchMock);

    receiveOperatorAlert({
      type: 'LOW_BATTERY',
      subjectId: TOW.boatId,
      message: 'B-21 at 9 % battery on a trip',
      raisedAt: '2026-11-26T10:00:01Z',
    });

    expect(getState().notices.at(-1)).toMatchObject({
      audience: 'OPERATOR',
      tone: 'danger',
      text: 'B-21 at 9 % battery on a trip',
    });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('reassigns a ticket to another technician through the API (US-23)', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(reply(200, [TOW]))
      .mockResolvedValueOnce(
        reply(200, { ...TOW, technicianId: 'rui', technicianName: 'Rui Matos' }),
      );
    vi.stubGlobal('fetch', fetchMock);
    await loadTickets();

    await reassignTicket(TOW.id, 'rui');

    expect(fetchMock.mock.calls[1][0]).toBe(`/api/v1/tickets/${TOW.id}/technician`);
    expect(fetchMock.mock.calls[1][1]).toMatchObject({
      method: 'PUT',
      body: JSON.stringify({ technicianId: 'rui' }),
    });
    expect(getState().tickets.find((t) => t.id === TOW.id)).toMatchObject({
      technicianId: 'rui',
      technicianName: 'Rui Matos',
    });
  });
});
