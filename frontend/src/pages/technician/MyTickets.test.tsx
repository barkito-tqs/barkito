import { fireEvent, render, screen } from '@testing-library/react';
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
  notes: [],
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
});
