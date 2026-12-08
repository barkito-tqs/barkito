import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { RulesOfUse, SlaDeadlines } from '../../domain/types';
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

const SLA_DEFAULTS: SlaDeadlines = {
  deadlineMinutes: { TOW: 120, CHARGE: 120, RETURN: 240, REPAIR: 1440 },
};

/**
 * The REST API: GET serves the defaults, PUT answers with what it was sent; a TOW deadline of 30
 * minutes or less is refused with 422, as the backend does (BR18).
 */
function theApi(failFirstLoad = false) {
  let loads = 0;
  const fetchMock = vi.fn((url: string, init?: RequestInit) => {
    if (url === '/api/v1/sla-deadlines' && init?.method === 'PUT') {
      const sent = JSON.parse(String(init.body)) as SlaDeadlines;
      if (sent.deadlineMinutes.TOW <= 30) {
        return reply(422, {
          status: 422,
          detail: 'The TOW deadline must be more than 30 minutes.',
        });
      }
      return reply(200, sent);
    }
    if (url === '/api/v1/sla-deadlines') return reply(200, SLA_DEFAULTS);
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

  it('saves the SLA deadlines in minutes and shows a refusal of the backend (US-28)', async () => {
    const fetchMock = theApi();
    render(<Rules />);
    const charge = () => screen.getByLabelText(/\(hours\)/, { selector: '#sla-CHARGE' });
    const tow = () => screen.getByLabelText(/\(hours\)/, { selector: '#sla-TOW' });
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith('/api/v1/sla-deadlines', expect.anything()),
    );

    fireEvent.change(charge(), { target: { value: '3' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save SLA Deadlines' }));

    expect(await screen.findByText(/Saved\. The new deadlines apply/)).toBeInTheDocument();
    const put = fetchMock.mock.calls.find(
      ([url, init]) => url === '/api/v1/sla-deadlines' && init?.method === 'PUT',
    );
    expect(JSON.parse(String(put?.[1]?.body))).toEqual({
      deadlineMinutes: { TOW: 120, CHARGE: 180, RETURN: 240, REPAIR: 1440 },
    });

    fireEvent.change(tow(), { target: { value: '0.5' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save SLA Deadlines' }));

    expect(
      await screen.findByText('The TOW deadline must be more than 30 minutes.'),
    ).toBeInTheDocument();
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
