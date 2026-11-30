import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { SessionProvider } from '../../auth/session';
import { FindBoats } from './FindBoats';

const SESSION_KEY = 'barkito.session.userId';
const FRANCISCA_ID = 'u-francisca';

function openFindBoats() {
  window.localStorage.setItem(SESSION_KEY, FRANCISCA_ID);
  render(
    <MemoryRouter initialEntries={['/boats']}>
      <SessionProvider>
        <Routes>
          <Route path="/boats" element={<FindBoats />} />
          <Route path="/trip" element={<h1>My Trip</h1>} />
        </Routes>
      </SessionProvider>
    </MemoryRouter>,
  );
}

const OLD_MARKET = 'd0c0a000-0000-4000-8000-000000000001';
const BK_001 = { id: 'b-1', code: 'BK-001', type: 'STANDARD', batteryPercent: 80 };
const BK_003 = { id: 'b-3', code: 'BK-003', type: 'XL', batteryPercent: 64 };

function reply(status: number, body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );
}

/**
 * The REST API: Old Market has BK-001 and BK-003, the other docks have none, the user has no
 * reservation, and reserving answers with `onReserve`.
 */
function theApi(onReserve: () => Promise<Response> = () => reply(201, {})) {
  const fetchMock = vi.fn((url: string) => {
    if (url === '/api/v1/reservations') return onReserve();
    if (url === '/api/v1/reservations/current') return reply(404, { status: 404 });
    return reply(200, url.includes(OLD_MARKET) ? [BK_001, BK_003] : []);
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

const oldMarketPin = () => screen.getByRole('link', { name: /^Old Market: / });
const waterfrontPin = () => screen.getByRole('link', { name: /^Waterfront: / });
const dockHeading = (name: string) => screen.queryByRole('heading', { name, level: 2 });

/** BRK-506: a dock selected on the map can be cleared by clicking it again. */
describe('selecting a dock on the map (US-09)', () => {
  beforeEach(() => {
    theApi();
  });

  afterEach(() => {
    window.localStorage.clear();
    vi.unstubAllGlobals();
  });

  it('shows the boats of the dock clicked on the map', () => {
    openFindBoats();

    fireEvent.click(oldMarketPin());

    expect(dockHeading('Old Market')).toBeInTheDocument();
    expect(oldMarketPin()).toHaveAttribute('aria-current', 'true');
  });

  it('clears the selection when the selected dock is clicked again', () => {
    openFindBoats();
    fireEvent.click(oldMarketPin());

    fireEvent.click(oldMarketPin());

    expect(dockHeading('Old Market')).not.toBeInTheDocument();
    expect(oldMarketPin()).not.toHaveAttribute('aria-current');
  });

  it('moves the selection to another dock', () => {
    openFindBoats();
    fireEvent.click(oldMarketPin());

    fireEvent.click(waterfrontPin());

    expect(dockHeading('Waterfront')).toBeInTheDocument();
    expect(dockHeading('Old Market')).not.toBeInTheDocument();
  });

  it('links the selected pin to the page without a dock and the others to their dock', () => {
    openFindBoats();
    fireEvent.click(oldMarketPin());

    expect(oldMarketPin()).not.toHaveAttribute('href', expect.stringContaining('dock='));
    expect(waterfrontPin()).toHaveAttribute('href', expect.stringContaining('dock='));
  });
});

describe('reserving a boat through the API (US-10)', () => {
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
    window.localStorage.clear();
    vi.unstubAllGlobals();
  });

  const boatCode = (code: string) => screen.queryByText(code, { selector: '.code' });

  async function openOldMarket() {
    openFindBoats();
    fireEvent.click(oldMarketPin());
    await screen.findByText('BK-001', { selector: '.code' });
  }

  it('lists the boats the API gives for the dock, with their type filter', async () => {
    theApi();
    await openOldMarket();

    expect(boatCode('BK-003')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('link', { name: 'XL' }));
    expect(boatCode('BK-001')).not.toBeInTheDocument();
    expect(boatCode('BK-003')).toBeInTheDocument();
  });

  it('reserves the boat and opens My Trip', async () => {
    const fetchMock = theApi();
    await openOldMarket();

    fireEvent.click(screen.getByRole('button', { name: 'Reserve BK-001' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Reserve BK-001' }));

    expect(await screen.findByRole('heading', { name: 'My Trip' })).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/reservations',
      expect.objectContaining({ method: 'POST', body: JSON.stringify({ boatId: 'b-1' }) }),
    );
  });

  it('shows why the API refused the reservation and stays on the page', async () => {
    const detail = 'You must be at least 21 to reserve a XL boat.';
    theApi(() => reply(422, { status: 422, detail, rule: 'BR1' }));
    await openOldMarket();

    fireEvent.click(screen.getByRole('button', { name: 'Reserve BK-003' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Reserve BK-003' }));

    expect(await screen.findByText(detail)).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('heading', { name: 'My Trip' })).not.toBeInTheDocument(),
    );
  });
});
