import { fireEvent, render, screen } from '@testing-library/react';
import { SessionProvider } from '../../auth/session';
import { Wallet } from './Wallet';

const SESSION_KEY = 'barkito.session.userId';
const FRANCISCA_ID = 'u-francisca';
const TEST_CARD = { brand: 'visa', last4: '4242', expiryMonth: 12, expiryYear: 2034 };

function reply(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

/** The backend in FAKE mode: no card saved yet, and every card setup succeeds. */
function fakeBackend() {
  return vi.fn((url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET';
    if (url.endsWith('/setup-intent')) {
      return Promise.resolve(
        reply(201, { setupId: 'seti_fake_1', clientSecret: 'secret', mode: 'FAKE' }),
      );
    }
    if (method === 'PUT') return Promise.resolve(reply(200, TEST_CARD));
    return Promise.resolve(reply(200, { card: null }));
  });
}

describe('saving a payment method (US-16)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    window.localStorage.clear();
  });

  it('saves a test card when the backend runs without Stripe', async () => {
    const fetch = fakeBackend();
    vi.stubGlobal('fetch', fetch);
    window.localStorage.setItem(SESSION_KEY, FRANCISCA_ID);
    render(
      <SessionProvider>
        <Wallet />
      </SessionProvider>,
    );

    fireEvent.click(await screen.findByRole('button', { name: 'Add Card' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Use Test Card' }));

    expect(await screen.findByText('Visa ending 4242')).toBeInTheDocument();
    expect(screen.getByText('Expires 12/34')).toBeInTheDocument();
    expect(fetch).toHaveBeenCalledWith(
      '/api/v1/payment-method',
      expect.objectContaining({ method: 'PUT', body: JSON.stringify({ setupId: 'seti_fake_1' }) }),
    );
  });
});
