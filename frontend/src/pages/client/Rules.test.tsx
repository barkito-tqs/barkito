import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { RulesOfUse } from '../../domain/types';
import { Rules } from './Rules';

const DEFAULTS: RulesOfUse = {
  maxTripMinutes: 90,
  opensAt: '08:00',
  closesAt: '22:00',
  minDriverAge: { STANDARD: 18, XL: 21 },
};

function reply(status: number, body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );
}

/** The REST API: GET serves the defaults, PUT answers with what it was sent. */
function theApi(failFirstLoad = false) {
  let loads = 0;
  const fetchMock = vi.fn((url: string, init?: RequestInit) => {
    if (url === '/api/v1/rules-of-use' && init?.method === 'PUT')
      return reply(200, JSON.parse(String(init.body)));
    if (url === '/api/v1/rules-of-use') {
      loads += 1;
      if (failFirstLoad && loads === 1) return reply(503, { status: 503, detail: 'Down.' });
      return reply(200, DEFAULTS);
    }
    return reply(404, { status: 404 });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

describe('the client manager sets the rules of use (US-26)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('confirms that the trip rules were saved', async () => {
    theApi();
    render(<Rules />);
    await waitFor(() => expect(screen.getByLabelText('Closes at')).toHaveValue('22:00'));

    fireEvent.change(screen.getByLabelText('Closes at'), { target: { value: '20:00' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save Trip Rules' }));

    expect(await screen.findByText(/Saved\. The new rules apply/)).toBeInTheDocument();
    expect(screen.getByLabelText('Closes at')).toHaveValue('20:00');
  });

  it('confirms that the SLA deadlines were saved', async () => {
    theApi();
    render(<Rules />);

    fireEvent.change(screen.getByLabelText(/\(hours\)/, { selector: '#sla-CHARGE' }), {
      target: { value: '3' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Save SLA Deadlines' }));

    expect(await screen.findByText(/Saved\. The new deadlines apply/)).toBeInTheDocument();
  });

  it('shows no last reservation time while the closing time is empty', async () => {
    theApi();
    render(<Rules />);
    await waitFor(() => expect(screen.getByLabelText('Closes at')).toHaveValue('22:00'));

    fireEvent.change(screen.getByLabelText('Closes at'), { target: { value: '' } });

    expect(screen.queryByText(/NaN/)).not.toBeInTheDocument();
  });

  it('clears the load error once the rules are saved', async () => {
    theApi(true);
    render(<Rules />);
    expect(await screen.findByText('Down.')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText('Closes at'), { target: { value: '20:00' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save Trip Rules' }));

    expect(await screen.findByText(/Saved\. The new rules apply/)).toBeInTheDocument();
    expect(screen.queryByText('Down.')).not.toBeInTheDocument();
  });
});
