import { fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { loadDocks, type DockResponse } from '../../api/store';
import { DockDetail } from './DockDetail';

const DOCK_ID = 'd0c0a000-0000-4000-8000-0000000000cc';

const OLD_MARKET: DockResponse = {
  id: DOCK_ID,
  name: 'Old Market',
  district: null,
  latitude: 40.6405,
  longitude: -8.6538,
  berthCount: 2,
  berthLimit: 2,
  berthsInService: 2,
  berths: [
    { id: 'berth-1', number: 1, inService: true },
    { id: 'berth-2', number: 2, inService: true },
  ],
};

function reply(status: number, body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );
}

async function openDock(onPut: () => Promise<Response>) {
  const fetchMock = vi.fn((url: string, init?: RequestInit) => {
    if (url === '/api/v1/docks') return reply(200, [OLD_MARKET]);
    if (init?.method === 'PUT') return onPut();
    return reply(404, { status: 404 });
  });
  vi.stubGlobal('fetch', fetchMock);
  await loadDocks();
  render(
    <MemoryRouter initialEntries={[`/docks/${DOCK_ID}`]}>
      <Routes>
        <Route path="/docks/:dockId" element={<DockDetail />} />
      </Routes>
    </MemoryRouter>,
  );
  return fetchMock;
}

/** US-41: the operator puts a failed berth out of service from the dock page. */
describe('putting a berth out of service (US-41)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('puts a berth out of service and offers to bring it back', async () => {
    const fetchMock = await openDock(() =>
      reply(200, {
        ...OLD_MARKET,
        berthsInService: 1,
        berths: [OLD_MARKET.berths![0], { id: 'berth-2', number: 2, inService: false }],
      }),
    );
    const berth2 = screen.getByRole('row', { name: /Berth 2/ });

    fireEvent.click(within(berth2).getByRole('button', { name: 'Out of Service' }));

    expect(
      await within(screen.getByRole('row', { name: /Berth 2/ })).findByRole('button', {
        name: 'Back in Service',
      }),
    ).toBeInTheDocument();
    const [url, init] = fetchMock.mock.calls.find(([, i]) => i?.method === 'PUT')!;
    expect(url).toBe(`/api/v1/docks/${DOCK_ID}/berths/berth-2/service`);
    expect(JSON.parse(init!.body as string)).toEqual({ inService: false });
  });

  it('shows why the berth could not be changed', async () => {
    await openDock(() => reply(404, { detail: 'Berth berth-2 not found' }));

    fireEvent.click(
      within(screen.getByRole('row', { name: /Berth 2/ })).getByRole('button', {
        name: 'Out of Service',
      }),
    );

    expect(await screen.findByText('Berth berth-2 not found')).toBeInTheDocument();
  });
});
