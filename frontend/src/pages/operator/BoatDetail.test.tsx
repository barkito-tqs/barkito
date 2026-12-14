import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { loadDocks, type BoatResponse, type DockResponse } from '../../api/store';
import { BoatDetail } from './BoatDetail';

const DOCK_ID = 'd0c0a000-0000-4000-8000-0000000000bb';

const SALT_QUAY: DockResponse = {
  id: DOCK_ID,
  name: 'Salt Quay',
  district: null,
  latitude: 40.6405,
  longitude: -8.6538,
  berthCount: 3,
  berthLimit: 3,
  berthsInService: 3,
  berths: [{ id: 'berth-1', number: 1, inService: true }],
};

/** An inactive boat that telemetry reports at Salt Quay, locked and plugged in. */
const INACTIVE: BoatResponse = {
  id: '0b0a0000-0000-4000-8000-000000000031',
  code: 'B-31',
  unlockCode: '722692',
  type: 'STANDARD',
  state: 'INACTIVE',
  homeDockId: DOCK_ID,
  berthId: null,
  retirementReason: null,
  status: {
    batteryPercent: 80,
    dockId: DOCK_ID,
    latitude: null,
    longitude: null,
    locked: true,
    pluggedIn: true,
    faults: [],
  },
};

function reply(status: number, body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );
}

const FREE = [
  { id: 'berth-2', number: 2, inService: true },
  { id: 'berth-3', number: 3, inService: true },
];

/** The REST API: Salt Quay with its free berths, and B-31 waiting to be activated. */
function theApi(boat: BoatResponse = INACTIVE, freeBerths = FREE) {
  const fetchMock = vi.fn((url: string) => {
    if (url === '/api/v1/docks') return reply(200, [SALT_QUAY]);
    if (url === `/api/v1/docks/${DOCK_ID}/free-berths`) return reply(200, freeBerths);
    if (url === `/api/v1/boats/${INACTIVE.id}/activation`)
      return reply(200, { ...INACTIVE, state: 'AVAILABLE', berthId: 'berth-3' });
    if (url === `/api/v1/boats/${INACTIVE.id}`) return reply(200, boat);
    return reply(404, { status: 404 });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

async function openBoatDetail() {
  await loadDocks();
  render(
    <MemoryRouter initialEntries={[`/fleet/${INACTIVE.id}`]}>
      <Routes>
        <Route path="/fleet/:boatId" element={<BoatDetail />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('activating a boat in a berth the operator chooses (US-05, BR19)', () => {
  /** jsdom has no modal dialogs; opening one just sets its open attribute. */
  beforeAll(() => {
    HTMLDialogElement.prototype.showModal = function showModal(this: HTMLDialogElement) {
      this.setAttribute('open', '');
    };
    HTMLDialogElement.prototype.close = function close(this: HTMLDialogElement) {
      this.removeAttribute('open');
    };
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('offers the free berths of the dock the boat is at and activates it in the chosen one', async () => {
    const fetchMock = theApi();
    await openBoatDetail();

    fireEvent.click(await screen.findByRole('button', { name: 'Activate' }));
    const dialog = await screen.findByRole('dialog');
    const berth = await within(dialog).findByRole('combobox', { name: /berth/i });
    expect(
      within(dialog)
        .getAllByRole('option')
        .map((o) => o.textContent),
    ).toEqual(['Berth 2', 'Berth 3']);
    fireEvent.change(berth, { target: { value: 'berth-3' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Activate B-31' }));

    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        `/api/v1/boats/${INACTIVE.id}/activation`,
        expect.objectContaining({
          method: 'POST',
          body: JSON.stringify({ berthId: 'berth-3' }),
        }),
      ),
    );
  });

  it('reactivates a boat in the berth it is moored in when the dock is full (US-27)', async () => {
    const fetchMock = theApi({ ...INACTIVE, berthId: 'berth-1' }, []);
    await openBoatDetail();

    fireEvent.click(await screen.findByRole('button', { name: 'Activate' }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByRole('option')).toHaveTextContent('Berth 1 (moored here)');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Activate B-31' }));

    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        `/api/v1/boats/${INACTIVE.id}/activation`,
        expect.objectContaining({ body: JSON.stringify({ berthId: 'berth-1' }) }),
      ),
    );
  });

  it('does not offer the berth of a dock the boat has left', async () => {
    const elsewhere = { ...INACTIVE.status!, dockId: 'another-dock' };
    theApi({ ...INACTIVE, berthId: 'berth-1', status: elsewhere }, []);
    await openBoatDetail();

    fireEvent.click(await screen.findByRole('button', { name: 'Activate' }));

    expect(await screen.findByText('This dock has no free berth.')).toBeInTheDocument();
  });
});

describe('the QR code to print on the boat (US-12)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('shows the QR code with the unlock code printed below it', async () => {
    theApi();
    await openBoatDetail();

    const qr = await screen.findByRole('img', { name: 'QR code of B-31' });
    expect(qr.querySelector('svg, path')).not.toBeNull();
    expect(screen.getByText('722692')).toBeInTheDocument();
  });
});
