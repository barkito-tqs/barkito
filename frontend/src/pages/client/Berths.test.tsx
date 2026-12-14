import { act, fireEvent, render, screen, within } from '@testing-library/react';
import type { DockBerths } from '../../api/berthLimits';
import { Berths } from './Berths';

const OLD_MARKET: DockBerths = {
  id: 'dock-1',
  name: 'Old Market',
  district: 'Mercado',
  berthCount: 3,
  berthLimit: 3,
  mooredBoats: 1,
  freeBerths: 2,
};

const STATION: DockBerths = {
  id: 'dock-2',
  name: 'Station',
  district: null,
  berthCount: 4,
  berthLimit: 4,
  mooredBoats: 0,
  freeBerths: 4,
};

function reply(status: number, body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );
}

/** The REST API: GET lists the docks and PUT answers with the dock and the limit it was sent. */
function theApi(
  put: (dock: DockBerths, limit: number) => Promise<Response> = (dock, berthLimit) =>
    reply(200, { ...dock, berthLimit, freeBerths: Math.max(0, berthLimit - dock.mooredBoats) }),
  docks: DockBerths[] = [OLD_MARKET, STATION],
) {
  const fetchMock = vi.fn((url: string, init?: RequestInit) => {
    if (url === '/api/v1/docks/berth-limits') return reply(200, docks);
    const dock = docks.find((d) => url === `/api/v1/docks/${d.id}/berth-limit`);
    if (dock && init?.method === 'PUT') {
      return put(dock, (JSON.parse(String(init.body)) as { limit: number }).limit);
    }
    return reply(404, { status: 404 });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

type Api = ReturnType<typeof theApi>;

const putsOf = (api: Api) => api.mock.calls.filter(([, init]) => init?.method === 'PUT');
const card = (name: string) => screen.findByRole('region', { name });
const limitOf = (dock: HTMLElement) => within(dock).getByRole('status');
const dialogButton = (name: RegExp) =>
  within(screen.getByRole('dialog')).getByRole('button', { name });

function lower(dock: HTMLElement, times = 1) {
  for (let i = 0; i < times; i += 1) {
    fireEvent.click(within(dock).getByRole('button', { name: 'One berth fewer' }));
  }
}

function saveChange(dock: HTMLElement) {
  fireEvent.click(within(dock).getByRole('button', { name: 'Save Change' }));
}

describe('the client manager sets the berth limit of each dock (US-27)', () => {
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

  it('saves the berth limit', async () => {
    const api = theApi();
    render(<Berths />);
    const dock = await card('Old Market');

    lower(dock);
    saveChange(dock);
    fireEvent.click(dialogButton(/^Confirm/));

    expect(await screen.findByText('Old Market now takes up to 2 boats.')).toBeInTheDocument();
    const [[url, init]] = putsOf(api);
    expect(url).toBe('/api/v1/docks/dock-1/berth-limit');
    expect(JSON.parse(String(init?.body))).toEqual({ limit: 2 });
    const saved = await card('Old Market');
    expect(limitOf(saved)).toHaveTextContent('2');
    expect(within(saved).getByText('Free now').nextElementSibling).toHaveTextContent('1');
  });

  it('changes nothing until it is confirmed', async () => {
    const api = theApi();
    render(<Berths />);
    const dock = await card('Old Market');

    lower(dock);
    saveChange(dock);
    fireEvent.click(dialogButton(/^Keep 3/));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(putsOf(api)).toHaveLength(0);
  });

  it('does not go below 0 or above the physical berths', async () => {
    theApi();
    render(<Berths />);
    const dock = await card('Old Market');

    expect(within(dock).getByRole('button', { name: 'One berth more' })).toBeDisabled();
    lower(dock, 3);

    expect(limitOf(dock)).toHaveTextContent('0');
    expect(within(dock).getByRole('button', { name: 'One berth fewer' })).toBeDisabled();
  });

  it('warns when the dock will be full and says that its boats stay', async () => {
    theApi();
    render(<Berths />);
    const dock = await card('Old Market');

    lower(dock);
    saveChange(dock);
    expect(screen.queryByText(/will be full/)).not.toBeInTheDocument();
    fireEvent.click(dialogButton(/^Keep/));
    lower(dock);
    saveChange(dock);

    expect(screen.getByText(/Old Market will be full/)).toHaveTextContent(
      'Boats already moored there stay until they leave.',
    );
  });

  it('shows why the backend refused and keeps the draft', async () => {
    theApi(() => reply(422, { status: 422, detail: 'Old Market takes from 0 to 1 boats; got 2.' }));
    render(<Berths />);
    const dock = await card('Old Market');

    lower(dock);
    saveChange(dock);
    fireEvent.click(dialogButton(/^Confirm/));

    expect(
      await screen.findByText('Old Market takes from 0 to 1 boats; got 2.'),
    ).toBeInTheDocument();
    expect(limitOf(await card('Old Market'))).toHaveTextContent('2');
  });

  it('sends one request when confirm is clicked twice', async () => {
    let answer: (response: Response) => void = () => {};
    const api = theApi(() => new Promise<Response>((resolve) => (answer = resolve)));
    render(<Berths />);
    const dock = await card('Old Market');

    lower(dock);
    saveChange(dock);
    const confirm = dialogButton(/^Confirm/);
    fireEvent.click(confirm);
    fireEvent.click(confirm);
    await act(async () => {});

    expect(putsOf(api)).toHaveLength(1);
    answer(await reply(200, { ...OLD_MARKET, berthLimit: 2 }));
    expect(await screen.findByText(/now takes up to 2 boats/)).toBeInTheDocument();
  });

  it('shows the error and no docks when they cannot be loaded', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() => reply(503, { status: 503, detail: 'The docks are unavailable.' })),
    );
    render(<Berths />);

    expect(await screen.findByText('The docks are unavailable.')).toBeInTheDocument();
    expect(screen.queryByRole('region')).not.toBeInTheDocument();
    expect(screen.queryByText('No docks are registered yet.')).not.toBeInTheDocument();
  });

  it('says so when no dock is registered', async () => {
    theApi(undefined, []);
    render(<Berths />);

    expect(await screen.findByText('No docks are registered yet.')).toBeInTheDocument();
  });

  it('keeps the draft of one dock when another is saved', async () => {
    theApi();
    render(<Berths />);
    const oldMarket = await card('Old Market');
    lower(await card('Station'), 2);

    lower(oldMarket);
    saveChange(oldMarket);
    fireEvent.click(dialogButton(/^Confirm/));
    await screen.findByText(/Old Market now takes/);

    expect(limitOf(await card('Station'))).toHaveTextContent('2');
  });
});
