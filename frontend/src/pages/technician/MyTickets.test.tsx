import { fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import type { TicketResponse } from '../../api/store';
import { MyTickets, TicketDetail } from './MyTickets';

const REPAIR: TicketResponse = {
  id: 't-repair',
  boatId: 'b-03',
  boatCode: 'B-03',
  type: 'REPAIR',
  status: 'OPEN',
  technicianId: 'tiago',
  technicianName: 'Tiago Ferreira',
  openedAt: '2026-11-26T08:00:00Z',
  dueAt: '2099-11-26T08:00:00Z',
  onSiteDueAt: null,
  closedAt: null,
  overdue: false,
  arrivedAt: null,
  onSiteOverdue: false,
  boatDockId: null,
  notes: [],
  reportedProblem: null,
};

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function open(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/my-tickets" element={<MyTickets />} />
        <Route path="/my-tickets/:ticketId" element={<TicketDetail />} />
      </Routes>
    </MemoryRouter>,
  );
}

/** US-22: the technician's screen shows and changes their tickets through the REST API. */
describe('My Tickets (US-22)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('lists the tickets the API returns', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(200, [REPAIR])));

    open('/my-tickets');

    expect(await screen.findByText('B-03')).toBeInTheDocument();
    expect(screen.getByText('1 open')).toBeInTheDocument();
  });

  it('shows why a ticket could not be closed and keeps it open', async () => {
    const detail = 'B-03 still reports a fault: MOTOR_OVERHEAT.';
    vi.stubGlobal(
      'fetch',
      vi
        .fn()
        .mockImplementation((url: string) =>
          Promise.resolve(url.endsWith('/closure') ? reply(409, { detail }) : reply(200, [REPAIR])),
        ),
    );
    open('/my-tickets/t-repair');

    fireEvent.click(await screen.findByRole('button', { name: /Close Ticket/ }));

    expect(await screen.findByText(detail)).toBeInTheDocument();
    expect(screen.getByText('B-03')).toBeInTheDocument();
  });

  describe('towing and recovery (US-25)', () => {
    const TOW: TicketResponse = {
      ...REPAIR,
      id: 't-tow',
      boatId: 'b-21',
      boatCode: 'B-21',
      type: 'TOW',
      onSiteDueAt: '2099-11-26T08:30:00Z',
      boatDockId: 'dock-1',
    };

    it('records the arrival on site before the ticket can be closed', async () => {
      const fetchMock = vi.fn().mockImplementation((url: string) => {
        if (url.endsWith('/arrival'))
          return Promise.resolve(reply(200, { ...TOW, arrivedAt: '2026-11-26T08:20:00Z' }));
        if (url.endsWith('/free-berths')) return Promise.resolve(reply(200, []));
        return Promise.resolve(reply(200, [TOW]));
      });
      vi.stubGlobal('fetch', fetchMock);
      open('/my-tickets/t-tow');

      expect(await screen.findByRole('button', { name: /Close Ticket/ })).toBeDisabled();
      fireEvent.click(screen.getByRole('button', { name: /Arrived on Site/ }));

      expect(await screen.findByText(/Arrived at/)).toBeInTheDocument();
      expect(fetchMock).toHaveBeenCalledWith(
        '/api/v1/technician/tickets/t-tow/arrival',
        expect.objectContaining({ method: 'POST' }),
      );
    });

    it('closes with the berth the boat is moored in', async () => {
      const arrived = { ...TOW, arrivedAt: '2026-11-26T08:20:00Z' };
      const fetchMock = vi.fn().mockImplementation((url: string) => {
        if (url === '/api/v1/docks/dock-1/free-berths')
          return Promise.resolve(reply(200, [{ id: 'berth-4', number: 4 }]));
        if (url.endsWith('/closure'))
          return Promise.resolve(reply(200, { ...arrived, status: 'CLOSED' }));
        return Promise.resolve(reply(200, [arrived]));
      });
      vi.stubGlobal('fetch', fetchMock);
      open('/my-tickets/t-tow');

      await screen.findByRole('option', { name: 'Berth 4' });
      fireEvent.change(screen.getByLabelText('Berth'), { target: { value: 'berth-4' } });
      fireEvent.click(screen.getByRole('button', { name: /Close Ticket/ }));

      await screen.findByText('1 open');
      expect(screen.queryByLabelText('Berth')).not.toBeInTheDocument();
      const closure = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/closure'));
      expect(JSON.parse(closure![1].body as string)).toEqual({ berthId: 'berth-4' });
    });

    it('drops a berth choice that is no longer free', async () => {
      const arrived = { ...TOW, arrivedAt: '2026-11-26T08:20:00Z' };
      let free = [{ id: 'berth-4', number: 4 }];
      vi.stubGlobal(
        'fetch',
        vi.fn().mockImplementation((url: string) => {
          if (url.endsWith('/free-berths')) return Promise.resolve(reply(200, free));
          if (url.endsWith('/closure')) return Promise.resolve(reply(409, { detail: 'taken' }));
          return Promise.resolve(reply(200, [arrived]));
        }),
      );
      open('/my-tickets/t-tow');
      await screen.findByRole('option', { name: 'Berth 4' });
      fireEvent.change(screen.getByLabelText('Berth'), { target: { value: 'berth-4' } });
      expect(screen.getByRole('button', { name: /Close Ticket/ })).toBeEnabled();

      free = [];
      fireEvent.click(screen.getByRole('button', { name: /Close Ticket/ }));

      expect(await screen.findByText('No free berth')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Close Ticket/ })).toBeDisabled();
    });
  });

  describe('what the end user reported (US-38)', () => {
    function openWith(ticket: TicketResponse) {
      vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(200, [ticket])));
      open(`/my-tickets/${ticket.id}`);
    }

    it('shows the problem above the notes', async () => {
      openWith({
        ...REPAIR,
        reportedProblem: { category: 'ENGINE', note: 'Noisy when it speeds up' },
        notes: [{ technicianId: 'tiago', text: 'On my way', createdAt: '2026-11-26T08:10:00Z' }],
      });

      const report = await screen.findByRole('region', { name: 'Reported by the user' });
      expect(within(report).getByText('Engine')).toBeInTheDocument();
      expect(within(report).getByText('Noisy when it speeds up')).toBeInTheDocument();
      expect(screen.getByText('On my way')).toBeInTheDocument();
      expect(
        report.compareDocumentPosition(screen.getByText('On my way')) &
          Node.DOCUMENT_POSITION_FOLLOWING,
      ).toBeTruthy();
    });

    it('shows an empty box when the user wrote no note', async () => {
      openWith({ ...REPAIR, reportedProblem: { category: 'HULL', note: null } });

      const report = await screen.findByRole('region', { name: 'Reported by the user' });
      expect(within(report).getByText('Hull')).toBeInTheDocument();
      expect(within(report).getByLabelText("The user's note")).toHaveTextContent('');
    });

    it('shows nothing for a ticket nobody reported', async () => {
      openWith(REPAIR);

      expect(await screen.findByText('B-03')).toBeInTheDocument();
      expect(
        screen.queryByRole('region', { name: 'Reported by the user' }),
      ).not.toBeInTheDocument();
    });
  });
});
